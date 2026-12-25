#include "versioninstaller.h"

#include <QCryptographicHash>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QProcess>
#include <QSaveFile>
#include <QStorageInfo>
#include <QThread>
#include <QUuid>

#include <algorithm>

#include "core/mods/gamemods.h"
#include "core/versions/tarball.h"
#include "util/javahost.h"
#include "util/processes.h"

#ifdef Q_OS_WIN
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#else
#include <unistd.h>
#endif
#ifdef Q_OS_LINUX
#include <csignal>
#include <sys/prctl.h>
#endif

using namespace VersionFiles;
namespace GameMods = Atw::Core::GameMods;

namespace {
const QString kSetup = QStringLiteral("data/lunar/atw-store/ATW-start.jar");
// The Java of 1.8.9 also runs our setup program, for every version.
const QString kJava = QStringLiteral("runtime/java");
const QByteArray kJavaReady = "java";
#ifdef Q_OS_MACOS
const QString kIcon = QStringLiteral("/branding/atw.icns");
#else
const QString kIcon = QStringLiteral("/minecraft.ico");
#endif
const QString kOpen = QStringLiteral("Minecraft is open. Close it and try again.");

QString native(const QString& path) { return QDir::toNativeSeparators(path); }

// In place of whatever is there, in one step.
bool move(const QString& from, const QString& to) {
#ifdef Q_OS_WIN
    return MoveFileExW(reinterpret_cast<const wchar_t*>(native(from).utf16()), reinterpret_cast<const wchar_t*>(native(to).utf16()), MOVEFILE_REPLACE_EXISTING);
#else
    return QFile::rename(from, to) || (QFile::remove(to) && QFile::rename(from, to));
#endif
}

// A virus scanner opens each new file for a moment, and two threads can make the same folder. Both pass quickly.
bool persist(const std::function<bool()>& what, int tries = 40) {
    for (int i = 0; i < tries; ++i) {
        if (what())
            return true;
        QThread::msleep(50);
    }
    return false;
}

bool moveInto(const QString& from, const QString& to) {
    return persist([&]() { return QDir().mkpath(QFileInfo(to).path()) && move(from, to); });
}

bool hardLink(const QString& from, const QString& to) {
#ifdef Q_OS_WIN
    return CreateHardLinkW(reinterpret_cast<const wchar_t*>(native(to).utf16()), reinterpret_cast<const wchar_t*>(native(from).utf16()), nullptr);
#else
    return ::link(QFile::encodeName(from).constData(), QFile::encodeName(to).constData()) == 0;
#endif
}

// A running game holds its jars and its Java open, and Windows then refuses to open them alone. Linux and the Mac would let us replace them, but
// the game reads on in the old ones and looks for new ones by name.
bool inUse(const QString& path) {
#ifdef Q_OS_WIN
    const HANDLE file = CreateFileW(reinterpret_cast<const wchar_t*>(native(path).utf16()), DELETE, FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr, OPEN_EXISTING, 0, nullptr);
    if (file != INVALID_HANDLE_VALUE) {
        CloseHandle(file);
        return false;
    }
    return GetLastError() == ERROR_SHARING_VIOLATION || GetLastError() == ERROR_ACCESS_DENIED;
#else
    return Processes::uses(path);
#endif
}

// Java ends with this program, also when that is killed. Linux wants to know before the start, Windows after it. The Mac has no such
// thing: there Java finishes what it was told, in a folder nobody else uses, and ends.
void tieBefore(QProcess& process) {
#ifdef Q_OS_LINUX
    process.setChildProcessModifier([]() { prctl(PR_SET_PDEATHSIG, SIGKILL); });
#else
    Q_UNUSED(process);
#endif
}

void tie(QProcess& process) {
#ifdef Q_OS_WIN
    static const HANDLE job = []() {
        const HANDLE made = CreateJobObjectW(nullptr, nullptr);
        JOBOBJECT_EXTENDED_LIMIT_INFORMATION limits{};
        limits.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
        SetInformationJobObject(made, JobObjectExtendedLimitInformation, &limits, sizeof(limits));
        return made;
    }();
    if (const HANDLE child = OpenProcess(PROCESS_SET_QUOTA | PROCESS_TERMINATE, FALSE, DWORD(process.processId()))) {
        AssignProcessToJobObject(job, child);
        CloseHandle(child);
    }
#else
    Q_UNUSED(process);
#endif
}

QString size(qint64 bytes) {
    return bytes >= 1000000000 ? QStringLiteral("%1 GB").arg(double(bytes) / 1e9, 0, 'f', 1) : QStringLiteral("%1 MB").arg(qMax<qint64>(1, bytes / 1000000));
}

QString owner(const QString& host) {
    if (host.contains(QLatin1String("lunar")))
        return QStringLiteral("Lunar's server");
    if (host.contains(QLatin1String("minecraft")) || host.contains(QLatin1String("mojang")))
        return QStringLiteral("Minecraft's server");
    if (host.contains(QLatin1String("azul")))
        return QStringLiteral("The server for Java");
    if (host.contains(QLatin1String("modrinth")))
        return QStringLiteral("The server for mods");
    return QStringLiteral("The ATW server");
}
}

VersionInstaller::VersionInstaller(const QString& root) : root(root), files(this), makers(this), beat(this) {
    // Opening thousands of new files is slow because each is scanned for viruses, and that waits, so more threads help.
    files.setMaxThreadCount(qBound(4, QThread::idealThreadCount(), 16));
    makers.setMaxThreadCount(4);
    beat.setInterval(100);
    connect(&beat, &QTimer::timeout, this, &VersionInstaller::tell);
}

VersionInstaller::~VersionInstaller() {
    stopping = true;
    if (downloads)
        downloads->stop();
    files.waitForDone();
    makers.waitForDone();
}

// Reading the lists takes a moment, so it waits until somebody asks.
void VersionInstaller::open() {
    if (disk && !list.versions.isEmpty())
        return;
    list = List::load(root);
    for (const File& each : list.files) {
        sizes.insert(each.hash, each.size);
        for (const auto& piece : each.pieces)
            sizes.insert(piece.first, piece.second);
    }
    for (const Object& each : list.objects)
        sizes.insert(each.hash, each.size);
    QStringList shelves{root + QStringLiteral("/versions/files")};
    if (const QString more = qEnvironmentVariable("ATW_FILES"); !more.isEmpty())
        shelves << more;    // the packager's cache
    disk.reset(new Disk(root, list, shelves, Disk::launchers()));
}

void VersionInstaller::measure() {
    open();
    disk->look();
    QHash<QString, qint64> missing;
    for (const GameVersions::Version& each : GameVersions::all()) {
        if (each.bundled())
            continue;
        qint64 bytes = 0;
        if (!GameVersions::installed(each) && each.classic())
            bytes = disk->plan(each.id).bytes;
        else if (!GameVersions::installed(each)) {
            bytes = disk->plan(each.id).bytes;
            for (const GameMods::Entry& mod : GameMods::list(each, GameVersions::modsDirectory(each)))
                if (mod.speed && !mod.present)
                    for (const GameVersions::SpeedMod& known : each.speed)
                        bytes += known.file == mod.file ? known.size : 0;
        }
        missing.insert(each.id, bytes);
    }
    emit measured(missing);
}

// ---- One install

void VersionInstaller::install(const QString& wanted) {
    id = wanted;
    version = GameVersions::find(wanted);
    trouble.clear();
    targets.clear();
    inputs.clear();
    speed.clear();
    steps.clear();
    pieced.clear();
    arriving.clear();
    plan = Plan();
    total = 0;
    downloads.reset();
    open();
    if (version.bundled() || version.id != wanted || !list.versions.contains(wanted))
        return end(QStringLiteral("This copy of ATW Client is incomplete. Unpack ATW again."));
    if (GameVersions::installed(version))
        return end({});
    if (!QDir().mkpath(disk->store() + QStringLiteral("/work")))
        return end(QStringLiteral("ATW cannot write into its folder. Move it to another place, such as your desktop, and try again."));
    lock.reset(new QLockFile(disk->store() + QStringLiteral("/lock")));
    lock->setStaleLockTime(0);
    if (!lock->tryLock(100))
        return end(QStringLiteral("Another ATW window is already downloading. Wait until it is done."));
    // Left by an install that was cut off.
    QDir(disk->store() + QStringLiteral("/work")).removeRecursively();
    QDir().mkpath(disk->store() + QStringLiteral("/work"));
    beat.start();
    begin(version);
}

void VersionInstaller::begin(const GameVersions::Version& version) {
    emit progress(id, 0, 0, QStringLiteral("Checking"));
    disk->look();
    plan = disk->plan(id);
    total = plan.bytes;
    const QString mods = GameVersions::modsDirectory(version);
    // 1.8.9 has its mods among its files.
    const GameMods::Plan more = version.classic() ? GameMods::Plan() : GameMods::prepare(version, mods);
    for (const GameVersions::SpeedMod& mod : more.missing)
        total += mod.size;
    const qint64 room = QStorageInfo(root).bytesAvailable(), needed = plan.room + 200000000;
    if (room >= 0 && room < needed)
        return fail(QStringLiteral("Your disk is almost full. Minecraft %1 needs %2, and %3 are free.").arg(id, size(needed), size(room)));

    downloads.reset(new Downloads);
    if (const int patience = qEnvironmentVariableIntValue("ATW_PATIENCE"))
        downloads->setPatience(patience);
    connect(downloads.get(), &Downloads::arrived, this, [this](const QByteArray& hash, const QByteArray& data) {
        place(hash, sizes.value(hash) >= Downloads::kLarge ? From::Part : From::Memory, data);
    });
    connect(downloads.get(), &Downloads::skipped, this, [this](const QByteArray& hash) {
        arriving.remove(hash);
        advance();
    });
    connect(downloads.get(), &Downloads::failed, this, &VersionInstaller::refused);

    // What is made from downloads knows what it waits for before the first one arrives.
    auto waits = [this](const QVector<int>& numbers) {
        QSet<QByteArray> hashes;
        for (const int number : numbers)
            hashes.insert(list.files[number].hash);
        for (const int number : plan.files)
            if (list.files[number].to == kSetup)
                hashes.insert(list.files[number].hash);
        return hashes;
    };
    // The Java that does the work below may be on its way as well.
    const bool noJava = std::any_of(plan.folders.begin(), plan.folders.end(), [this](int number) { return list.folders[number].to == kJava; });
    for (const int number : plan.folders) {
        QVector<int> needs = list.folders[number].unpack;
        for (const auto& inside : list.folders[number].with)
            needs << inside.second;
        QSet<QByteArray> before = waits(needs);
        const bool java = list.folders[number].to == kJava;
        if (noJava && !java)
            before.insert(kJavaReady);
        steps.append({before, [this, number]() { return makeFolder(list.folders[number]); }, [this, number, java]() {
            disk->remember(list.folders[number].to, list.folders[number].key);
            for (Step& step : steps)
                if (java)
                    step.waits.remove(kJavaReady);
        }});
    }
    if (!plan.jars.isEmpty()) {
        QVector<int> needs;
        for (const int number : plan.jars)
            needs << list.jars[number].file;
        QSet<QByteArray> before = waits(needs);
        if (noJava)
            before.insert(kJavaReady);
        steps.append({before, [this]() { return makeJars(plan.jars); }, [this]() {
            for (const int number : plan.jars)
                disk->remember(list.jars[number].to, list.jars[number].made);
        }});
    }

    // Java makes the rest, and with these it shows the player's skin while the rest is on its way.
    early.clear();
    auto soon = [this](int number) {
        early.insert(list.files[number].hash);
        for (const auto& piece : list.files[number].pieces)
            early.insert(piece.first);
    };
    for (const int number : plan.folders)
        if (list.folders[number].to == kJava) {
            for (const int archive : list.folders[number].unpack)
                soon(archive);
            for (const auto& inside : list.folders[number].with)
                soon(inside.second);
        }
    for (const int number : plan.files)
        if (const QString& to = list.files[number].to; to.startsWith(QLatin1String("runtime/weave/vanilla-")) || to.contains(QLatin1String("/.weave/mods/ATWRebrand")) || to.contains(QLatin1String("/libraries/com/google/code/gson/")))
            soon(number);
    for (const int number : plan.files)
        fetch(number, false);
    for (const int number : plan.inputs)
        fetch(number, true);
    for (const int number : plan.objects)
        fetch(list.objects[number]);
    for (const int number : std::as_const(pieced))
        join(number);
    for (const GameVersions::SpeedMod& mod : more.missing) {
        // Comes as one of the version's own files, and the start puts it in.
        if (mod.here())
            continue;
        speed.insert(mod.sha512, mod);
        arriving.insert(mod.sha512);
        downloads->add({mod.sha512, mod.size, list.address(mod.url, mod.sha512), {}, true});
    }
    // The same content in 1.8.9 or in another launcher. If somebody changed it there, ours is downloaded after all.
    auto reuse = [this](const QString& source, const QString& to, const QByteArray& hash, bool link, const std::function<void()>& instead) {
        const QString target = disk->path(to), stage = temporary();
        auto good = QSharedPointer<bool>::create(false);
        work([this, source, target, stage, hash, link, good]() -> QString {
            if (!sameHash(source, hash))
                return {};
            if (!persist([&]() { return (link && hardLink(source, stage)) || QFile::copy(source, stage); }, 5) || !moveInto(stage, target))
                return writeTrouble(target);
            // A copy keeps the write protection of what it was made from, and the next version of the file could not replace it.
            if (!link)
                QFile::setPermissions(target, QFile::permissions(target) | QFile::WriteOwner | QFile::WriteUser);
            *good = true;
            return {};
        }, [this, to, hash, link, good, instead](const QString& why) {
            if (!why.isEmpty())
                return fail(why);
            if (*good) {
                if (!link)
                    disk->remember(to, hash);
                return;
            }
            instead();
            downloads->start();
        });
    };
    for (const int number : plan.copies) {
        const File& file = list.files[number];
        const bool ours = !file.same.isEmpty() && QFileInfo(disk->path(file.same)).size() == file.size;
        reuse(ours ? disk->path(file.same) : disk->nearby(file), file.to, file.hash, false, [this, number]() { fetch(number, false); });
    }
    for (const int number : plan.links) {
        const Object& object = list.objects[number];
        reuse(disk->path(Disk::classicObject(object.hash)), Disk::object(object.hash), object.hash, true, [this, number]() { fetch(list.objects[number]); });
    }
    for (const int number : plan.others) {
        const Object& object = list.objects[number];
        reuse(disk->nearby(object), Disk::object(object.hash), object.hash, false, [this, number]() { fetch(list.objects[number]); });
    }
    if (trouble.isEmpty())
        downloads->start();
    advance();
}

void VersionInstaller::fetch(int number, bool input) {
    const File& file = list.files[number];
    if (input)
        inputs.insert(file.hash);
    else
        targets[file.hash] << file.to;
    if (arriving.contains(file.hash))
        return;
    if (file.pieces.isEmpty() || !disk->shelf(file.hash, file.size).isEmpty())
        return download(file.hash, file.size, list.address(file));
    arriving.insert(file.hash);
    pieced << number;
    for (const auto& piece : file.pieces) {
        inputs.insert(piece.first);
        if (!arriving.contains(piece.first))
            download(piece.first, piece.second, list.address(list.server.isEmpty() ? QString() : list.server + QString::fromLatin1(piece.first), piece.first));
    }
}

// Once all pieces are here, the file goes where it belongs, and what is made from it can begin.
void VersionInstaller::join(int number) {
    const File file = list.files[number];
    QStringList places;
    for (const QString& to : targets.value(file.hash))
        places << disk->path(to);
    if (inputs.contains(file.hash))
        places << disk->part(file.hash);
    QSet<QByteArray> before;
    for (const auto& piece : file.pieces)
        before.insert(piece.first);
    steps.append({before, [this, file, places]() { return makeWhole(file, places); }, [this, file]() { placed(file.hash, {}, false); }});
}

QString VersionInstaller::makeWhole(const File& file, const QStringList& places) const {
    for (const QString& to : places) {
        const QString stage = temporary();
        QFile whole(stage);
        QCryptographicHash sum(file.hash.size() == 40 ? QCryptographicHash::Sha1 : file.hash.size() == 64 ? QCryptographicHash::Sha256 : QCryptographicHash::Sha512);
        if (!whole.open(QIODevice::WriteOnly))
            return writeTrouble(to);
        for (const auto& piece : file.pieces) {
            const QString shelf = disk->shelf(piece.first, piece.second);
            QFile from(shelf.isEmpty() ? disk->part(piece.first) : shelf);
            const QByteArray bytes = from.open(QIODevice::ReadOnly) ? qUncompress(from.readAll()) : QByteArray();
            sum.addData(bytes);
            if (whole.write(bytes) != bytes.size())
                return writeTrouble(to);
        }
        if (!whole.flush())
            return writeTrouble(to);
        whole.close();
        if (sum.result().toHex() != file.hash)
            return QStringLiteral("Minecraft %1 could not be prepared: %2 is not what it should be.").arg(id, QFileInfo(to).fileName());
        if (!moveInto(stage, to))
            return writeTrouble(to);
    }
    return {};
}

void VersionInstaller::fetch(const Object& object) {
    targets[object.hash] << Disk::object(object.hash);
    if (!arriving.contains(object.hash))
        download(object.hash, object.size, list.address(object));
}

void VersionInstaller::download(const QByteArray& hash, qint64 size, const QString& address) {
    arriving.insert(hash);
    if (!disk->shelf(hash, size).isEmpty()) {
        // After everything has been asked for, because one content can go to several places.
        QMetaObject::invokeMethod(this, [this, hash]() { place(hash, From::Shelf); }, Qt::QueuedConnection);
        return;
    }
    if (address.isEmpty())
        return fail(QStringLiteral("This copy of ATW Client is incomplete. Unpack ATW again."));
    downloads->add({hash, size, address, size >= Downloads::kLarge ? disk->part(hash) : QString(), false, early.contains(hash)});
}

// ---- What arrives

void VersionInstaller::place(const QByteArray& hash, From from, const QByteArray& data) {
    if (!trouble.isEmpty() || stopping || !arriving.contains(hash))
        return;
    if (speed.contains(hash)) {
        // Without one the game starts too, and the start asks for it again.
        GameMods::install(speed.value(hash), data, GameVersions::modsDirectory(version), nullptr);
        arriving.remove(hash);
        return advance();
    }
    const bool input = inputs.contains(hash);
    const QStringList places = targets.value(hash);
    const QString part = disk->part(hash), source = from == From::Shelf ? disk->shelf(hash, sizes.value(hash)) : part;
    auto damaged = QSharedPointer<bool>::create(false);
    work([this, hash, from, data, input, places, part, source, damaged]() -> QString {
        QByteArray bytes = data;
        if (from == From::Shelf) {
            QFile file(source);
            if (file.open(QIODevice::ReadOnly))
                bytes = file.readAll();
        }
        if (from != From::Part && hashOf(bytes, hash) != hash) {
            *damaged = from == From::Memory;
            return *damaged ? QString() : QStringLiteral("A file in this copy of ATW Client is damaged. Unpack ATW again.");
        }
        QStringList wanted;
        for (const QString& to : places)
            wanted << disk->path(to);
        if (input && from == From::Memory)
            wanted << part;
        for (int i = 0; i < wanted.size(); ++i) {
            const QString stage = temporary();
            QFile file(stage);
            // The part itself moves to its last place, unless something is still made from it.
            const bool whole = from == From::Part && !input && i + 1 == wanted.size();
            const bool there = whole || (from == From::Part ? persist([&]() { return QFile::copy(source, stage); }, 5) : file.open(QIODevice::WriteOnly) && file.write(bytes) == bytes.size() && file.flush());
            file.close();
            if (!there || !moveInto(whole ? source : stage, wanted[i]))
                return writeTrouble(wanted[i]);
        }
        return {};
    }, [this, hash, damaged](const QString& why) { placed(hash, why, *damaged); });
}

void VersionInstaller::placed(const QByteArray& hash, const QString& why, bool damaged) {
    if (!why.isEmpty())
        return fail(why);
    if (damaged)
        return downloads->again(hash);
    for (const QString& to : targets.value(hash))
        if (!to.contains(QLatin1String("/assets/objects/")))
            disk->remember(to, hash);
    arriving.remove(hash);
    for (Step& step : steps)
        step.waits.remove(hash);
}

void VersionInstaller::work(const std::function<QString()>& job, const std::function<void(const QString&)>& then) {
    ++busy;
    files.start([this, job, then]() {
        const QString why = stopping ? QString() : job();
        QMetaObject::invokeMethod(this, [this, why, then]() {
            --busy;
            if (!stopping && trouble.isEmpty())
                then(why);
            advance();
        }, Qt::QueuedConnection);
    });
}

// Called after everything that could have been the last thing somebody waits for.
void VersionInstaller::advance() {
    if (id.isEmpty())
        return;
    if (stopping || !trouble.isEmpty()) {
        if (downloads)
            downloads->stop();
        if (busy == 0)
            end(trouble);
        return;
    }
    for (int i = int(steps.size()) - 1; i >= 0; --i) {
        if (!steps[i].waits.isEmpty())
            continue;
        const Step step = steps.takeAt(i);
        ++busy;
        makers.start([this, step]() {
            const QString why = stopping ? QString() : step.run();
            QMetaObject::invokeMethod(this, [this, step, why]() {
                --busy;
                if (!stopping)
                    why.isEmpty() ? step.done() : fail(why);
                advance();
            }, Qt::QueuedConnection);
        });
    }
    if (busy == 0 && steps.isEmpty() && arriving.isEmpty())
        complete();
}

void VersionInstaller::complete() {
    // Once more over everything, before anybody is told that the version can start.
    disk->look();
    const Plan left = disk->plan(id);
#ifdef Q_OS_WIN
    const QString maybe = QStringLiteral(" A virus scanner may have taken them.");
#else
    const QString maybe;
#endif
    if (!left.files.isEmpty() || !left.folders.isEmpty() || !left.jars.isEmpty() || !left.objects.isEmpty() || !left.copies.isEmpty() || !left.links.isEmpty() || !left.others.isEmpty())
        return fail(QStringLiteral("Some files of Minecraft %1 disappeared while it was being prepared. Try again.").arg(id) + maybe);
    const QString mark = GameVersions::mark(version);
    QSaveFile file(mark);
    if (!QDir().mkpath(QFileInfo(mark).path()) || !file.open(QIODevice::WriteOnly) || file.write(version.pin) != version.pin.size() || !file.commit())
        return fail(writeTrouble(mark));
    // Archives that have done their work, now or in an install that was cut off, and parts no version asks for any more.
    QSet<QString> wanted;
    for (const File& each : list.files)
        wanted.insert(QString::fromLatin1(each.hash));
    // Of a version whose download was stopped.
    for (const File& each : list.files)
        if (!each.pieces.isEmpty() && !each.to.isEmpty() && QFileInfo(disk->path(each.to)).size() != each.size)
            for (const auto& piece : each.pieces)
                wanted.insert(QString::fromLatin1(piece.first));
    for (const Object& each : list.objects)
        wanted.insert(QString::fromLatin1(each.hash));
    for (const Jar& jar : list.jars)
        if (disk->has(jar.to, jar.made, jar.size))
            wanted.remove(QString::fromLatin1(list.files[jar.file].hash));
    for (const Folder& folder : list.folders)
        if (disk->has(folder)) {
            for (const int archive : folder.unpack)
                wanted.remove(QString::fromLatin1(list.files[archive].hash));
            for (const auto& inside : folder.with)
                wanted.remove(QString::fromLatin1(list.files[inside.second].hash));
        }
    const QDir parts(disk->store() + QStringLiteral("/parts"));
    for (const QString& name : parts.entryList(QDir::Files))
        if (!wanted.contains(name))
            QFile::remove(parts.filePath(name));
    end({});
}

void VersionInstaller::fail(const QString& why) {
    if (trouble.isEmpty())
        trouble = why;
    if (downloads)
        downloads->stop();
    QMetaObject::invokeMethod(this, &VersionInstaller::advance, Qt::QueuedConnection);
}

void VersionInstaller::end(const QString& why) {
    beat.stop();
    if (downloads) {
        downloads->stop();
        downloads.release()->deleteLater();    // it may be the one calling
    }
    if (lock && lock->isLocked())
        QDir(disk->store() + QStringLiteral("/work")).removeRecursively();
    lock.reset();
    const QString done = id;
    id.clear();
    emit finished(done, why);
    measure();
}

void VersionInstaller::tell() {
    if (stopping)
        return advance();
    const qint64 done = downloads ? qMin(downloads->received(), total) : 0;
    emit progress(id, done, total, downloads && downloads->waitingForInternet() ? QStringLiteral("No internet") : !arriving.isEmpty() ? QStringLiteral("Downloading") : QStringLiteral("Preparing"));
}

void VersionInstaller::refused(Downloads::Problem problem, const QString& host, int status) {
    switch (problem) {
    case Downloads::Problem::Offline:
        return fail(QStringLiteral("No internet connection. What has arrived is kept. Try again when you are online."));
    case Downloads::Problem::Clock:
        return fail(QStringLiteral("A safe connection was not possible. Check that the date and time of your computer are right."));
    case Downloads::Problem::Server:
        if (status == 0)
            return fail(QStringLiteral("%1 does not answer right now. What has arrived is kept. Try again later.").arg(owner(host)));
        return fail(QStringLiteral("%1 does not give out a file right now (error %2). Try again later. If that does not help, get the newest ATW Client.").arg(owner(host)).arg(status));
    case Downloads::Problem::Damaged:
        return fail(QStringLiteral("A file from %1 keeps arriving damaged. Try again later.").arg(QString(owner(host)).replace(0, 1, owner(host).left(1).toLower())));
    case Downloads::Problem::Disk:
        return fail(writeTrouble(disk->store()));
    }
}

// ---- What is made from it

QString VersionInstaller::temporary() const {
    return disk->store() + QStringLiteral("/work/") + QUuid::createUuid().toString(QUuid::Id128);
}

QString VersionInstaller::writeTrouble(const QString& path) const {
    if (const QStorageInfo place(root); place.isValid() && place.bytesAvailable() < 100000000)
        return QStringLiteral("Your disk is full. Free some space and try again. What has arrived is kept.");
    if (QFileInfo::exists(path) && inUse(path))
        return kOpen;
    return QStringLiteral("ATW could not write a file: %1. Close other programs that may use it and try again.").arg(native(QDir(root).relativeFilePath(path)));
}

QString VersionInstaller::input(int number) const {
    const File& file = list.files[number];
    const QString there = disk->shelf(file.hash, file.size);
    return there.isEmpty() ? disk->part(file.hash) : there;
}

// Our Java program in its own process: the package's Java has everything for it, whatever the player has installed.
QString VersionInstaller::runSetup(const QStringList& jobs) {
    const QString orders = temporary();
    QFile file(orders);
    if (!file.open(QIODevice::WriteOnly) || file.write(jobs.join(QLatin1Char('\n')).toUtf8() + '\n') < 0)
        return writeTrouble(orders);
    file.close();
    QProcess java;
    for (const char* name : {"java.exe", "javaw.exe", "ATW Client.exe", "java"})
        if (const QString program = root + QStringLiteral("/runtime/java/bin/") + QLatin1String(name); java.program().isEmpty() && QFileInfo::exists(program))
            java.setProgram(program);
    if (java.program().isEmpty())
        return QStringLiteral("Java is missing from this copy of ATW Client. Unpack ATW again.");
    QProcessEnvironment environment = QProcessEnvironment::systemEnvironment();
    for (const char* name : {"JAVA_OPTS", "_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS"})
        environment.remove(QString::fromLatin1(name));
    java.setProcessEnvironment(environment);
    // Relative paths: Java reads its command line in the system's code page, which may not have the letters of a user's name.
    java.setWorkingDirectory(root);
    java.setArguments({QStringLiteral("-Xmx1500m"), QStringLiteral("-XX:+UseParallelGC"), QStringLiteral("-XX:-UsePerfData"), QStringLiteral("-cp"), kSetup,
                       QStringLiteral("com.atw.start.Setup"), QDir(root).relativeFilePath(orders)});
    java.setProcessChannelMode(QProcess::MergedChannels);
    java.setStandardInputFile(QProcess::nullDevice());
#ifdef Q_OS_WIN
    java.setCreateProcessArgumentsModifier([](QProcess::CreateProcessArguments* arguments) { arguments->flags |= CREATE_NO_WINDOW; });
#endif
    tieBefore(java);
    java.start();
    if (!java.waitForStarted(15000))
        return QStringLiteral("Java could not be started: ") + java.errorString();
    tie(java);
    while (!java.waitForFinished(200)) {
        if (java.state() == QProcess::NotRunning)
            break;
        if (stopping) {
            java.kill();
            java.waitForFinished(5000);
            return {};
        }
    }
    QFile::remove(orders);
    if (java.exitStatus() == QProcess::NormalExit && java.exitCode() == 0)
        return {};
    const QString said = QString::fromLocal8Bit(java.readAll()).trimmed().section(QLatin1Char('\n'), -1);
    if (const QStorageInfo place(root); place.isValid() && place.bytesAvailable() < 100000000)
        return writeTrouble(root);
    return QStringLiteral("Minecraft %1 could not be prepared: %2").arg(id, said.isEmpty() ? QStringLiteral("Java stopped (%1).").arg(java.exitCode()) : said);
}

QString VersionInstaller::makeFolder(const Folder& folder) {
    const QString stage = temporary(), target = disk->path(folder.to);
    if (!persist([&]() { return QDir().mkpath(stage) && QDir().mkpath(QFileInfo(target).path()); }))
        return writeTrouble(target);
    QStringList unpack{QStringLiteral("unpack"), stage, QString::number(folder.strip)};
    for (const int number : folder.unpack) {
#ifdef Q_OS_WIN
        // The first Java has none that could unpack it, and Windows has a program for that since 2018.
        if (folder.to == kJava) {
            QProcess tar;
            tar.setProgram(qEnvironmentVariable("SystemRoot", QStringLiteral("C:/Windows")) + QStringLiteral("/System32/tar.exe"));
            // Relative paths, because it cannot open one with letters the system's code page doesn't have, as in some users' names.
            const QDir here(root);
            tar.setWorkingDirectory(root);
            tar.setArguments({QStringLiteral("-xf"), native(here.relativeFilePath(input(number))), QStringLiteral("--strip-components"), QString::number(folder.strip),
                              QStringLiteral("-C"), native(here.relativeFilePath(stage))});
            tar.setCreateProcessArgumentsModifier([](QProcess::CreateProcessArguments* arguments) { arguments->flags |= CREATE_NO_WINDOW; });
            tar.start();
            if (!tar.waitForStarted(15000) || !tar.waitForFinished(300000) || tar.exitStatus() != QProcess::NormalExit || tar.exitCode() != 0)
                return QStringLiteral("Java could not be unpacked. This needs Windows 10 or newer.");
            continue;
        }
#endif
        if (!Tarball::is(input(number)))
            unpack << input(number);
        else if (const QString why = Tarball::unpack(input(number), stage, folder.strip); !why.isEmpty())
            return QStringLiteral("Minecraft %1 could not be prepared: %2").arg(id, why);
    }
    if (unpack.size() > 3)
        if (const QString why = runSetup({unpack.join(QLatin1Char('\t'))}); !why.isEmpty() || stopping)
            return why;
    for (const auto& inside : folder.with) {
        const QString to = stage + QLatin1Char('/') + inside.first;
        if (!persist([&]() { return QDir().mkpath(QFileInfo(to).path()) && (!QFileInfo::exists(to) || QFile::remove(to)) && QFile::copy(input(inside.second), to); }))
            return writeTrouble(to);
    }
    if (folder.page)
        if (const QString why = runSetup({QStringLiteral("page\t") + stage}); !why.isEmpty() || stopping)
            return why;
    if (folder.java)
        if (const QString why = JavaHost::make(stage + QStringLiteral("/bin"), root + kIcon); !why.isEmpty())
            return why;
    const QString old = temporary();
#ifndef Q_OS_WIN
    if (inUse(target))      // Windows refuses to move it by itself
        return kOpen;
#endif
    if (QFileInfo::exists(target) && !persist([&]() { return QDir().rename(target, old); }))
        return kOpen;
    // The programs in it are scanned longer.
    return persist([&]() { return QDir().rename(stage, target); }, 200) ? QString() : writeTrouble(target);
}

QString VersionInstaller::makeJars(const QVector<int>& jars) {
    const QString stage = temporary();
    if (!persist([&]() { return QDir().mkpath(stage); }))
        return writeTrouble(stage);
    QStringList jobs;
    bool patch = false;
    for (const int number : jars) {
        const Jar& jar = list.jars[number];
        jobs << (jar.brand ? QStringLiteral("brand\t") : QStringLiteral("copy\t")) + input(jar.file) + QLatin1Char('\t') + stage + QLatin1Char('/') + QFileInfo(jar.to).fileName();
        patch = patch || jar.patch;
    }
    if (patch)
        jobs << QStringLiteral("patch\t") + stage;
    if (const QString why = runSetup(jobs); !why.isEmpty() || stopping)
        return why;
    for (const int number : jars) {
        const Jar& jar = list.jars[number];
        const QString made = stage + QLatin1Char('/') + QFileInfo(jar.to).fileName(), target = disk->path(jar.to);
        if (!sameHash(made, jar.made))
            return QStringLiteral("Minecraft %1 could not be prepared: %2 is not what it should be.").arg(id, QFileInfo(jar.to).fileName());
        if (QFileInfo::exists(target) && inUse(target))
            return kOpen;
    }
    for (const int number : jars) {
        const QString target = disk->path(list.jars[number].to);
        if (!moveInto(stage + QLatin1Char('/') + QFileInfo(target).fileName(), target))
            return writeTrouble(target);
    }
    return {};
}

// ---- Taking one away

void VersionInstaller::remove(const QString& wanted) {
    open();
    const GameVersions::Version& gone = GameVersions::find(wanted);
    if (gone.classic() || gone.id != wanted || !list.versions.contains(wanted))
        return emit finished(wanted, {});
    QLockFile only(disk->store() + QStringLiteral("/lock"));
    only.setStaleLockTime(0);
    if (!QDir().mkpath(disk->store()) || !only.tryLock(100))
        return emit finished(wanted, QStringLiteral("Another ATW window is downloading. Wait until it is done."));
    emit progress(wanted, 0, 0, QStringLiteral("Removing"));
    QStringList others;
    bool shared = false;
    for (const GameVersions::Version& each : GameVersions::all())
        if (!each.bundled() && each.id != wanted && GameVersions::installed(each)) {
            others << each.id;
            shared = shared || each.java == gone.java;
        }
    // Its own jar of Lunar's is open while it runs. Java too, if no other version could be using it.
    for (const int number : list.versions[wanted].files) {
        const QString& to = list.files[number].to;
        const bool own = std::none_of(others.begin(), others.end(), [&](const QString& other) { return list.versions[other].files.contains(number); });
        if (own && to.startsWith(QLatin1String("data/lunar/offline/multiver/")) && to.endsWith(QLatin1String(".jar")) && inUse(disk->path(to)))
            return emit finished(wanted, QStringLiteral("Minecraft %1 is open. Close it and try again.").arg(wanted));
    }
    if (!shared && inUse(JavaHost::program(disk->path(gone.java) + QStringLiteral("/bin"))))
        return emit finished(wanted, QStringLiteral("Minecraft %1 is open. Close it and try again.").arg(wanted));
    QFile::remove(GameVersions::mark(gone));
    disk->look();
    const QStringList stayed = disk->remove(wanted, others);
    // What starts have left behind for later ones.
    QDir(disk->path(QStringLiteral("data/lunar/offline/multiver/cache") + (others.isEmpty() ? QString() : QStringLiteral("/atw-jvm/") + wanted))).removeRecursively();
    QFile::remove(disk->path(QStringLiteral("data/tmp/java-args-%1.txt").arg(wanted)));
    only.unlock();
    emit finished(wanted, stayed.isEmpty() ? QString() : QStringLiteral("Some files of Minecraft %1 are in use and stay for now. Close Minecraft and remove it again.").arg(wanted));
    measure();
}
