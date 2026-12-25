//
// Starting every version but 1.8.9: current Lunar files as they are, with our mod in the
// game's own mods folder, where Lunar's Fabric loader picks it up.
//

#include "offlinelauncher.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QSaveFile>
#include <QUuid>

#include <functional>

#include "classarchive.h"
#include "buildconfig.h"
#include "core/look/scenes.h"
#include "core/mods/modtexts.h"
#include "core/mods/gamemods.h"
#include "core/packs/packselection.h"
#include "core/shaders/shaderfiles.h"
#include "core/versions/gameversions.h"
#include "core/versions/versionfiles.h"
#include "util/fs.h"
#include "util/javahost.h"
#include "util/linuxdesktop.h"
#include "util/systemmemory.h"

#ifdef Q_OS_WIN
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#else
#include <unistd.h>
#endif

namespace {
QByteArray sha1(const QString& path) {
    QFile file(path);
    QCryptographicHash hash(QCryptographicHash::Sha1);
    return file.open(QIODevice::ReadOnly) && hash.addData(&file) ? hash.result() : QByteArray();
}

// Our files in the mods folder. Mods the player added stay; an older ATW or Fabric API goes.
bool placeMods(const GameVersions::Version& version, const QString& folder, QString* error) {
    const QString source = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("versions/mods"));
    if (!QDir().mkpath(folder)) {
        *error = QStringLiteral("Extract ATW into a writable folder. Cannot create: ") + folder;
        return false;
    }
    const QStringList present = QDir(folder).entryList({QStringLiteral("ATW-*.jar"), QStringLiteral("fabric-api-*.jar")}, QDir::Files);
    for (const QString& name : present)
        if (!version.mods.contains(name))
            QFile::remove(FS::combinePaths(folder, name));
    for (const QString& name : version.mods) {
        const QString from = FS::combinePaths(source, name), to = FS::combinePaths(folder, name);
        if (QFileInfo(to).size() == QFileInfo(from).size() && sha1(to) == sha1(from))
            continue;
        QFile::remove(to);
        if (!QFile::copy(from, to)) {
            *error = QStringLiteral("Couldn't put the ATW mods into ") + QDir::toNativeSeparators(folder);
            return false;
        }
    }
    return true;
}

// A new version starts with the frame limit and window mode of the launcher's settings.
void firstOptions(const QString& gameDir, int maxFps) {
    const QString path = FS::combinePaths(gameDir, QStringLiteral("options.txt"));
    if (QFileInfo::exists(path))
        return;
    QSaveFile file(path);
    if (!file.open(QIODevice::WriteOnly))
        return;
    file.write("maxFps:" + QByteArray::number(qBound(10, maxFps, 260)) + "\nenableVsync:false\nonboardAccessibility:false\n");
    file.commit();
}

// Lunar's settings are shared by all versions, but its HUD caching breaks on some and hides the hotbar.
// It is turned off for those and given back to Lunar for the next other one. A choice of the player's own stays.
void setHudCaching(bool works) {
    const QString settings = FS::combinePaths(GameVersions::lunarDirectory(), QStringLiteral("settings/game"));
    const QString markPath = FS::combinePaths(settings, QStringLiteral("atw-hud-caching"));
    const QString key = QStringLiteral("hudCaching");
    auto edit = [&](const QString& profile, const std::function<void(QJsonObject&)>& change) {
        QFile file(FS::combinePaths(settings, profile, QStringLiteral("performance.json")));
        QJsonObject values;
        if (file.open(QIODevice::ReadOnly))
            values = QJsonDocument::fromJson(file.readAll()).object();
        file.close();
        const QJsonObject before = values;
        change(values);
        QSaveFile out(file.fileName());
        if (values != before && QDir().mkpath(QFileInfo(file).path()) && out.open(QIODevice::WriteOnly)) {
            out.write(QJsonDocument(values).toJson(QJsonDocument::Compact));
            out.commit();
        }
    };
    QFile mark(markPath);
    QStringList ours;
    if (mark.open(QIODevice::ReadOnly))
        ours = QString::fromUtf8(mark.readAll()).split(QLatin1Char('\n'), Qt::SkipEmptyParts);
    mark.close();
    if (works) {
        for (const QString& profile : ours)
            if (QFileInfo::exists(FS::combinePaths(settings, profile)))
                edit(profile, [&](QJsonObject& values) { values.remove(key); });
        QFile::remove(markPath);
        return;
    }
    // The first start has no profiles yet; Lunar makes "Default" and keeps what is there.
    QStringList profiles{QStringLiteral("Default")};
    for (const QFileInfo& entry : QDir(settings).entryInfoList(QDir::Dirs | QDir::NoDotAndDotDot))
        if (QFileInfo::exists(entry.filePath() + QStringLiteral("/performance.json")) && !profiles.contains(entry.fileName()))
            profiles << entry.fileName();
    for (const QString& profile : profiles)
        edit(profile, [&](QJsonObject& values) {
            if (values.contains(key))
                return;
            values[key] = false;
            if (!ours.contains(profile))
                ours << profile;
        });
    if (mark.open(QIODevice::WriteOnly | QIODevice::Truncate))
        mark.write(ours.join(QLatin1Char('\n')).toUtf8());
}

// Lunar counts installations. This number belongs to the package folder and says nothing about the PC.
QString installationId() {
    QFile file(FS::combinePaths(GameVersions::lunarDirectory(), QStringLiteral("atw-installation")));
    if (file.open(QIODevice::ReadOnly)) {
        const QString known = QString::fromLatin1(file.readAll()).trimmed();
        if (!QUuid(known).isNull())
            return known;
        file.close();
    }
    const QString fresh = QUuid::createUuid().toString(QUuid::WithoutBraces);
    if (file.open(QIODevice::WriteOnly | QIODevice::Truncate))
        file.write(fresh.toLatin1());
    return fresh;
}

// Flags that name a collector or its sizes were chosen for 1.8.9's Java and stop newer ones from starting,
// and a log path copied with the settings would write into another package.
QStringList portableArgs(const QStringList& args) {
    QStringList kept;
    for (const QString& arg : args)
        if (arg.startsWith(QStringLiteral("-D")))
            kept << arg;
    return kept;
}

// Java reads long command lines from a file. The account is not in it.
QString quoted(QString arg) {
    return QLatin1Char('"') + arg.replace(QLatin1Char('\\'), QLatin1String("\\\\")).replace(QLatin1Char('"'), QLatin1String("\\\"")) + QLatin1Char('"');
}
}

bool OfflineLauncher::launchModern(const Account& account) {
    const GameVersions::Version& version = GameVersions::find(config.gameVersion);
    const QString root = FS::getPackageRoot(), lunar = GameVersions::lunarDirectory(), files = FS::combinePaths(lunar, QStringLiteral("offline/multiver"));
    const QString gameDir = GameVersions::gameDirectory(config, version), home = FS::combinePaths(root, QStringLiteral("data/home"));
    const QString temp = FS::combinePaths(root, QStringLiteral("data/tmp")), logs = FS::getLunarLogsPath();
    QString problem = GameVersions::problem(version);
    for (const QString& folder : {gameDir, home, temp, logs, home + QStringLiteral("/AppData/Roaming"), home + QStringLiteral("/AppData/Local")})
        if (problem.isEmpty() && !QDir().mkpath(folder))
            problem = QStringLiteral("Extract ATW into a writable folder. Cannot create: ") + folder;
    // With ATW's mods only the game looks into a folder of its own, so the player's stays as it is.
    const QString mods = onlyOurs ? FS::combinePaths(temp, QStringLiteral("atw-mods-only")) : FS::combinePaths(gameDir, QStringLiteral("mods"));
    if (onlyOurs)
        for (const QFileInfo& other : QDir(mods).entryInfoList({QStringLiteral("*.jar")}, QDir::Files))
            if (!version.mods.contains(other.fileName()))
                QFile::remove(other.filePath());
    if (problem.isEmpty())
        placeMods(version, mods, &problem);
    const QString java = JavaHost::program(FS::combinePaths(root, version.java, QStringLiteral("bin")));
    if (problem.isEmpty() && !QFileInfo::exists(java))
        problem = QStringLiteral("Java for Minecraft %1 is missing from this package.").arg(version.id);
    if (!problem.isEmpty()) {
        emit error(problem);
        return false;
    }
    FS::linkMinecraftFolder();
    if (preparing.isEmpty()) {      // otherwise the player's options may still be on their way
        firstOptions(gameDir, config.maxFps);
        setHudCaching(version.hudCaching);
        PackSelection::applyDefault(gameDir);
        // The game died with a shader pack last time: this start goes without one.
        const QString shaders = ShaderFiles(version.id, gameDir).beforeStart();
        if (!shaders.isEmpty())
            notes << shaders;
    }

    const QString natives = FS::combinePaths(files, QStringLiteral("natives"), version.natives);
    QStringList classPath;
    for (const QString& name : version.classPath)
        classPath << QDir::toNativeSeparators(FS::combinePaths(files, name));
    QStringList args = version.jvm;
    // Java's own choice is G1 with pauses of up to 200 ms in mind. Minecraft's launcher asks for 50, and on the laptop that was a tenth more frames too.
    if (args.filter(QRegularExpression(QStringLiteral("^-XX:\\+Use\\w+GC$"))).isEmpty())
        args << QStringLiteral("-XX:+UnlockExperimentalVMOptions") << QStringLiteral("-XX:+UseG1GC") << QStringLiteral("-XX:G1NewSizePercent=20")
             << QStringLiteral("-XX:G1ReservePercent=20") << QStringLiteral("-XX:MaxGCPauseMillis=50") << QStringLiteral("-XX:G1HeapRegionSize=32M");
    args << portableArgs(sanitizeJvmArgs(QProcess::splitCommand(config.jvmArgs)))
         << QStringLiteral("-Xmx%1m").arg(Atw::heapMb(config.maximumMemory, Atw::systemMemoryBytes(), version.jvm.contains(QStringLiteral("-XX:+UseZGC"))))
         << "-Dlunar.dataDir=" + lunar << "-Djava.library.path=" + natives
         << "-Duser.home=" + home << "-Djava.io.tmpdir=" + temp
         << QStringLiteral("-Dichor.usingIsolatedProfiles=true") << QStringLiteral("-Dichor.fabric.versionedModDirs=false")
         << "-Dichor.fabric.localModPath=" + mods
         << "-Datw.theme.file=" + FS::combinePaths(root, QStringLiteral("config/theme.json"))
         << "-Datw.launcher=" + QCoreApplication::applicationFilePath();
    // The kept classes belong to the usual mods and would have to be made again after this one start.
    if (onlyOurs)
        args << QStringLiteral("-Datw.classCache=false");
    else
        args << ClassArchive::arguments(version);
    const QString menu = GameVersions::menuDirectory(version);
    // Lunar frees Minecraft's vertex buffers itself; ModernFix's repair for leaked ones would free them again and crash.
    args << "-Datw.ui=" + menu << "-Datw.lunar.registry=" + version.registry
         << QStringLiteral("-Dmodernfix.config.mixin.bugfix.buffer_builder_leak=false");
    // The picture behind the loading screen and the main menu; without it the game uses the one it carries.
    const QString scene = Scenes::base(version.id);
    if (!scene.isEmpty())
        args << "-Datw.scene=" + scene;
    if (!Scenes::shaders().isEmpty())
        args << "-Datw.shaders=" + Scenes::shaders();
    args << "-Datw.version=" + BuildConfig::shown() << "-Datw.minecraft=" + version.id;
    if (!ModTexts::pictures().isEmpty())
        args << "-Datw.mods=" + ModTexts::pictures();
    if (const QString marks = VersionFiles::marks(root); !marks.isEmpty())
        args << "-Datw.marks=" + marks;
    if (!showFolder.isEmpty())
        args << "-Datw.show=" + showFolder;
    if (preparing.isEmpty())
        args << manners(showFolder);
    if (reducedMotion)
        args << QStringLiteral("-Datw.calm=true");
    args << QStringLiteral("-cp") << classPath.join(QDir::listSeparator()) << version.mainClass
         << "--version" << version.id << "--launcherVersion" << "3.8.10" << "--launcherFeatureFlags" << "{}"
         << "--installationId" << installationId() << "--launchId" << QUuid::createUuid().toString(QUuid::WithoutBraces)
         << "--assetIndex" << version.assetIndex << "--gameDir" << gameDir
         << "--assetsDir" << FS::combinePaths(lunar, QStringLiteral("shared/assets")) << "--texturesDir" << FS::combinePaths(lunar, QStringLiteral("textures"))
         << "--uiDir" << menu << "--webosrDir" << natives
         << "--workingDirectory" << "." << "--classpathDir" << files
         << "--ichorClassPath" << version.classPath.join(QLatin1Char(',')) << "--ichorExternalFiles" << version.externalFiles.join(QLatin1Char(','));
    const QString argsPath = FS::combinePaths(temp, QStringLiteral("java-args-%1.txt").arg(version.id));
    QSaveFile argsFile(argsPath);
    QStringList lines;
    for (const QString& arg : args)
        lines << quoted(arg);
    // Every Java reads this file in the system's code page, also those whose own files are UTF-8.
    if (!argsFile.open(QIODevice::WriteOnly) || argsFile.write(lines.join(QLatin1Char('\n')).toLocal8Bit()) < 0 || !argsFile.commit()) {
        emit error(QStringLiteral("Extract ATW into a writable folder. Cannot write: ") + argsPath);
        return false;
    }

    const QSize window = preparing.isEmpty() ? gameWindowSize(config) : QSize(854, 480);
    QStringList command{QLatin1Char('@') + argsPath, "--width", QString::number(window.width()), "--height", QString::number(window.height()),
                        "--accessToken", account.accessToken.isEmpty() ? QStringLiteral("0") : account.accessToken,
                        "--userProperties", account.userProperties.isEmpty() ? QStringLiteral("{}") : account.userProperties};
    if (!account.username.isEmpty())
        command << "--username" << account.username;
    if (!account.uuid.isEmpty())
        command << "--uuid" << account.uuid;
    if (!preparing.isEmpty())
        command = QStringList{"-Datw.prepare=" + preparing} + (preparesAlone ? QStringList{"-Datw.prepare.threads=1"} : QStringList()) + command;
#ifdef Q_OS_MACOS
    // Without the mod for Metal the game would take its own Vulkan. This counts for one start and leaves the player's setting alone.
    if (version.vulkan && ShaderFiles(version.id, gameDir).chosenRenderer().isEmpty() && !Atw::Core::GameMods::rendererOf(version, mods, true))
        command << "--graphicsBackend" << "opengl";
#endif
    if (config.joinServerOnLaunch)
        command << "--server" << config.serverIp;

    QProcessEnvironment env = QProcessEnvironment::systemEnvironment();
    for (const char* name : {"JAVA_OPTS", "_JAVA_OPTS", "JAVA_OPTIONS", "_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS", "_JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JDK_JAVA_OPTIONS"})
        env.remove(QString::fromLatin1(name));
#ifdef Q_OS_WIN
    env.insert("USERPROFILE", QDir::toNativeSeparators(home));
    env.insert("HOME", QDir::toNativeSeparators(home));
    env.insert("APPDATA", QDir::toNativeSeparators(home + "/AppData/Roaming"));
    env.insert("LOCALAPPDATA", QDir::toNativeSeparators(home + "/AppData/Local"));
    env.insert("TEMP", QDir::toNativeSeparators(temp));
    env.insert("TMP", QDir::toNativeSeparators(temp));
#endif
#ifdef Q_OS_LINUX
    // Shader packs such as BSL name extensions in the middle of a shader, which Mesa refuses otherwise. Other drivers do not read this.
    env.insert("allow_glsl_extension_directive_midshader", "true");
    LinuxDesktop::useUtf8(env);
#endif
#ifdef Q_OS_MACOS
    // While the loading picture lies over a full-screen game, SDL takes the game for left behind and puts it into the Dock.
    if (!env.contains("SDL_VIDEO_MINIMIZE_ON_FOCUS_LOSS"))
        env.insert("SDL_VIDEO_MINIMIZE_ON_FOCUS_LOSS", "0");
#endif
    // On Linux and the Mac the game's own files go by Java's user.home above. HOME stays the player's, or a link opened from the game would start
    // a browser without their bookmarks and sign-ins.
    // OBS and Overwolf leave capture layers that Windows loads into every Vulkan game, even with
    // both closed. OBS's hook from 2024 crashed 26.4.1 (graphics-hook64.dll), and Overwolf's layer
    // brings the same file back in. These are their own switches. Recording these versions needs
    // a window or screen capture; ATW_KEEP_CAPTURE_LAYERS in the environment leaves them on.
    if (version.vulkan && !env.contains("ATW_KEEP_CAPTURE_LAYERS")) {
        env.insert("DISABLE_VULKAN_OBS_CAPTURE", "1");
        env.insert("DISABLE_VULKAN_OW_OBS_CAPTURE", "1");
    }

    process = new QProcess(qApp);
    connect(process, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), this, &OfflineLauncher::onProcessFinished);
    process->setProgram(java);
    process->setArguments(command);
    process->setProcessEnvironment(env);
    process->setWorkingDirectory(files);
    if (!preparing.isEmpty()) {
        behind(logs);
        process->start();
        if (!process->waitForStarted(5000)) {
            emit error("Failed to start process: " + process->errorString());
            return false;
        }
        launchedPid = process->processId();
        emit processStarted();
        return true;
    }
    process->setStandardInputFile(QProcess::nullDevice());
    process->setStandardOutputFile(FS::combinePaths(logs, QStringLiteral("renderer.log")), QIODevice::Truncate);
    // The launcher's own lines come first. Java goes on where they end, and would write over later ones.
    const QString mainLog = FS::combinePaths(logs, QStringLiteral("main.log"));
    QFile log(mainLog);
    if (log.open(QIODevice::WriteOnly | QIODevice::Truncate))
        for (const QString& note : notes)
            log.write((note + QLatin1Char('\n')).toUtf8());
    log.close();
    process->setStandardErrorFile(mainLog, QIODevice::Append);
    // The game stays when the launcher closes, or the terminal it came from.
#ifdef Q_OS_WIN
    process->setCreateProcessArgumentsModifier([](QProcess::CreateProcessArguments* arguments) { arguments->flags |= DETACHED_PROCESS; });
#else
    process->setChildProcessModifier([]() { setsid(); });
#endif
    process->start();
    if (!process->waitForStarted(5000)) {
        emit error("Failed to start process: " + process->errorString());
        process->deleteLater();
        process = nullptr;
        return false;
    }
    launchedPid = process->processId();
    scheduleMinecraftWindowIcon(launchedPid);
    emit processStarted();
    return true;
}
