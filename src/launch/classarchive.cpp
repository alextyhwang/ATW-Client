#include "classarchive.h"

#include <QCoreApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QFileInfo>
#include <QLockFile>
#include <QProcess>
#include <QSaveFile>
#include <QStorageInfo>

#include "util/fs.h"

#ifdef Q_OS_WIN
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#endif

namespace {
constexpr qint64 kRoom = qint64(3) << 30;   // an archive takes about 200 MB
constexpr int kLongest = 5 * 60 * 1000;

QString in(const QString& folder, const char* name) { return folder + QLatin1Char('/') + QLatin1String(name); }

// The game writes UTF-8. Java's argument files are in the system's code page, see launchModern().
QStringList lines(const QString& path, bool arguments = false) {
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly))
        return {};
    const QByteArray text = file.readAll();
    return (arguments ? QString::fromLocal8Bit(text) : QString::fromUtf8(text)).split(QLatin1Char('\n'), Qt::SkipEmptyParts);
}

// Java makes the file read-only, and Windows does not remove such a file.
bool removeArchive(const QString& path) {
    QFile::setPermissions(path, QFile::permissions(path) | QFile::WriteOwner | QFile::WriteUser);
    return !QFile::exists(path) || QFile::remove(path);
}

void takeNew(const QString& folder) {
    if (!QFile::exists(in(folder, "new.txt")) || !removeArchive(in(folder, "classes.jsa")))
        return;
    QFile::remove(in(folder, "key.txt"));
    if (QFile::rename(in(folder, "new.jsa"), in(folder, "classes.jsa")))
        QFile::rename(in(folder, "new.txt"), in(folder, "key.txt"));
}

QString quoted(QString arg) {
    return QLatin1Char('"') + arg.replace(QLatin1Char('\\'), QLatin1String("\\\\")).replace(QLatin1Char('"'), QLatin1String("\\\"")) + QLatin1Char('"');
}
}

QString ClassArchive::folder(const GameVersions::Version& version) {
    return FS::combinePaths(GameVersions::lunarDirectory(), QStringLiteral("offline/multiver/cache/atw-jvm"), version.id);
}

QStringList ClassArchive::arguments(const GameVersions::Version& version) {
    const QString files = folder(version);
    // Without our mod nobody tells how the start went, so there is no class cache of ours either.
    if (!version.hasMods() || !QDir().mkpath(files))
        return {};
    takeNew(files);
    QStringList args{"-Datw.archive=" + files};
    // Java compares it with the jars and starts without it if they do not match.
    if (QFile::exists(in(files, "classes.jsa")) && QFile::exists(in(files, "key.txt")))
        args << "-XX:SharedArchiveFile=" + in(files, "classes.jsa");
    else
        args << "-XX:DumpLoadedClassList=" + in(files, "list.txt");
    return args;
}

void ClassArchive::makeLater(const GameVersions::Version& version) {
    if (QFile::exists(in(folder(version), "want.txt")))
        QProcess::startDetached(QCoreApplication::applicationFilePath(), {QStringLiteral("--archive"), version.id}, FS::getPackageRoot());
}

int ClassArchive::run(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
    const GameVersions::Version& version = GameVersions::find(app.arguments().value(2));
    const QString files = folder(version);
    const QStringList want = lines(in(files, "want.txt"));
    // The game's own command line up to the class path: Java takes an archive only with the same one.
    const QStringList game = lines(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp/java-args-%1.txt").arg(version.id)), true);
    const int classPath = int(game.indexOf(QStringLiteral("\"-cp\"")));
    QLockFile lock(in(files, "making.lock"));
    lock.setStaleLockTime(0);
    if (version.classic() || want.size() < 2 || classPath < 0 || classPath + 1 >= game.size() || !lock.tryLock(0) || QStorageInfo(files).bytesAvailable() < kRoom)
        return 0;
    // Asked for once. If it fails, the next start asks again.
    QFile::remove(in(files, "want.txt"));
    QFile::remove(in(files, "new.txt"));
    if (!removeArchive(in(files, "new.jsa")))
        return 1;

    QStringList args{quoted("-XX:ArchiveClassesAtExit=" + in(files, "new.jsa"))};
    for (int i = 0; i <= classPath + 1; ++i)
        if (!game[i].startsWith(QLatin1String("\"-Datw.")) && !game[i].startsWith(QLatin1String("\"-XX:SharedArchiveFile=")) && !game[i].startsWith(QLatin1String("\"-XX:DumpLoadedClassList=")))
            args << game[i];
    args << quoted(QStringLiteral("net.fabricmc.loader.atw.Archive")) << quoted(want[1]) << quoted(in(files, "list.txt")) << quoted(in(files, "jars.txt"));
    QSaveFile argsFile(in(files, "args.txt"));
    if (!argsFile.open(QIODevice::WriteOnly) || argsFile.write(args.join(QLatin1Char('\n')).toLocal8Bit()) < 0 || !argsFile.commit())
        return 1;

    QProcess java;
    java.setProgram(FS::combinePaths(FS::getPackageRoot(), version.java, QStringLiteral("bin/java")));
    java.setArguments({QLatin1Char('@') + argsFile.fileName()});
    java.setWorkingDirectory(FS::combinePaths(GameVersions::lunarDirectory(), QStringLiteral("offline/multiver")));
    java.setStandardInputFile(QProcess::nullDevice());
    java.setProcessChannelMode(QProcess::MergedChannels);
    java.setStandardOutputFile(in(files, "making.log"));
#ifdef Q_OS_WIN
    java.setCreateProcessArgumentsModifier([](QProcess::CreateProcessArguments* arguments) {
        arguments->flags |= CREATE_NO_WINDOW | IDLE_PRIORITY_CLASS;     // whatever the player does now comes first
    });
#endif
    java.start();
    if (!java.waitForFinished(kLongest)) {
        java.kill();
        java.waitForFinished(5000);
    }
    if (java.exitStatus() != QProcess::NormalExit || java.exitCode() != 0 || !QFile::exists(in(files, "new.jsa"))) {
        removeArchive(in(files, "new.jsa"));
        return 1;
    }
    QSaveFile key(in(files, "new.txt"));
    if (!key.open(QIODevice::WriteOnly) || key.write(want[0].toUtf8()) < 0 || !key.commit())
        return 1;
    takeNew(files);     // unless the game is open again
    return 0;
}
