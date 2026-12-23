#include "versionstore.h"

#include <algorithm>

#include "core/versions/gameversions.h"
#include "core/versions/versioninstaller.h"
#include "util/fs.h"

VersionStore::VersionStore(QObject* parent) : QObject(parent), installer(new VersionInstaller(FS::getPackageRoot())) {
    qRegisterMetaType<QHash<QString, qint64>>("QHash<QString,qint64>");
    installer->moveToThread(&thread);
    connect(&thread, &QThread::finished, installer, &QObject::deleteLater);
    connect(installer, &VersionInstaller::measured, this, [this](const QHash<QString, qint64>& sizes) {
        const QHash<QString, qint64> before = missing;
        missing = sizes;
        for (auto each = sizes.cbegin(); each != sizes.cend(); ++each)
            if (before.value(each.key(), -1) != each.value())
                emit changed(each.key());
    });
    connect(installer, &VersionInstaller::progress, this, [this](const QString& id, qint64 done, qint64 total, const QString& words) {
        if (jobs.isEmpty() || jobs.first().id != id || stopping || (now.done == done && now.total == total && now.words == words))
            return;
        now = {done, total, words};
        emit changed(id);
    });
    connect(installer, &VersionInstaller::finished, this, &VersionStore::ended);
    thread.start(QThread::LowPriority);
    if (GameVersions::all().size() > 1)
        QMetaObject::invokeMethod(installer, &VersionInstaller::measure, Qt::QueuedConnection);
}

VersionStore::~VersionStore() {
    installer->cancel();
    thread.quit();
    thread.wait();
}

VersionStore::State VersionStore::state(const QString& id) const {
    for (int i = 0; i < jobs.size(); ++i)
        if (jobs[i].id == id && !(i == 0 && stopping))
            return i == 0 ? State::Loading : State::Waiting;
    const GameVersions::Version& version = GameVersions::find(id);
    return version.id == id && GameVersions::installed(version) ? State::Ready : State::Missing;
}

VersionStore::Progress VersionStore::progress(const QString& id) const {
    if (state(id) == State::Waiting)
        return {0, 0, QStringLiteral("Waiting")};
    return state(id) == State::Loading ? now : Progress();
}

qint64 VersionStore::missingBytes(const QString& id) const {
    return missing.value(id);
}

void VersionStore::install(const QString& id) {
    if (state(id) != State::Missing)
        return;
    jobs.append({id});
    if (jobs.size() == 1)
        next();
    emit changed(id);
}

void VersionStore::cancel(const QString& id) {
    for (int i = 0; i < jobs.size(); ++i) {
        if (jobs[i].id != id || jobs[i].removing || (i == 0 && stopping))
            continue;
        if (i == 0) {
            stopping = true;    // it stays in its place until the thread has let go of everything
            installer->cancel();
        } else {
            jobs.removeAt(i);
        }
        emit changed(id);
        return;
    }
}

void VersionStore::remove(const QString& id) {
    if (id == QLatin1String(GameVersions::kClassic) || state(id) == State::Waiting || state(id) == State::Loading)
        return;
    jobs.append({id, true});
    if (jobs.size() == 1)
        next();
    emit changed(id);
}

void VersionStore::next() {
    stopping = false;
    now = {};
    if (jobs.isEmpty())
        return;
    now.words = jobs.first().removing ? QStringLiteral("Removing") : QStringLiteral("Checking");
    installer->allow();
    const Job job = jobs.first();
    QMetaObject::invokeMethod(installer, [installer = installer, job]() { job.removing ? installer->remove(job.id) : installer->install(job.id); }, Qt::QueuedConnection);
}

void VersionStore::ended(const QString& id, const QString& why) {
    const bool cancelled = stopping;
    if (!jobs.isEmpty())
        jobs.removeFirst();
    next();
    emit changed(id);
    if (!why.isEmpty() && !cancelled)
        emit failed(id, why);
    if (!jobs.isEmpty())
        emit changed(jobs.first().id);
}
