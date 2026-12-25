#include "preparation.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDateTime>
#include <QDir>
#include <QElapsedTimer>
#include <QEventLoop>
#include <QFile>
#include <QFileInfo>
#include <QLockFile>
#include <QProcess>
#include <QSaveFile>
#include <QStorageInfo>
#include <QTextStream>
#include <QTimer>
#ifdef Q_OS_WIN
#include <windows.h>
#else
#include <csignal>
#include <sys/types.h>
#endif

#include "buildconfig.h"
#include "config/config.h"
#include "core/shaders/shaderfiles.h"
#include "launch/classarchive.h"
#include "launch/offlinelauncher.h"
#include "launch/speedmods.h"
#include "util/fs.h"

namespace {
constexpr qint64 kRoom = qint64(1) << 30;       // a cache takes about 70 MB, and Java's archive 200 more
constexpr int kLongest = 20 * 60 * 1000;     // a weak computer that is busy; Java itself notices when it no longer gets on
constexpr int kStuck = 5;                       // what ClassCache.watch ends with
constexpr int kPatience = 90 * 1000;            // of a player who pressed LAUNCH

QString store(const QString& name) {
    return FS::combinePaths(GameVersions::lunarDirectory(), QStringLiteral("atw-store/prepared"), name);
}

QString pidPath(const GameVersions::Version& version) { return store(version.id + QStringLiteral(".pid")); }

// Until now it left every core to whatever else runs. Only Windows lets a program take that back.
void hurry(const GameVersions::Version& version) {
#ifdef Q_OS_WIN
    QFile file(pidPath(version));
    if (!file.open(QIODevice::ReadOnly))
        return;
    if (const HANDLE process = OpenProcess(PROCESS_SET_INFORMATION, FALSE, file.readAll().toULong())) {
        SetPriorityClass(process, NORMAL_PRIORITY_CLASS);
        CloseHandle(process);
    }
#else
    Q_UNUSED(version)
#endif
}

QString lockPath(const GameVersions::Version& version) { return store(version.id + QStringLiteral(".lock")); }

// Everything the class cache depends on, by name, size and date. The game itself looks at the contents, and says so when this was too careful.
QByteArray stamp(const GameVersions::Version& version) {
    QCryptographicHash sum(QCryptographicHash::Sha1);
    sum.addData(QByteArray((BuildConfig::VERSION + BuildConfig::VERSION_TAG).toUtf8()) + '\n' + version.id.toUtf8() + '\n' + version.pin + '\n');
    QStringList folders{version.classic() ? FS::getWeaveModsDirectory() : GameVersions::modsDirectory(version)};
    if (version.classic())
        folders << FS::combinePaths(FS::getLunarDirectory(), QStringLiteral("offline/multiver")) << FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime/weave"));
    for (const QString& folder : folders)
        for (const QFileInfo& file : QDir(folder).entryInfoList({QStringLiteral("*.jar")}, QDir::Files, QDir::Name))
            sum.addData(file.fileName().toUtf8() + ' ' + QByteArray::number(file.size()) + ' ' + QByteArray::number(file.lastModified().toSecsSinceEpoch()) + '\n');
    return sum.result().toHex();
}

// Puts in, gets and holds back the same mods as a start does. With others the cache would be made for a game nobody plays, and the first start would make its own.
void settle(const GameVersions::Version& version, const Config& config) {
    const QString game = GameVersions::gameDirectory(config);
    SpeedMods mods(version, FS::combinePaths(game, QStringLiteral("mods")));
    mods.ownRenderer = ShaderFiles(version.id, game).renderer() == QLatin1String(ShaderFiles::kMetal);
    QEventLoop loop;
    QObject::connect(&mods, &SpeedMods::finished, &loop, &QEventLoop::quit);
    mods.start();
    loop.exec();
}

QByteArray saved(const GameVersions::Version& version) {
    QFile file(store(version.id + QStringLiteral(".txt")));
    return file.open(QIODevice::ReadOnly) ? file.readAll().trimmed() : QByteArray();
}
}

void Preparation::stop() {
    const auto end = [](qint64 pid) {
        if (pid <= 0)
            return;
#ifdef Q_OS_WIN
        if (const HANDLE process = OpenProcess(PROCESS_TERMINATE, FALSE, DWORD(pid))) {
            TerminateProcess(process, 1);
            CloseHandle(process);
        }
#else
        ::kill(pid_t(pid), SIGTERM);
#endif
    };
    // Ours first, or it would try once more with a new Java. Only somebody who still holds the lock is the one it names.
    for (const GameVersions::Version& version : GameVersions::all()) {
        QLockFile lock(lockPath(version));
        lock.setStaleLockTime(0);
        if (!QFileInfo::exists(lockPath(version)) || lock.tryLock(0))
            continue;
        qint64 pid = 0;
        QString host, program;
        if (lock.getLockInfo(&pid, &host, &program))
            end(pid);
        QFile java(pidPath(version));
        if (java.open(QIODevice::ReadOnly))
            end(java.readAll().toLongLong());
        java.close();
        java.remove();
    }
}

QString Preparation::list(const GameVersions::Version& version) {
    const QString path = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("versions/starts"), version.id + QStringLiteral(".txt.gz"));
    return QFileInfo::exists(path) ? path : QString();
}

bool Preparation::wanted(const GameVersions::Version& version) {
    return !qEnvironmentVariableIsSet("ATW_NO_PREPARE") && GameVersions::installed(version) && saved(version) != stamp(version);
}

void Preparation::begin(const GameVersions::Version& version) {
    // One at a time, whoever asks.
    QLockFile all(store(QStringLiteral("all.lock")));
    all.setStaleLockTime(0);
    if (!wanted(version) || !QDir().mkpath(store(QString())) || !all.tryLock(0))
        return;
    all.unlock();
    QProcess::startDetached(FS::program(QStringLiteral("atw-launch")),
                            {QStringLiteral("--prepare"), version.id}, FS::getPackageRoot());
}

int Preparation::run(const Config& config) {
    const GameVersions::Version& version = GameVersions::find(config.gameVersion);
    if (version.id != config.gameVersion || !GameVersions::installed(version))
        return 1;
    if (!QDir().mkpath(store(QString())) || QStorageInfo(GameVersions::lunarDirectory()).bytesAvailable() < kRoom)
        return 1;
    // One for the version, which a start looks at, and one for the computer's cores.
    QLockFile own(lockPath(version)), all(store(QStringLiteral("all.lock")));
    own.setStaleLockTime(0);
    all.setStaleLockTime(0);
    if (!own.tryLock(0))
        return 0;
    if (!all.tryLock(kLongest))
        return 0;
    if (!version.classic())
        settle(version, config);
    if (!wanted(version))
        return 0;
    int code = kStuck;
    // Now and then its threads wait for one another for good. One thread takes longer and cannot do that.
    for (bool alone : {false, true}) {
        if (code != kStuck)
            break;
        OfflineLauncher launcher(config, false, QString());
        launcher.setOfflineMode(true);
        const QString names = list(version);
        launcher.setPreparing(names.isEmpty() ? QStringLiteral("none") : names, alone);
        QEventLoop loop;
        bool failed = false;
        QObject::connect(&launcher, &OfflineLauncher::error, &loop, [&](const QString& why) {
            QTextStream(stderr) << why << Qt::endl;
            failed = true;
        });
        QObject::connect(&launcher, &OfflineLauncher::processFinished, &loop, &QEventLoop::quit);
        QTimer patience;
        patience.setSingleShot(true);
        QObject::connect(&patience, &QTimer::timeout, &loop, [&]() { launcher.endProcess(); });
        patience.start(kLongest);
        if (!launcher.launch() || failed)
            return 1;
        QFile pid(pidPath(version));
        if (pid.open(QIODevice::WriteOnly))
            pid.write(QByteArray::number(launcher.pid()));
        pid.close();
        loop.exec();
        pid.remove();
        code = launcher.exitCode();
    }
    // Also when Java itself said no (1 to 5, see ClassCache): the first start then makes the cache as before, and nobody tries this again and
    // again. When it was only stopped, by a shutdown or a full disk, the next look at it tries once more.
    QSaveFile file(store(version.id + QStringLiteral(".txt")));
    if (code >= 0 && code <= kStuck && file.open(QIODevice::WriteOnly) && file.write(stamp(version)) > 0)
        file.commit();
    QTextStream(stdout) << version.id << (code == 0 ? " prepared" : " not prepared, code " + QString::number(code)) << Qt::endl;
    own.unlock();
    if (code == 0 && !version.classic())
        ClassArchive::makeLater(version);
    return code == 0 ? 0 : 1;
}

void Preparation::await(const GameVersions::Version& version, const std::function<void()>& waits) {
    QElapsedTimer waited;
    bool told = false;
    for (waited.start(); waited.elapsed() < kPatience;) {
        QLockFile lock(lockPath(version));
        lock.setStaleLockTime(0);
        if (!QFileInfo::exists(lockPath(version)) || lock.tryLock(0))
            return;
        if (!told && waits)
            waits();
        told = true;
        hurry(version);
        QEventLoop loop;
        QTimer::singleShot(100, &loop, &QEventLoop::quit);
        loop.exec();
    }
}
