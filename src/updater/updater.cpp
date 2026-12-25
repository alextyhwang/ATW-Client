#include "updater.h"

#include <QCryptographicHash>
#include <QDateTime>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QFileInfo>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QSaveFile>
#include <QStorageInfo>
#include <QTimer>
#include <QUrl>

#include "buildconfig.h"
#include "core/versions/downloads.h"
#include "launch/preparation.h"
#include "util/fs.h"

#ifndef Q_OS_WIN
#include <sys/stat.h>
#include <unistd.h>
#endif

namespace {
#ifdef ATW_TESTING
constexpr int kFirst = 300, kTidy = 2500;
#else
constexpr int kFirst = 2500, kTidy = 12000;
#endif
constexpr int kAgain = 3 * 60 * 60 * 1000, kSoon = 10 * 60 * 1000;
constexpr qint64 kSpare = 60 << 20;     // stays free on the disk

QString megabytes(qint64 bytes) { return QStringLiteral("%1 MB").arg(qMax<qint64>(1, (bytes + (1 << 20) - 1) >> 20)); }

QByteArray sumOf(const QString& path) {
    QFile file(path);
    QCryptographicHash sum(QCryptographicHash::Sha256);
    return file.open(QIODevice::ReadOnly) && sum.addData(&file) ? sum.result().toHex() : QByteArray();
}

// The Mac's programs are one thing each: a file changed in them breaks the signature of the whole.
QString unit(const QString& name) {
    const QString top = name.section(QLatin1Char('/'), 0, 0);
    return top.endsWith(QLatin1String(".app")) ? top : name;
}

bool same(const QString& path, const Update::File& file) {
    const QFileInfo info(path);
    if (!file.link.isEmpty()) {
#ifndef Q_OS_WIN
        char leads[1024];
        const ssize_t length = ::readlink(QFile::encodeName(path).constData(), leads, sizeof(leads));
        return length > 0 && QFile::decodeName(QByteArray(leads, int(length))) == file.link;
#else
        return info.isSymLink();
#endif
    }
    if (info.isSymLink() || !info.isFile() || (info.size() != file.size && file.other.isEmpty()))
        return false;
#ifndef Q_OS_WIN
    if (file.mode & 0111 && !info.isExecutable())
        return false;
#endif
    const QByteArray sum = sumOf(path);
    return sum == file.hash || (!file.other.isEmpty() && sum == file.other);
}
}

// Players see 1.0.0 before and after, which says nothing: only our own copies have a number that grows.
void UpdateNews::name(const QString& from, const QString& to) {
    oldName = to.isEmpty() || from == to ? QString() : from;
    newName = to;
}

QString UpdateNews::before(qint64 build) {
    // Builds of the nightly track from before the count was handed on.
    return build >= 202612250700 ? QStringLiteral("v9") : QString();
}

UpdateWork::UpdateWork(const QString& root) : root(root), swap(root) {}

UpdateWork::~UpdateWork() = default;

QString UpdateWork::part(const QByteArray& hash) const { return swap.path(QStringLiteral("parts/") + QString::fromLatin1(hash)); }

void UpdateWork::tell(UpdateNews::Step step, double done, const QString& problem) {
    // A few hundred of them would only wake the window.
    if (step == now.step && problem == now.problem && done < 1 && done >= now.done && done - now.done < 0.004)
        return;
    now.step = step;
    now.done = done;
    now.problem = problem;
    now.old = package.version;
    now.version = ready.valid() ? ready.version : latest.version;
    now.news = ready.valid() ? ready.news : latest.news;
    now.big = package.nightly || (ready.valid() ? ready.big : latest.big > package.build);
    now.name(package.nightly ? BuildConfig::VERSION_TAG : QString(), ready.valid() ? ready.inner : latest.inner);
    emit changed(now);
}

void UpdateWork::fail(const QString& why) {
    asking = false;
    lock.reset();
    later->start(kSoon);
    // Nobody asked for anything yet, so nobody has to know.
    wished ? tell(UpdateNews::Step::Failed, 0, why) : tell(UpdateNews::Step::None);
    wished = false;
}

bool UpdateWork::lockIt() {
    if (lock)
        return true;
    QDir().mkpath(Swap::folder(root));
    auto mine = std::make_unique<QLockFile>(swap.path(QStringLiteral("lock")));
    mine->setStaleLockTime(0);
    if (!mine->tryLock(0))
        return false;       // no right to write here, or another launcher does this already
    lock = std::move(mine);
    return true;
}

void UpdateWork::open() {
    later = new QTimer(this);
    later->setSingleShot(true);
    connect(later, &QTimer::timeout, this, &UpdateWork::check);
    poll = new QTimer(this);
    poll->setInterval(700);
    connect(poll, &QTimer::timeout, this, &UpdateWork::go);
    network = new QNetworkAccessManager(this);
    package = Update::Package::read(root);
    ready = swap.ready();
    QFile bad(swap.path(QStringLiteral("bad")));
    now.tried = ready.valid() && bad.open(QIODevice::ReadOnly) && bad.readAll().trimmed() == QByteArray::number(ready.build);
    // Fetched before, for the package as it is now.
    if (ready.valid() && swap.state() == Swap::State::None && ready.from == package.build && ready.build > package.build)
        tell(UpdateNews::Step::Ready);
    else
        ready = {};
    later->start(kFirst);
}

void UpdateWork::check() {
    if (asking || resting || poll->isActive() || now.step == UpdateNews::Step::Swapping || now.step == UpdateNews::Step::Done)
        return;
    const Swap::State state = swap.state();
    if (state != Swap::State::None)
        return later->start(kSoon);     // the last one is not over yet
    asking = true;
    // Only this file's name. Who asks, and what for, is nobody's business.
    QNetworkRequest request(QUrl(package.address + QStringLiteral("latest.json")));
    request.setAttribute(QNetworkRequest::CacheLoadControlAttribute, QNetworkRequest::AlwaysNetwork);
    request.setAttribute(QNetworkRequest::CacheSaveControlAttribute, false);
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
    request.setRawHeader("User-Agent", "Mozilla/5.0");
    request.setRawHeader("Cache-Control", "no-cache");
    request.setTransferTimeout(20000);
    QNetworkReply* reply = network->get(request);
    connect(reply, &QNetworkReply::downloadProgress, reply, [reply](qint64 bytes) {
        if (bytes > (1 << 20))
            reply->abort();
    });
    connect(reply, &QNetworkReply::finished, this, [this, reply]() {
        reply->deleteLater();
        if (reply->error() != QNetworkReply::NoError)
            return fail(QStringLiteral("The internet is not reachable right now."));
        heard(reply->readAll());
    });
}

void UpdateWork::heard(const QByteArray& json) {
    latest = Update::Latest::read(json, package.system);
    asking = false;
    later->start(kAgain);
    if (!latest.valid() || latest.build <= package.build) {
        if (wished)
            fail(QStringLiteral("There is no update right now."));
        return;
    }
    if (ready.valid() && ready.build >= latest.build)
        return wished ? go() : tell(UpdateNews::Step::Ready);
    if (resting)
        return;
    if (!lockIt())
        return fail(QStringLiteral("Another ATW window is updating already."));
    asking = true;
    ready = {};
    now.tried = false;
    QFile::remove(swap.path(QStringLiteral("ready.json")));
    if (QFileInfo(part(latest.list)).size() == latest.size)
        return look();
    missing = {latest.list};
    changedFiles.clear();
    toGet = latest.size;
    got = 0;
    fetch();
}

// Gets what is in missing, each into a part of its own, so that only the rest comes after a stop.
void UpdateWork::fetch() {
    delete downloads;
    downloads = new Downloads(this);
    const QUrl shelf = QUrl(package.address).resolved(QUrl(QStringLiteral("../../")));
    QHash<QByteArray, qint64> sizes{{latest.list, latest.size}};
    for (const Update::File& file : changedFiles)
        for (const auto& piece : file.pieces)
            sizes.insert(piece.first, piece.second);
    for (const QByteArray& hash : missing) {
        Downloads::Item item;
        item.hash = hash;
        item.size = sizes.value(hash);
        item.url = shelf.toString() + QString::fromLatin1(hash);
        item.part = part(hash);
        downloads->add(item);
    }
    connect(downloads, &Downloads::arrived, this, [this](const QByteArray& hash) {
        missing.remove(hash);
        if (!missing.isEmpty())
            return;
        downloads->deleteLater();
        downloads = nullptr;
        changedFiles.isEmpty() ? look() : build();
    }, Qt::QueuedConnection);
    connect(downloads, &Downloads::failed, this, [this](Downloads::Problem problem) {
        downloads->deleteLater();
        downloads = nullptr;
        switch (problem) {
        case Downloads::Problem::Offline: return fail(QStringLiteral("The internet connection was lost."));
        case Downloads::Problem::Clock: return fail(QStringLiteral("The date of this computer is wrong."));
        case Downloads::Problem::Damaged: return fail(QStringLiteral("The download arrived damaged."));
        case Downloads::Problem::Disk: return fail(QStringLiteral("There is no room left on this computer."));
        case Downloads::Problem::Server: break;
        }
        fail(QStringLiteral("The download is not there right now."));
    }, Qt::QueuedConnection);
    auto* pace = new QTimer(downloads);
    connect(pace, &QTimer::timeout, this, [this]() {
        if (downloads && !changedFiles.isEmpty())
            tell(UpdateNews::Step::Getting, qMin(0.999, double(got + downloads->received()) / double(qMax<qint64>(1, toGet))));
    });
    pace->start(60);
    if (wished)
        tell(UpdateNews::Step::Getting, now.step == UpdateNews::Step::Getting ? now.done : 0);
    downloads->start();
}

void UpdateWork::look() {
    QFile file(part(latest.list));
    const QVector<Update::File> all = file.open(QIODevice::ReadOnly) ? Update::readList(file.readAll()) : QVector<Update::File>();
    file.close();
    if (all.isEmpty()) {
        QFile::remove(part(latest.list));
        return fail(QStringLiteral("The download arrived damaged."));
    }
    // What differs from the files that are here. Of the Mac's programs everything, if one file of it does.
    QSet<QString> units, names;
    QVector<Update::File> differ;
    places.clear();
    for (const Update::File& each : all) {
        if (stopped)
            return;
        names << each.name;
        QString place = each.name;
        // A mod of 1.8.9 the player switched off stays off.
        if (!QFileInfo::exists(root + QLatin1Char('/') + place) && QFileInfo::exists(root + QLatin1Char('/') + place + QStringLiteral(".disabled")))
            place += QStringLiteral(".disabled");
        if (same(root + QLatin1Char('/') + place, each))
            continue;
        differ << each;
        units << unit(place);
        if (place != each.name)
            places.insert(each.name, place);
    }
    Swap::Ready plan{package.build, latest.build, package.version, latest.version, latest.news, {}, {}, {}, latest.big > package.build, package.nightly ? latest.inner : QString(), package.nightly ? BuildConfig::VERSION_TAG : QString()};
    for (const QString& old : package.files)
        if (Update::allowed(old) && !names.contains(old)) {
            if (unit(old) != old)
                units << unit(old);     // the whole program is made again, without it
            else if (QFileInfo::exists(root + QLatin1Char('/') + old))
                plan.remove << old;
        }
    changedFiles.clear();
    missing.clear();
    toGet = got = 0;
    qint64 room = kSpare;
    QSet<QByteArray> counted;
    for (const Update::File& each : all) {
        const QString place = places.value(each.name, each.name);
        if (!units.contains(unit(place)))
            continue;
        changedFiles << each;
        room += each.size;
        if (!each.link.isEmpty() || same(root + QLatin1Char('/') + place, each))
            continue;
        for (const auto& piece : each.pieces) {
            if (counted.contains(piece.first))
                continue;
            counted << piece.first;
            const qint64 have = QFileInfo(part(piece.first)).size();
            toGet += piece.second;
            if (have < piece.second)
                missing << piece.first;
            got += qMin(have, piece.second);
            room += qMax<qint64>(0, piece.second - have);
        }
    }
    plan.put = units.values();
    plan.put.sort();
    ready = {};
    if (changedFiles.isEmpty())
        return fail(QStringLiteral("There is no update right now."));
    const QStorageInfo disk(root);
#ifdef ATW_TESTING
    const qint64 available = qEnvironmentVariableIsSet("ATW_TEST_ROOM") ? qEnvironmentVariable("ATW_TEST_ROOM").toLongLong() : disk.bytesAvailable();
#else
    const qint64 available = disk.bytesAvailable();
#endif
    if (disk.isValid() && available < room)
        return fail(QStringLiteral("The update needs %1 of free space.").arg(megabytes(room)));
    // Kept for build().
    ready.put = plan.put;
    ready.remove = plan.remove;
    missing.isEmpty() ? build() : fetch();
}

// One file in new, from its pieces or from the one that is here already. On the disk for good before anybody counts on it.
bool UpdateWork::make(const Update::File& file) {
    const QString place = places.value(file.name, file.name), target = swap.path(QStringLiteral("new/") + place), here = root + QLatin1Char('/') + place;
    QDir().mkpath(QFileInfo(target).path());
#ifndef Q_OS_WIN
    if (!file.link.isEmpty())
        return ::symlink(QFile::encodeName(file.link).constData(), QFile::encodeName(target).constData()) == 0;
#endif
    QSaveFile out(target);
    QCryptographicHash sum(QCryptographicHash::Sha256);
    if (!out.open(QIODevice::WriteOnly))
        return false;
    const auto add = [&](const QByteArray& block) {
        sum.addData(block);
        return out.write(block) == block.size();
    };
    if (same(here, file)) {
        QFile in(here);
        if (!in.open(QIODevice::ReadOnly))
            return false;
        while (!in.atEnd()) {
            const QByteArray block = in.read(1 << 20);
            if (block.isEmpty() || !add(block))
                return false;
        }
    } else {
        for (const auto& piece : file.pieces) {
            QFile in(part(piece.first));
            if (stopped || !in.open(QIODevice::ReadOnly) || !add(qUncompress(in.readAll())))
                return false;
        }
    }
    if (sum.result().toHex() != file.hash || !out.commit())
        return false;
#ifndef Q_OS_WIN
    ::chmod(QFile::encodeName(target).constData(), mode_t(file.mode ? file.mode : 0644));
#endif
    if (file.time) {
        QFile dated(target);
        if (dated.open(QIODevice::ReadWrite | QIODevice::ExistingOnly))
            dated.setFileTime(QDateTime::fromSecsSinceEpoch(file.time), QFileDevice::FileModificationTime);
    }
    return true;
}

void UpdateWork::build() {
    Swap::Ready plan{package.build, latest.build, package.version, latest.version, latest.news, ready.put, ready.remove, {}, latest.big > package.build, package.nightly ? latest.inner : QString(), package.nightly ? BuildConfig::VERSION_TAG : QString()};
    ready = {};
    QDir(swap.path(QStringLiteral("new"))).removeRecursively();
    qint64 all = 0, done = 0;
    for (const Update::File& file : changedFiles)
        all += file.size;
    for (const Update::File& file : changedFiles) {
        if (stopped)
            return;
        if (!make(file)) {
            if (stopped)
                return;
            // The parts are whole, so it was the disk; or a file of this program changed meanwhile, and the next look sees that.
            QDir(swap.path(QStringLiteral("new"))).removeRecursively();
            return fail(QStringLiteral("There is no room left on this computer."));
        }
        done += file.size;
        if (file.link.isEmpty())
            plan.sums << qMakePair(places.value(file.name, file.name), file.hash);
        if (wished)
            tell(UpdateNews::Step::Checking, qMin(0.999, double(done) / double(qMax<qint64>(1, all))));
    }
    if (!swap.write(plan))
        return fail(QStringLiteral("There is no room left on this computer."));
    ready = swap.ready();       // in the order the names change
    QDir(swap.path(QStringLiteral("parts"))).removeRecursively();
    changedFiles.clear();
    asking = false;
    lock.reset();
    later->start(kAgain);
    wished ? go() : tell(UpdateNews::Step::Ready);
}

void UpdateWork::wish(bool on) {
    wished = on;
    if (!on) {
        poll->stop();
        if (ready.valid() && now.step != UpdateNews::Step::Swapping && now.step != UpdateNews::Step::Done)
            tell(UpdateNews::Step::Ready);
        else if (now.step == UpdateNews::Step::Failed)
            tell(UpdateNews::Step::None);
        return;
    }
    now.tried = false;
    if (ready.valid())
        return go();
    tell(UpdateNews::Step::Getting, now.step == UpdateNews::Step::Getting ? now.done : 0);
    check();
}

void UpdateWork::rest(bool on) {
    resting = on;
    if (on && downloads) {
        delete downloads;       // its parts stay
        downloads = nullptr;
        asking = false;
        lock.reset();
        tell(UpdateNews::Step::None);
    }
    if (!on && later && !asking)
        later->start(ready.valid() ? kAgain : kFirst);
}

void UpdateWork::go() {
    if (!wished || !ready.valid() || now.step == UpdateNews::Step::Swapping || now.step == UpdateNews::Step::Done)
        return poll->stop();
    // The next start is prepared behind everything: that can be done again later.
    Preparation::stop();
    QElapsedTimer leaving;
    for (leaving.start(); Swap::busy(root) && leaving.elapsed() < 400;)
        QThread::msleep(40);
    if (Swap::busy(root)) {
        poll->start();
        return tell(UpdateNews::Step::Waiting);
    }
    poll->stop();
    if (!lockIt())
        return fail(QStringLiteral("Another ATW window is updating already."));
    // Somebody may have used the install line meanwhile.
    package = Update::Package::read(root);
    if (package.build != ready.from) {
        ready = {};
        QFile::remove(swap.path(QStringLiteral("ready.json")));
        return fail(QStringLiteral("ATW was changed meanwhile. Start it again."));
    }
    tell(UpdateNews::Step::Checking);
    if (!swap.whole(ready, [this](double done) { tell(UpdateNews::Step::Checking, qMin(0.999, done)); })) {
        ready = {};
        QFile::remove(swap.path(QStringLiteral("ready.json")));
        // Get it again, once.
        return check();
    }
    tell(UpdateNews::Step::Swapping);
    if (!swap.forward(ready, [this](double done) { tell(UpdateNews::Step::Swapping, qMin(0.999, done)); }))
        return fail(QStringLiteral("Another program holds the files of ATW."));
    tell(UpdateNews::Step::Done, 1);
}

void UpdateWork::undo(const QString& why) {
    swap.back(ready);
    QSaveFile bad(swap.path(QStringLiteral("bad")));
    if (bad.open(QIODevice::WriteOnly)) {
        bad.write(QByteArray::number(ready.build));
        bad.commit();
    }
    wished = true;
    now.tried = true;
    fail(why);
}

// The new launcher runs and the old one is gone.
void UpdateWork::tidy() {
    if (swap.state() != Swap::State::Started)
        return;
    const bool done = lockIt() && swap.clean();
    lock.reset();
    if (!done)
        QTimer::singleShot(20000, this, &UpdateWork::tidy);
}

// ---- The window's side ----

Updater* Updater::make(QObject* parent) {
    const QString root = FS::getPackageRoot();
    if (!Update::Package::read(root).valid() || !QDir().mkpath(Swap::folder(root)))
        return nullptr;
    return new Updater(parent);
}

Updater::Updater(QObject* parent) : QObject(parent), work(new UpdateWork(FS::getPackageRoot())) {
    qRegisterMetaType<UpdateNews>("UpdateNews");
    work->moveToThread(&thread);
    connect(&thread, &QThread::finished, work, &QObject::deleteLater);
    connect(work, &UpdateWork::changed, this, [this](const UpdateNews& news) {
        now = news;
        emit changed();
    });
    thread.start(QThread::LowPriority);
    QMetaObject::invokeMethod(work, &UpdateWork::open);
    QTimer::singleShot(kTidy, work, &UpdateWork::tidy);
}

Updater::~Updater() {
    work->stopped = true;
    thread.quit();
    thread.wait();
}

void Updater::wish(bool on) {
    // A hand waits now.
    thread.setPriority(on ? QThread::NormalPriority : QThread::LowPriority);
    QMetaObject::invokeMethod(work, [work = work, on]() { work->wish(on); });
}

void Updater::rest(bool on) {
    QMetaObject::invokeMethod(work, [work = work, on]() { work->rest(on); });
}

void Updater::undo() {
    const QString why = QStringLiteral("The update did not start. You still have the old one.");
    QMetaObject::invokeMethod(work, [work = work, why]() { work->undo(why); });
}

void Updater::arrived() {
    const Swap swap(FS::getPackageRoot());
    if (swap.state() == Swap::State::Tried || swap.state() == Swap::State::Fresh)
        swap.set(Swap::State::Started);
}

bool Updater::hasArrived() { return Swap(FS::getPackageRoot()).state() == Swap::State::Started; }

UpdateNews Updater::justMade() {
    const Swap swap(FS::getPackageRoot());
    const Swap::State state = swap.state();
    const Swap::Ready ready = state == Swap::State::Tried || state == Swap::State::Fresh ? swap.ready() : Swap::Ready();
    UpdateNews news;
    if (ready.valid()) {
        news.step = UpdateNews::Step::Done;
        news.old = ready.old;
        news.version = ready.version;
        news.news = ready.news;
        const bool nightly = Update::Package::read(FS::getPackageRoot()).nightly;
        news.big = nightly || ready.big;
        // A launcher that knew nothing of our count has not shown it: then all of it happens here.
        news.retells = nightly && ready.inner.isEmpty();
        news.name(nightly ? news.retells ? UpdateNews::before(ready.from) : ready.innerOld : QString(), nightly ? news.retells ? BuildConfig::VERSION_TAG : ready.inner : QString());
    }
    return news;
}
