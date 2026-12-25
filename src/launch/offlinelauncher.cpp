//
// Created by nils on 11/4/21.
//

#include "offlinelauncher.h"

#ifndef Q_OS_WIN
#include <sys/resource.h>
#endif

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QProcess>
#include <QDir>
#include <QDirIterator>
#include <QStandardPaths>
#include <QTemporaryFile>
#include <QElapsedTimer>
#include <QIODevice>
#include <QFile>
#include <QJsonDocument>
#include <QJsonObject>
#include <QJsonArray>
#include <QTimer>
#include <QRegularExpression>
#include <QHostInfo>
#include <QGuiApplication>
#include <QScreen>

#include <algorithm>
#include <memory>
#include <vector>

#include "config/accentsetting.h"
#include "buildconfig.h"
#include "core/mods/weavemods.h"
#include "core/look/scenes.h"
#include "core/mods/modtexts.h"
#include "core/onboard/sharedprofiles.h"
#include "core/packs/packselection.h"
#include "core/shaders/shaderfiles.h"
#include "core/versions/gameversions.h"
#include "core/versions/versionfiles.h"
#include "util/fs.h"
#include "util/gamewindow.h"
#include "util/javahost.h"
#include "util/linuxdesktop.h"
#include "util/utils.h"
#include "util/nativeinspection.h"

#ifdef Q_OS_WIN
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include "rendercore_win.h"
#else
#include <unistd.h>
#endif

// The app icon in the chosen accent, or the default when the package lacks it.
static QString gameIconPath(const QString& extension, const QString& fallback) {
    const QString path = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/accents"),
                                          AccentSetting::current() + QLatin1Char('.') + extension);
    return QFileInfo::exists(path) ? path : FS::combinePaths(FS::getPackageRoot(), fallback);
}

#ifdef Q_OS_WIN
namespace {
struct MinecraftWindowBrandingContext {
    DWORD pid = 0;
    std::wstring title;
    HICON largeIcon = nullptr;
    HICON smallIcon = nullptr;

    QString accent;

    void loadIcons(const QString& name) {
        if (name == accent)
            return;
        accent = name;
        const std::wstring path = QDir::toNativeSeparators(
            gameIconPath(QStringLiteral("ico"), QStringLiteral("minecraft.ico"))).toStdWString();
        HICON large = static_cast<HICON>(LoadImageW(nullptr, path.c_str(), IMAGE_ICON, 32, 32, LR_LOADFROMFILE));
        HICON small_ = static_cast<HICON>(LoadImageW(nullptr, path.c_str(), IMAGE_ICON, 16, 16, LR_LOADFROMFILE));
        // The window keeps using the old handles until the new ones are applied,
        // so they are kept until this context is destroyed.
        for (HICON icon : {large, small_})
            if (icon)
                loaded.push_back(icon);
        if (large && small_) {
            largeIcon = large;
            smallIcon = small_;
        }
    }

    ~MinecraftWindowBrandingContext() {
        for (HICON icon : loaded)
            DestroyIcon(icon);
    }

private:
    std::vector<HICON> loaded;

public:
};

bool isWindowsProcessRunning(DWORD pid) {
    HANDLE process = OpenProcess(SYNCHRONIZE, FALSE, pid);
    if (!process)
        return false;

    const DWORD waitResult = WaitForSingleObject(process, 0);
    CloseHandle(process);
    return waitResult == WAIT_TIMEOUT;
}

bool applyMinecraftWindowBranding(const std::shared_ptr<MinecraftWindowBrandingContext>& context) {
    struct EnumContext {
        MinecraftWindowBrandingContext* branding;
        bool foundWindow;
    };

    EnumContext enumContext{context.get(), false};
    EnumWindows([](HWND hwnd, LPARAM lParam) -> BOOL {
        EnumContext* enumContext = reinterpret_cast<EnumContext*>(lParam);
        DWORD windowPid = 0;
        GetWindowThreadProcessId(hwnd, &windowPid);
        if (windowPid != enumContext->branding->pid || !IsWindowVisible(hwnd))
            return TRUE;

        enumContext->foundWindow = true;
        SetWindowTextW(hwnd, enumContext->branding->title.c_str());
        if (enumContext->branding->largeIcon && enumContext->branding->smallIcon) {
            SendMessageW(hwnd, WM_SETICON, ICON_BIG, reinterpret_cast<LPARAM>(enumContext->branding->largeIcon));
            SendMessageW(hwnd, WM_SETICON, ICON_SMALL, reinterpret_cast<LPARAM>(enumContext->branding->smallIcon));
            SetClassLongPtrW(hwnd, GCLP_HICON, reinterpret_cast<LONG_PTR>(enumContext->branding->largeIcon));
            SetClassLongPtrW(hwnd, GCLP_HICONSM, reinterpret_cast<LONG_PTR>(enumContext->branding->smallIcon));
        }
        return TRUE;
    }, reinterpret_cast<LPARAM>(&enumContext));

    return enumContext.foundWindow;
}
}
#endif

OfflineLauncher::OfflineLauncher(const Config& config, const bool useCustomAssetIndex, const QString& customAssetIndex, QObject *parent) : Launcher(config, useCustomAssetIndex, customAssetIndex, parent) {
}

struct JavaProbeResult {
    int majorVersion = 0;
    bool isGraalVm = false;
    bool ok = false;
    QString output;
};

static QProcessEnvironment cleanJavaEnvironment() {
    QProcessEnvironment env = QProcessEnvironment::systemEnvironment();
    for (const char* name : {"JAVA_OPTS", "_JAVA_OPTS", "JAVA_OPTIONS", "_JAVA_OPTIONS",
                            "JAVA_TOOL_OPTIONS", "_JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JDK_JAVA_OPTIONS"})
        env.remove(QString::fromLatin1(name));
#ifdef Q_OS_MACOS
    // Inspected Java/native slices must not be replaced by loader injection
    // inherited from the host shell or another application.
    const QStringList names = env.keys();
    for (const QString& name : names) {
        if (name.startsWith(QStringLiteral("DYLD_"))) env.remove(name);
    }
#endif
    return env;
}

static QStringList stableG1ProfileArgs() {
    return {
        QStringLiteral("-XX:+UnlockExperimentalVMOptions"),
        QStringLiteral("-XX:+UseG1GC"),
        QStringLiteral("-XX:MaxGCPauseMillis=40"),
        QStringLiteral("-XX:+AlwaysActAsServerClassMachine"),
        QStringLiteral("-XX:MaxTenuringThreshold=1"),
        QStringLiteral("-XX:SurvivorRatio=32"),
        QStringLiteral("-XX:G1HeapRegionSize=8M"),
        QStringLiteral("-XX:G1MixedGCCountTarget=4"),
        QStringLiteral("-XX:G1MixedGCLiveThresholdPercent=90"),
        QStringLiteral("-XX:-UsePerfData"),
        QStringLiteral("-XX:+PerfDisableSharedMem")
    };
}

static QStringList graalExperimentalArgs() {
    return {
        QStringLiteral("-XX:+EnableJVMCIProduct"),
        QStringLiteral("-XX:+EnableJVMCI"),
        QStringLiteral("-XX:+UseJVMCICompiler"),
        QStringLiteral("-XX:+EagerJVMCI"),
        QStringLiteral("-Dgraal.TuneInlinerExploration=1")
    };
}

static QStringList lowPauseProfileArgs() {
    return {
        QStringLiteral("-XX:+UseZGC"),
        QStringLiteral("-XX:+ZGenerational")
    };
}

static void appendLauncherLog(const QString& line) {
    QString logsDir = FS::getLunarLogsPath();
    QDir().mkpath(logsDir);
    QFile logFile(FS::combinePaths(logsDir, QStringLiteral("main.log")));
    if (logFile.open(QIODevice::Append | QIODevice::Text)) {
        logFile.write((line + QStringLiteral("\n")).toUtf8());
    }
}

#ifdef Q_OS_WIN
void OfflineLauncher::scheduleRenderCore() {
    if (!process || process->state() != QProcess::Running || process->processId() != launchedPid)
        return;
    // Hold the original child object for both callbacks. A PID alone could
    // identify another application after the game exits.
    const auto pid = static_cast<DWORD>(launchedPid);
    const HANDLE child = OpenProcess(PROCESS_QUERY_INFORMATION | SYNCHRONIZE, FALSE, pid);
    if (!child)
        return;
    const std::shared_ptr<void> game(child, CloseHandle);
    if (GetProcessId(game.get()) != pid)
        return;
    const DWORD_PTR core = RenderCore::measuredCore();
    if (!core)
        return;

    // A cold Weave bootstrap can take longer than 35 seconds. Retry only
    // while the client thread is missing, then catch late game workers once.
    auto *timer = new QTimer(process);
    timer->setSingleShot(true);
    connect(timer, &QTimer::timeout, timer, [timer, game, core, retries = 20, applied = false]() mutable {
        const int count = RenderCore::apply(game.get(), core);
        if (count >= 0) {
            appendLauncherLog(QStringLiteral("[RenderCore] Client thread on CPU 6, core mask 0x%1, %2 workers moved.")
                                  .arg(qulonglong(core), 0, 16).arg(count));
            if (!applied) {
                applied = true;
                timer->start(19000);
                return;
            }
        } else if (count == RenderCore::clientPending && !applied && retries-- > 0) {
            timer->start(5000);
            return;
        } else {
            appendLauncherLog(QStringLiteral("[RenderCore] Skipped affinity pass."));
        }
        timer->deleteLater();
    });
    timer->start(16000);
}
#endif

// The game opens at the saved --width/--height. A size as large as the screen
// (for example 2560x1440 copied from the owner's monitor) opens maximized or
// with its edges off-screen on smaller displays, so it cannot be resized.
// Shrink it to fit inside the work area, keeping the aspect ratio.
// As skin/Version.java writes it.
static QString gameTitle(const QString& version) {
    return QStringLiteral("ATW Client %1 - Minecraft %2").arg(BuildConfig::shown(), version);
}

static QSize fitGameWindow(int width, int height) {
    width = qMax(width, 320);
    height = qMax(height, 240);
    QScreen* screen = QGuiApplication::primaryScreen();
    if (!screen)
        return {width, height};
    const QRect available = screen->availableGeometry();
#ifndef Q_OS_MACOS
    // Java runs DPI-aware on Windows, so the game sizes its window in pixels. X11 only knows pixels.
    const qreal scale = screen->devicePixelRatio();
#else
    // macOS sizes windows in points, like Qt.
    const qreal scale = 1.0;
#endif
    // Leave room for the title bar, borders and the taskbar or Dock.
    const int maxWidth = qMax(640, int((available.width() - 80) * scale));
    const int maxHeight = qMax(480, int((available.height() - 100) * scale));
    if (width <= maxWidth && height <= maxHeight)
        return {width, height};
    const qreal fit = qMin(qreal(maxWidth) / width, qreal(maxHeight) / height);
    return {qMax(640, int(width * fit)), qMax(480, int(height * fit))};
}

// Minecraft 1.8.9 prints the full session token at startup ("Session ID is token:...").
// Black it out of both game logs before launch, so Minecraft's own log archive of
// the previous session is clean, and again after the game exits.
static void redactSessionTokens(const Config& config) {
    static const QRegularExpression sessionLine(QStringLiteral("Session ID is token:[^)\\s]+"));
    const QStringList logs{
        FS::combinePaths(FS::getLunarLogsPath(), QStringLiteral("renderer.log")),
        FS::combinePaths(FS::getLunarDirectory(), QStringLiteral("offline/multiver/logs/latest.log")),
        // Other versions log here. Lunar of December 2026 leaves the token out; this is a precaution.
        FS::combinePaths(GameVersions::lunarDirectory(), QStringLiteral("offline/multiver/logs/latest.log")),
        FS::combinePaths(GameVersions::gameDirectory(config), QStringLiteral("logs/latest.log"))};
    for (const QString& path : logs) {
        QFile file(path);
        if (!file.open(QIODevice::ReadOnly))
            continue;
        QString text = QString::fromUtf8(file.readAll());
        file.close();
        if (!text.contains(sessionLine))
            continue;
        text.replace(sessionLine, QStringLiteral("Session ID is token:<removed by ATW>"));
        if (file.open(QIODevice::WriteOnly | QIODevice::Truncate))
            file.write(text.toUtf8());
    }
}

static QString weaveRuntimeDirectory() {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime/weave"));
}

static QString weaveRepositoryDirectory() {
    return FS::combinePaths(FS::getPackageRoot(),
                            QStringLiteral("data/home/.weave/.maven-repository"));
}

static bool verifyWeaveFile(const QString& path, const QByteArray& expectedHash, QString* errorMessage) {
    QFile file(path);
    QCryptographicHash hash(QCryptographicHash::Sha256);
    if (file.open(QIODevice::ReadOnly) && hash.addData(&file) && hash.result().toHex() == expectedHash)
        return true;
    if (errorMessage)
        *errorMessage = QStringLiteral("Missing or incorrect pinned Weave 1.4.1 dependency: ") + path;
    return false;
}

static bool ensureConfiguredWeaveRuntime(QString* errorMessage) {
    const QString runtime = weaveRuntimeDirectory();
    const QString repo = weaveRepositoryDirectory();
    const QString api = FS::combinePaths(repo,
        QStringLiteral("net/weavemc/api/api-v1_8/1.4.1/api-v1_8-1.4.1.jar"));
    if (!verifyWeaveFile(FS::combinePaths(runtime, QStringLiteral("Weave-Loader-Agent-1.4.1.jar")),
            QByteArrayLiteral("9fbcada12fc031426eb80613b02b9be31d83add6a116720b7e17e4439d28b4c8"), errorMessage)
            || !verifyWeaveFile(api,
                QByteArrayLiteral("a536d86e37d61a7ac730e598368cf1c128662c44fc5ae18936f1e529eacea8c9"), errorMessage)
            || !verifyWeaveFile(FS::combinePaths(runtime, QStringLiteral("vanilla-1.8.9.jar")),
                QByteArrayLiteral("14f0d96d1a56fb4f5c3b2233d00699525893fe5ce3dcf181e7de59120595d298"), errorMessage))
        return false;
    if (QDir().mkpath(FS::getWeaveModsDirectory()))
        return true;
    if (errorMessage)
        *errorMessage = QStringLiteral("Unable to create package Weave mods folder: ") + FS::getWeaveModsDirectory();
    return false;
}

static QString probeJavaExecutable(const QString& executable) {
#ifdef Q_OS_WIN
    QFileInfo info(executable);
    QString java = FS::combinePaths(info.absolutePath(), QStringLiteral("java.exe"));
    if (QFileInfo(java).isExecutable())
        return java;
#endif
    return executable;
}

static JavaProbeResult probeJava(const QString& executable) {
    JavaProbeResult result;
    QProcess probe;
    probe.setProgram(probeJavaExecutable(executable));
    probe.setArguments({QStringLiteral("-version")});
    probe.setProcessEnvironment(cleanJavaEnvironment());
#ifdef Q_OS_WIN
    probe.setCreateProcessArgumentsModifier([](QProcess::CreateProcessArguments* args) {
        args->flags |= CREATE_NO_WINDOW;
    });
#endif
    probe.start();
    if (!probe.waitForStarted(5000)) {
        result.output = QStringLiteral("Unable to start Java version probe (%1): %2")
            .arg(probe.program(), probe.errorString());
        return result;
    }
    if (!probe.waitForFinished(5000)) {
        probe.kill();
        probe.waitForFinished(1000);
        result.output = QStringLiteral("Java version probe timed out (%1).\n%2")
            .arg(probe.program(), QString::fromLocal8Bit(probe.readAllStandardError() + probe.readAllStandardOutput()));
        return result;
    }

    result.ok = probe.exitStatus() == QProcess::NormalExit && probe.exitCode() == 0;
    result.output = QString::fromLocal8Bit(probe.readAllStandardError() + probe.readAllStandardOutput());
    if (!result.ok) {
        result.output.prepend(QStringLiteral("Java version probe failed (%1), exit code %2, %3.\n")
            .arg(probe.program()).arg(probe.exitCode())
            .arg(probe.exitStatus() == QProcess::CrashExit ? QStringLiteral("crashed") : QStringLiteral("normal exit")));
        return result;
    }
    result.isGraalVm = result.output.contains(QStringLiteral("GraalVM"), Qt::CaseInsensitive);

    QRegularExpression versionRegex(QStringLiteral("version\\s+\"([0-9]+)(?:\\.([0-9]+))?"));
    QRegularExpressionMatch match = versionRegex.match(result.output);
    if (match.hasMatch()) {
        int first = match.captured(1).toInt();
        int second = match.captured(2).toInt();
        result.majorVersion = first == 1 ? second : first;
    } else {
        result.ok = false;
        result.output.prepend(QStringLiteral("Unable to parse Java version (%1).\n").arg(probe.program()));
    }

    return result;
}

static bool validateJavaFlags(const QString& executable, const QStringList& flags, QString* output) {
    QProcess validator;
    validator.setProgram(probeJavaExecutable(executable));
    validator.setArguments(flags + QStringList{QStringLiteral("-version")});
    validator.setProcessEnvironment(cleanJavaEnvironment());
#ifdef Q_OS_WIN
    validator.setCreateProcessArgumentsModifier([](QProcess::CreateProcessArguments* args) {
        args->flags |= CREATE_NO_WINDOW;
    });
#endif
    validator.start();
    if (!validator.waitForFinished(6000)) {
        validator.kill();
        validator.waitForFinished(1000);
        if (output)
            *output = QStringLiteral("Java flag validation timed out.");
        return false;
    }

    if (output)
        *output = QString::fromLocal8Bit(validator.readAllStandardError() + validator.readAllStandardOutput());

    return validator.exitCode() == 0;
}

static QStringList buildProfileArgs(const Config& config, const QString& executable, const JavaProbeResult& probe) {
    QString profile = config.javaOptimizationProfile.trimmed();
    if (profile.isEmpty())
        profile = QStringLiteral("stable-g1");

    QStringList profileArgs = stableG1ProfileArgs();
    if (profile == QStringLiteral("graal-experimental")) {
        QStringList candidate = profileArgs + graalExperimentalArgs();
        QString validationOutput;
        if (probe.isGraalVm && validateJavaFlags(executable, candidate, &validationOutput)) {
            appendLauncherLog(QStringLiteral("[Java Optimizer] Using GraalVM experimental profile."));
            profileArgs = candidate;
        } else {
            appendLauncherLog(QStringLiteral("[Java Optimizer] GraalVM experimental profile unavailable; falling back to Stable G1."));
            if (!validationOutput.trimmed().isEmpty())
                appendLauncherLog(QStringLiteral("[Java Optimizer] Validation output: ") + validationOutput.trimmed().replace('\n', ' '));
        }
    } else if (profile == QStringLiteral("low-pause")) {
        QStringList candidate = lowPauseProfileArgs();
        QString validationOutput;
        if (probe.majorVersion >= 21 && validateJavaFlags(executable, candidate, &validationOutput)) {
            appendLauncherLog(QStringLiteral("[Java Optimizer] Using low-pause experimental profile."));
            profileArgs = candidate;
        } else {
            appendLauncherLog(QStringLiteral("[Java Optimizer] Low-pause profile requires Java 21+ support; falling back to Stable G1."));
            if (!validationOutput.trimmed().isEmpty())
                appendLauncherLog(QStringLiteral("[Java Optimizer] Validation output: ") + validationOutput.trimmed().replace('\n', ' '));
        }
    } else {
        appendLauncherLog(QStringLiteral("[Java Optimizer] Using Stable G1 profile."));
    }

    if (config.useLargePages) {
        QStringList candidate = profileArgs + QStringList{QStringLiteral("-XX:+UseLargePages")};
        QString validationOutput;
        if (validateJavaFlags(executable, candidate, &validationOutput)) {
            profileArgs << QStringLiteral("-XX:+UseLargePages");
            appendLauncherLog(QStringLiteral("[Java Optimizer] Large Pages requested. Windows must grant Lock pages in memory or the JVM may warn/fall back."));
        } else {
            appendLauncherLog(QStringLiteral("[Java Optimizer] Large Pages rejected by Java validation; continuing without it."));
            if (!validationOutput.trimmed().isEmpty())
                appendLauncherLog(QStringLiteral("[Java Optimizer] Validation output: ") + validationOutput.trimmed().replace('\n', ' '));
        }
    }

    return profileArgs;
}

static void logLatencyDiagnostics(const Config& config, const JavaProbeResult& probe) {
    appendLauncherLog(QStringLiteral("[Latency] JVM flags can reduce stutter but do not directly lower server ping."));
    appendLauncherLog(QStringLiteral("[Java Optimizer] Java major=%1 GraalVM=%2").arg(probe.majorVersion).arg(probe.isGraalVm ? QStringLiteral("true") : QStringLiteral("false")));

    if (config.showGpuReminder)
        appendLauncherLog(QStringLiteral("[Performance] Verify Windows graphics settings use the discrete GPU for javaw.exe if FPS or frame pacing is poor."));

    if (!config.joinServerOnLaunch || config.serverIp.trimmed().isEmpty())
        return;

    QString host = config.serverIp.trimmed();
    int colonIndex = host.indexOf(':');
    if (colonIndex > 0)
        host = host.left(colonIndex);

    QElapsedTimer timer;
    timer.start();
    QHostInfo hostInfo = QHostInfo::fromName(host);
    if (hostInfo.error() == QHostInfo::NoError) {
        appendLauncherLog(QStringLiteral("[Latency] DNS lookup for %1 took %2 ms.").arg(host).arg(timer.elapsed()));
    } else {
        appendLauncherLog(QStringLiteral("[Latency] DNS lookup for %1 failed after %2 ms: %3").arg(host).arg(timer.elapsed()).arg(hostInfo.errorString()));
    }
}

// Load active account from Lunar Client's accounts.json. Returns empty strings if not found.
static void loadActiveAccount(QString& accessToken, QString& username, QString& uuid, QString& userProperties) {
    QFile accountsFile(FS::getLunarAccountsPath());
    if (!accountsFile.open(QIODevice::ReadOnly | QIODevice::Text))
        return;

    QJsonDocument doc = QJsonDocument::fromJson(accountsFile.readAll());
    accountsFile.close();

    QJsonObject root = doc.object();
    QString activeId = root["activeAccountLocalId"].toString();
    if (activeId.isEmpty())
        return;

    QJsonObject accounts = root["accounts"].toObject();
    QJsonObject account = accounts[activeId].toObject();
    if (account.isEmpty())
        return;

    accessToken = account["accessToken"].toString();
    if (accessToken.isEmpty())
        return;

    QJsonObject profile = account["minecraftProfile"].toObject();
    username = profile["name"].toString();
    QString rawUuid = profile["id"].toString();
    // Format UUID with hyphens: xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx
    if (rawUuid.length() == 32) {
        uuid = rawUuid.mid(0, 8) + "-" + rawUuid.mid(8, 4) + "-" + rawUuid.mid(12, 4) + "-" + rawUuid.mid(16, 4) + "-" + rawUuid.mid(20, 12);
    } else {
        uuid = rawUuid;
    }

    QJsonValue upVal = account["userProperties"];
    if (upVal.isArray())
        userProperties = QString::fromUtf8(QJsonDocument(upVal.toArray()).toJson(QJsonDocument::Compact));
    else if (upVal.isObject())
        userProperties = QString::fromUtf8(QJsonDocument(upVal.toObject()).toJson(QJsonDocument::Compact));
    else
        userProperties = "{}";
}

QSize OfflineLauncher::gameWindowSize(const Config& config) {
    return fitGameWindow(config.windowWidth, config.windowHeight);
}

QStringList OfflineLauncher::manners(const QString& showFolder) {
#ifdef Q_OS_MACOS
    // Java refuses to start with an agent it cannot use, and an older library is none.
    const QString path = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime/libatw-scroll.dylib"));
    QFile library(path);
    if (library.open(QIODevice::ReadOnly) && library.readAll().contains("Agent_OnLoad"))
        // Under the loading window Java's own window code shall not make a program with an icon of it, which macOS then puts in front.
        return QStringList{"-agentpath:" + path + '=' + showFolder} + (showFolder.isEmpty() ? QStringList() : QStringList{QStringLiteral("-Dapple.awt.UIElement=true")});
#else
    Q_UNUSED(showFolder);
#endif
    return {};
}

bool OfflineLauncher::isProcessRunning() const {
    if (process && process->state() != QProcess::NotRunning)
        return true;
    if (launchedPid != 0 && isPidRunning(launchedPid))
        return true;
    return false;
}

void OfflineLauncher::endProcess() {
    if (process && process->state() != QProcess::NotRunning) {
        process->terminate();
        process->waitForFinished(3000);
        if (process->state() != QProcess::NotRunning)
            process->kill();
        return;
    }
    if (launchedPid != 0) {
#ifdef Q_OS_WIN
        QProcess killProc;
        killProc.setProgram(QStringLiteral("taskkill"));
        killProc.setArguments({QStringLiteral("/PID"), QString::number(launchedPid), QStringLiteral("/F")});
        killProc.start();
        killProc.waitForFinished(3000);
#else
        QProcess killProc;
        killProc.setProgram(QStringLiteral("kill"));
        killProc.setArguments({QStringLiteral("-9"), QString::number(launchedPid)});
        killProc.start();
        killProc.waitForFinished(3000);
#endif
        launchedPid = 0;
    }
    emit processFinished();
}

void OfflineLauncher::behind(const QString& logs) {
    process->setProcessChannelMode(QProcess::MergedChannels);
    // The second attempt leaves what the first one wrote: it says where its threads stood.
    process->setStandardOutputFile(FS::combinePaths(logs, QStringLiteral("prepare.log")), preparesAlone ? QIODevice::Append : QIODevice::Truncate);
    process->setStandardInputFile(QProcess::nullDevice());
#ifdef Q_OS_WIN
    process->setCreateProcessArgumentsModifier([](QProcess::CreateProcessArguments* arguments) { arguments->flags |= CREATE_NO_WINDOW | BELOW_NORMAL_PRIORITY_CLASS; });
#else
    process->setChildProcessModifier([]() { setsid(); setpriority(PRIO_PROCESS, 0, 10); });
#endif
}

void OfflineLauncher::onProcessFinished(int exitCode, QProcess::ExitStatus status) {
    lastExitCode = status == QProcess::NormalExit ? exitCode : -1;
    lastCode = quint32(exitCode);
    if (!preparing.isEmpty()) {
        launchedPid = 0;
        process->deleteLater();
        process = nullptr;
        emit processFinished();
        return;
    }
    QString logsDir = FS::getLunarLogsPath();
    QDir().mkpath(logsDir);
    QFile logFile(FS::combinePaths(logsDir, QStringLiteral("main.log")));
    if (logFile.open(QIODevice::Append | QIODevice::Text)) {
        logFile.write(QStringLiteral("[Launcher] Java process exited with code %1\n").arg(process ? process->exitCode() : 0).toUtf8());
    }
    redactSessionTokens(config);

    launchedPid = 0;
    if (process) {
        process->deleteLater();
        process = nullptr;
    }
    emit processFinished();
}

bool OfflineLauncher::isPidRunning(qint64 pid) {
#ifdef Q_OS_WIN
    QProcess checkProc;
    checkProc.setProgram(QStringLiteral("cmd"));
    checkProc.setArguments({QStringLiteral("/c"), QStringLiteral("tasklist"), QStringLiteral("/FI"),
                           QStringLiteral("PID eq ") + QString::number(pid)});
    checkProc.start();
    checkProc.waitForFinished(2000);
    QString output = QString::fromLocal8Bit(checkProc.readAllStandardOutput());
    return !output.contains(QStringLiteral("INFO: No tasks"));
#else
    QProcess checkProc;
    checkProc.setProgram(QStringLiteral("kill"));
    checkProc.setArguments({QStringLiteral("-0"), QString::number(pid)});
    checkProc.start();
    checkProc.waitForFinished(1000);
    return checkProc.exitCode() == 0;
#endif
}

bool OfflineLauncher::launch() {
    if (config.gameVersion.isEmpty()) {
        emit error("No version selected!\nDo you have lunar installed?");
        return false;
    }
    if (isProcessRunning()) {
        emit error("Game is already running.");
        return false;
    }
    const bool classicGame = GameVersions::find(config.gameVersion).classic();
    SharedProfiles::offer(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/profiles")),
                          FS::combinePaths(classicGame ? FS::getLunarDirectory() : GameVersions::lunarDirectory(), QStringLiteral("settings/game")), classicGame);
    if (!classicGame) {
        Account account;
        if (!offlineMode)
            loadActiveAccount(account.accessToken, account.username, account.uuid, account.userProperties);
        return launchModern(account);
    }
    if (config.gameVersion != QLatin1String(GameVersions::kClassic)) {
        emit error("Minecraft " + config.gameVersion + " is not in this package.");
        return false;
    }
#ifdef Q_OS_MACOS
    if (!config.useWeave) {
        emit error("This Mac build requires Lunar with Weave 1.4.1 and Java 17.");
        return false;
    }
#endif

    process = new QProcess(qApp);
    connect(process, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), this, &OfflineLauncher::onProcessFinished);
    QString executable = config.useCustomJre ? resolveJavaExecutable(config.customJrePath) : findJavaExecutable(config.gameVersion);

    if (executable.isEmpty() || !QFileInfo(executable).isExecutable()) {
        emit error("Unable to find a valid Java executable.\nCheck the JRE Path in Game settings.");
        process->deleteLater();
        process = nullptr;
        return false;
    }

#ifdef Q_OS_WIN
    // Limit Mesa to the game in the bundled runtime. Never change system Java,
    // the Qt processes, or a JRE explicitly selected outside the package.
    const QDir gameBin(QDir(FS::getPackageRoot()).filePath(QStringLiteral("runtime/java/bin")));
    const bool bundled = !gameBin.canonicalPath().isEmpty() &&
        QFileInfo(executable).canonicalPath().compare(gameBin.canonicalPath(), Qt::CaseInsensitive) == 0;
    if (bundled && (!QFileInfo(gameBin.filePath("opengl32.dll")).isFile() ||
                    !QFileInfo(gameBin.filePath("libgallium_wgl.dll")).isFile())) {
        emit error("Missing Mesa Zink files in runtime/java/bin. Re-extract the complete ATW package.");
        process->deleteLater();
        process = nullptr;
        return false;
    }
#endif

    QString logsDir = FS::getLunarLogsPath();
    QDir().mkpath(logsDir);
    redactSessionTokens(config);

#ifdef Q_OS_MACOS
    QString preflightError;
    const auto platform = NativeInspection::currentPlatform();
    if (!NativeInspection::inspectMacJava17(executable, platform, &preflightError)) {
        emit error(preflightError);
        process->deleteLater();
        process = nullptr;
        return false;
    }
    // Mac admission reads release/Mach-O evidence. Do not execute an unknown
    // Java binary just to find out whether it belongs to this platform.
    JavaProbeResult javaProbe;
    javaProbe.ok = true;
    javaProbe.majorVersion = 17;
#else
    const auto platform = NativeInspection::currentPlatform();
    const JavaProbeResult javaProbe = probeJava(executable);
#endif
    if (config.useWeave && (!javaProbe.ok || javaProbe.majorVersion < 17)) {
        const QString message = javaProbe.ok
            ? QStringLiteral("Weave 1.4.1 requires Java 17 or newer; detected Java %1. Use the package Java runtime.").arg(javaProbe.majorVersion)
            : QStringLiteral("Unable to verify Java for Weave 1.4.1.\n") + javaProbe.output.trimmed();
        appendLauncherLog(QStringLiteral("[Weave Java] ") + message + QStringLiteral("\n") + javaProbe.output.trimmed());
        emit error(message);
        process->deleteLater();
        process = nullptr;
        return false;
    }
#if defined(ATW_TEST_PORTABLE) && !defined(Q_OS_MACOS)
    if (!javaProbe.ok)
        appendLauncherLog(QStringLiteral("[Java Optimizer] Java version probe failed: ") + javaProbe.output.trimmed().replace('\n', ' '));
    logLatencyDiagnostics(config, javaProbe);
#endif

#ifdef Q_OS_MACOS
    process->setProgram(JavaHost::program(QFileInfo(executable).path()));
#else
    process->setProgram(executable);
#endif
    process->setStandardInputFile(QProcess::nullDevice());

    QString workingDir = FS::combinePaths(
        FS::getLunarDirectory(),
        "offline",
        "multiver"
    );

    process->setWorkingDirectory(workingDir);

    QStringList workingDirFiles = QDir(workingDir).entryList(QDir::Files, QDir::Time | QDir::Reversed);

    QFileInfoList libsList = QDir(FS::getLibsDirectory()).entryInfoList(QDir::Files);

    QStringList classPath = Utils::getClassPath(workingDirFiles, config.gameVersion, config.modLoader);

    QStringList ichorClassPath = classPath;

    QString nativeError;
    const QString nativeArchiveStem = Utils::getNativesFile(workingDirFiles, config.gameVersion, platform, &nativeError);
    QString nativesFile;
    if (nativeArchiveStem.isEmpty() || !NativeInspection::prepareNativeArchive(
            FS::combinePaths(workingDir, nativeArchiveStem + QStringLiteral(".zip")),
            FS::getPackageRoot(),
            platform, config.gameVersion, &nativesFile, &nativeError)) {
        emit error(nativeError);
        process->deleteLater();
        process = nullptr;
        return false;
    }

    for(const QFileInfo& info : libsList) {
        classPath << info.absoluteFilePath();
    }

    QStringList args{
         "--add-modules", "jdk.naming.dns",
         "--add-exports", "jdk.naming.dns/com.sun.jndi.dns=java.naming",
#ifdef Q_OS_LINUX
         // Lunar does not let JNA unpack its own part, and Lunar's archive for Linux leaves it out.
         "-Djna.boot.library.path=" + nativesFile + QDir::listSeparator() + FS::combinePaths(FS::getPackageRoot(), QStringLiteral("lib/jna")),
#else
         "-Djna.boot.library.path=" + nativesFile,
#endif
         "-Dlog4j2.formatMsgNoLookups=true",
         "--add-opens", "java.base/java.io=ALL-UNNAMED",
         "-XX:+UseStringDeduplication",
         QString("-Xms%1m").arg(config.initialMemory),
         QString("-Xmx%1m").arg(config.maximumMemory),
         "-Djava.library.path=" + nativesFile,
         "-cp", classPath.join(QDir::listSeparator())
    };
    if (!preparing.isEmpty())
        args = QStringList{"-Datw.prepare=" + preparing} + (preparesAlone ? QStringList{"-Datw.prepare.threads=1"} : QStringList()) + args;

    // Preserve agent order. The verified extraction already exists, so the
    // legacy agent's exists-only extractor does not write unvalidated files.
    args << Utils::getAgentFlags("NativesPrepare", nativesFile);

    if (config.enableLunarEnable) {
        const QString lunarEnableAgent = FS::combinePaths(FS::getAgentsDirectory(), QStringLiteral("ATWLunarEnable"));
        if (QFileInfo::exists(lunarEnableAgent)) {
            args << Utils::getAgentFlags("ATWLunarEnable");
        } else {
            appendLauncherLog(QStringLiteral("[ATW LunarEnable] Bundled agent was not found; continuing without it."));
        }
    }

    for(const Agent& agent : config.agents)
        if(agent.enabled)
            args << "-javaagent:" + agent.path + '=' + agent.option;

#ifdef Q_OS_MACOS
    // Our own OpenGL on Metal, before Weave. Its agent goes back to Apple's OpenGL by itself when it does not trust the library (src/mac/atwgl/README.md).
    // Shader packs need Apple's OpenGL, so a chosen one wins.
    const QString metalJar = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime/metal189"), QStringLiteral("atwgl.jar"));
    if (preparing.isEmpty() && QFileInfo::exists(metalJar)) {
        args << QStringLiteral("-Datw.metal.offered=true");
        if (AccentSetting::metal()) {
            const QString game = config.useCustomMinecraftDir ? config.customMinecraftDir : FS::getMinecraftDirectory();
            const bool pack = !ShaderFiles(config.gameVersion, game).active().isEmpty();
            if (!pack)
                args << "-javaagent:" + metalJar << QStringLiteral("-Datw.gl=metal");
            appendLauncherLog(pack ? QStringLiteral("[Metal] A shader pack is on, so this start draws with Apple's OpenGL.") : QStringLiteral("[Metal] This start draws with our Metal."));
        }
    }
#endif

    QStringList modChanges;
    if(config.useWeave) {
        modChanges = Atw::Core::WeaveMods::prepareForLaunch();
        QString weaveModsError;
        if (!ensureConfiguredWeaveRuntime(&weaveModsError)) {
            emit error(weaveModsError);
            process->deleteLater();
            process = nullptr;
            return false;
        }
        args << "-javaagent:" + FS::combinePaths(weaveRuntimeDirectory(),
                    QStringLiteral("Weave-Loader-Agent-1.4.1.jar"));
    }

#if defined(ATW_TEST_PORTABLE) && !defined(Q_OS_MACOS)
    QStringList removedJvmArgs;
    args << buildProfileArgs(config, executable, javaProbe);
    args << sanitizeJvmArgs(QProcess::splitCommand(config.jvmArgs), &removedJvmArgs);
    for (const QString& removedArg : removedJvmArgs)
        appendLauncherLog(QStringLiteral("[Java Optimizer] Removed unsupported JVM arg: ") + removedArg);
#else
    args << sanitizeJvmArgs(QProcess::splitCommand(config.jvmArgs));
#endif

#ifdef Q_OS_MACOS
    // Native loading and input selection are launcher-owned after custom args.
    const QStringList macOwnedProperties{
        QStringLiteral("java.home"), QStringLiteral("java.library.path"),
        QStringLiteral("os.name"), QStringLiteral("os.arch"), QStringLiteral("sun.arch.data.model"),
        QStringLiteral("org.lwjgl.librarypath"), QStringLiteral("net.java.games.input.librarypath"),
        QStringLiteral("atw.input.macContinuity")
    };
    for (int index = args.size() - 1; index >= 0; --index) {
        if (!args[index].startsWith(QStringLiteral("-D"))) continue;
        const QString property = args[index].mid(2).section('=', 0, 0);
        if (macOwnedProperties.contains(property) || property.startsWith(QStringLiteral("jna.")))
            args.removeAt(index);
    }
    args << "-Djna.boot.library.path=" + nativesFile
         << "-Djava.library.path=" + nativesFile
         << "-Dorg.lwjgl.librarypath=" + nativesFile
         << "-Dnet.java.games.input.librarypath=" + nativesFile
         << "-Djna.nosys=true" << "-Djna.nounpack=true";
    args << QStringLiteral("-Datw.input.macContinuity=%1").arg(config.macInputContinuity ? "true" : "false");
    args << QStringLiteral("-Xdock:name=ATW Client")
         << "-Xdock:icon=" + gameIconPath(QStringLiteral("png"), QStringLiteral("branding/atw.png"))
         << QStringLiteral("-Dapple.awt.application.name=ATW Client");
#endif

    if (config.useWeave) {
        for (int index = args.size() - 1; index >= 0; --index) {
            if (args[index].startsWith(QStringLiteral("-Dweave.")))
                args.removeAt(index);
        }
        const QString privateHome = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/home"));
        const QString privateTemp = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp"));
        if (!QDir().mkpath(privateHome) || !QDir().mkpath(privateTemp)) {
            emit error("Extract ATW into a writable folder; cannot create private Java storage.");
            process->deleteLater();
            process = nullptr;
            return false;
        }
        args << "-Duser.home=" + privateHome << "-Djava.io.tmpdir=" + privateTemp
             << "-Dweave.mods.directory=" + FS::getWeaveModsDirectory()
             << "-Dweave.vanilla.jar.path=" + FS::combinePaths(weaveRuntimeDirectory(), QStringLiteral("vanilla-1.8.9.jar"))
             << "-Dweave.repo.local.path=" + weaveRepositoryDirectory()
             << QStringLiteral("-Dweave.repo.offline.enabled=%1").arg(config.weaveOffline ? "true" : "false")
             // Lunar's class store has to know every jar its classes can come from (modern/start, Classic).
             << "-Datw.start.jars=" + FS::combinePaths(weaveRuntimeDirectory(), QStringLiteral("Weave-Loader-Agent-1.4.1.jar"));
    }

    // The picture behind the loading screen and the main menu; without it the game uses the one it carries.
    const QString scene = Scenes::base(QLatin1String(GameVersions::kClassic));
    if (!scene.isEmpty())
        args << "-Datw.scene=" + scene;
    if (!Scenes::shaders().isEmpty())
        args << "-Datw.shaders=" + Scenes::shaders();
    args << "-Datw.version=" + BuildConfig::shown() << "-Datw.minecraft=" + config.gameVersion;
    if (!ModTexts::pictures().isEmpty())
        args << "-Datw.mods=" + ModTexts::pictures();
    if (const QString marks = VersionFiles::marks(FS::getPackageRoot()); !marks.isEmpty())
        args << "-Datw.marks=" + marks;
    if (!showFolder.isEmpty())
        args << "-Datw.show=" + showFolder;
    if (preparing.isEmpty())
        args << manners(showFolder);
    if (reducedMotion)
        args << QStringLiteral("-Datw.calm=true");

    QString accessToken, username, uuid, userProperties;
#ifdef ATW_PACKAGE_MODE
    // Set these after custom flags so a copied setting cannot redirect storage.
    const QString portableHome = FS::combinePaths(FS::getPackageRoot(), "data/home");
    const QString portableTemp = FS::combinePaths(FS::getPackageRoot(), "data/tmp");
    for (const QString& directory : {portableHome, portableTemp,
            portableHome + "/AppData/Roaming", portableHome + "/AppData/Local"}) {
        if (!QDir().mkpath(directory)) {
            emit error("Extract ATW into a writable folder. Cannot create: " + directory);
            process->deleteLater();
            process = nullptr;
            return false;
        }
    }
    args << "-Duser.home=" + portableHome << "-Djava.io.tmpdir=" + portableTemp;
    FS::linkMinecraftFolder();
#endif
    if (!offlineMode)
        loadActiveAccount(accessToken, username, uuid, userProperties);

    withAccount = !accessToken.isEmpty();
    if (!withAccount) {
        accessToken = "0";
        userProperties = "{}";
    }

    QString gameDir = config.useCustomMinecraftDir ? config.customMinecraftDir : FS::getMinecraftDirectory();
    if (preparing.isEmpty()) {      // otherwise the player's options may still be on their way
        PackSelection::applyDefault(gameDir);
        // The game died with a shader pack last time: this start goes without one.
        const QString stopped = ShaderFiles(config.gameVersion, gameDir).beforeStart();
        if (!stopped.isEmpty())
            appendLauncherLog(stopped);
        sanitizeMinecraftOptions(gameDir, config.maxFps);
    }

    const QSize gameWindow = preparing.isEmpty() ? gameWindowSize(config) : QSize(854, 480);
    QStringList genesisArgs{
            "com.moonsworth.lunar.genesis.Genesis",
            "--version", Utils::getGameVersion(config.gameVersion),
            "--accessToken", accessToken,
            "--assetIndex", useCustomAssetIndex ? customAssetIndex : Utils::getAssetsIndex(config.gameVersion),
            "--userProperties", userProperties,
            "--gameDir", gameDir,
            "--launcherVersion", "3.1.3",
            "--width", QString::number(gameWindow.width()),
            "--height", QString::number(gameWindow.height()),
            "--workingDirectory", ".",
            "--classpathDir", ".",
            "--ichorClassPath", ichorClassPath.join(QString(",")),
            "--ichorExternalFiles", Utils::getExternalFiles(workingDirFiles, config.gameVersion, config.modLoader).join(QString(","))
    };

    if (!username.isEmpty())
        genesisArgs << "--username" << username;
    if (!uuid.isEmpty())
        genesisArgs << "--uuid" << uuid;

    args << genesisArgs;

    if(config.joinServerOnLaunch)
        args << "--server" << config.serverIp;

    process->setArguments(args);

    QProcessEnvironment env = cleanJavaEnvironment();
#ifdef Q_OS_WIN
    if (bundled) {
        env.insert("GALLIUM_DRIVER", "zink");
        env.insert("MESA_LOADER_DRIVER_OVERRIDE", "zink");
        // Shader packs such as BSL name extensions in the middle of a shader, which drivers accept and Mesa refuses.
        env.insert("allow_glsl_extension_directive_midshader", "true");
        // Prefer NVIDIA over the integrated adapter on the tested dual-GPU PC.
        // Leave the loader unfiltered on systems without an NVIDIA adapter.
        DISPLAY_DEVICEW adapter{};
        adapter.cb = sizeof(adapter);
        for (DWORD i = 0; EnumDisplayDevicesW(nullptr, i, &adapter, 0); ++i) {
            if (QString::fromWCharArray(adapter.DeviceID).startsWith("PCI\\VEN_10DE", Qt::CaseInsensitive)) {
                env.insert("VK_LOADER_DRIVERS_SELECT", "nv*");
                break;
            }
        }
    }
#endif
#if defined(Q_OS_MACOS) && !defined(ATW_PACKAGE_MODE)
    // Mac private-home isolation also applies to legacy development targets.
    env.insert("HOME", FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/home")));
    env.insert("TMPDIR", FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp")) + QLatin1Char('/'));
#endif
#if defined(ATW_PACKAGE_MODE) && defined(Q_OS_WIN)    // see launchModern()
    env.insert("USERPROFILE", QDir::toNativeSeparators(portableHome));
    env.insert("HOME", QDir::toNativeSeparators(portableHome));
    env.insert("APPDATA", QDir::toNativeSeparators(portableHome + "/AppData/Roaming"));
    env.insert("LOCALAPPDATA", QDir::toNativeSeparators(portableHome + "/AppData/Local"));
    env.insert("TEMP", QDir::toNativeSeparators(portableTemp));
    env.insert("TMP", QDir::toNativeSeparators(portableTemp));
#endif

#ifdef Q_OS_LINUX
    // LWJGL 2 runs xrandr to learn about the screens. Where the system has none, ours is found last.
    // As on Windows: packs such as BSL name extensions in the middle of a shader, which Mesa refuses otherwise. Other drivers do not read this.
    env.insert("allow_glsl_extension_directive_midshader", "true");
    LinuxDesktop::useUtf8(env);
    env.insert("PATH", env.value("PATH", "/usr/local/bin:/usr/bin:/bin") + QLatin1Char(':') + FS::combinePaths(FS::getPackageRoot(), QStringLiteral("tools")));
#endif
    process->setProcessEnvironment(env);

    process->setStandardOutputFile(FS::combinePaths(logsDir, "renderer.log"), QIODevice::Truncate);
#ifdef ATW_TEST_PORTABLE
    process->setStandardErrorFile(FS::combinePaths(logsDir, "main.log"), QIODevice::Append);
#else
    process->setStandardErrorFile(FS::combinePaths(logsDir, "main.log"), QIODevice::Truncate);
#endif

#ifdef Q_OS_WIN
    process->setCreateProcessArgumentsModifier([](QProcess::CreateProcessArguments* args) {
        args->flags |= 0x00000008; // DETACHED_PROCESS - game continues when launcher closes
    });
#else
    process->setChildProcessModifier([]() { setsid(); });
#endif
    if (!preparing.isEmpty())
        behind(logsDir);

    process->start();
    if (!process->waitForStarted(5000)) {
        emit error("Failed to start process: " + process->errorString());
        process->deleteLater();
        process = nullptr;
        return false;
    }

    launchedPid = process->processId();
    if (!preparing.isEmpty()) {
        emit processStarted();
        return true;
    }
    // Logged after start: starting the game truncates main.log.
    for (const QString& change : modChanges)
        appendLauncherLog(QStringLiteral("[Mods] ") + change);
    if (gameWindow != QSize(config.windowWidth, config.windowHeight))
        appendLauncherLog(QStringLiteral("[Launcher] Game window %1x%2 does not fit this screen; opened at %3x%4.")
                              .arg(config.windowWidth).arg(config.windowHeight)
                              .arg(gameWindow.width()).arg(gameWindow.height()));
    scheduleMinecraftWindowIcon(launchedPid);
#ifdef Q_OS_WIN
    if (bundled && qgetenv("ATW_RENDER_CORE") != "0")
        scheduleRenderCore();
#endif
    emit processStarted();

    return true;
}

QString OfflineLauncher::findJavaExecutable(const QString& gameVersion) {
#if defined(Q_OS_MACOS) || defined(ATW_PACKAGE_MODE)
    Q_UNUSED(gameVersion);
    // Packaged builds use their own Java 17 when no custom path is selected.
    return resolveJavaExecutable(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime/java")));
#else
    QDir jreDir = QDir(FS::combinePaths(FS::getLunarDirectory(), "jre"));

    QFileInfoList jreSubDirs = jreDir.entryInfoList(QDir::Dirs, QDir::Time | QDir::Reversed);

    QString targetJrePrefix = QStringLiteral("zulu17");
    if (gameVersion.startsWith(QStringLiteral("1.7")) || 
        gameVersion.startsWith(QStringLiteral("1.8")) || 
        gameVersion.startsWith(QStringLiteral("1.12"))) {
        targetJrePrefix = QStringLiteral("zulu8");
    } else if (gameVersion.startsWith(QStringLiteral("1.16"))) {
        targetJrePrefix = QStringLiteral("zulu16");
    }

    QString fallbackExecutable;

    for (QFileInfo jreSubDir : jreSubDirs) {

        if (jreSubDir.fileName().length() != 40)
            continue;

        QFileInfoList jreSubDirSubDirs = QDir(jreSubDir.absoluteFilePath()).entryInfoList(QDir::Dirs, QDir::Time | QDir::Reversed);

        for (const QFileInfo& jreSubDirSubDir : jreSubDirSubDirs) {
            QString potentialExecutable = FS::combinePaths(
                jreSubDirSubDir.absoluteFilePath(),
                "bin",
#ifdef Q_OS_WIN
                "javaw.exe"
#else
                "java"
#endif

            );

            if (QFileInfo(potentialExecutable).isExecutable()) {
                if (jreSubDirSubDir.fileName().startsWith(targetJrePrefix, Qt::CaseInsensitive)) {
                    return potentialExecutable;
                }
                if (fallbackExecutable.isEmpty()) {
                    fallbackExecutable = potentialExecutable;
                }
            }
        }
    }

    return fallbackExecutable;
#endif
}

QString OfflineLauncher::resolveJavaExecutable(const QString& path) {
    QString trimmedPath = QDir::fromNativeSeparators(path.trimmed());
    if (trimmedPath.isEmpty())
        return {};
#ifdef Q_OS_MACOS
    if (QDir::isRelativePath(trimmedPath))
        trimmedPath = FS::combinePaths(FS::getPackageRoot(), trimmedPath);
#endif

    QFileInfo info(trimmedPath);
    if (info.isFile()) {
#ifdef Q_OS_WIN
        // Only redirect our bundled runtime; custom external Java stays user-owned.
        const QString bundledBin = QDir(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime/java/bin"))).canonicalPath();
        const QString branded = FS::combinePaths(info.absolutePath(), QStringLiteral("ATW Client.exe"));
        if (!bundledBin.isEmpty() && info.canonicalPath() == bundledBin
                && (info.fileName().compare(QStringLiteral("java.exe"), Qt::CaseInsensitive) == 0
                    || info.fileName().compare(QStringLiteral("javaw.exe"), Qt::CaseInsensitive) == 0)
                && QFileInfo(branded).isExecutable())
            return branded;
        if (info.fileName().compare(QStringLiteral("java.exe"), Qt::CaseInsensitive) == 0) {
            QString javaw = FS::combinePaths(info.absolutePath(), QStringLiteral("javaw.exe"));
            if (QFileInfo(javaw).isExecutable())
                return javaw;
        }
#endif
        return info.absoluteFilePath();
    }

    if (!info.isDir())
        return {};

    QStringList candidateDirs;
    candidateDirs << info.absoluteFilePath();
    if (info.fileName().compare(QStringLiteral("bin"), Qt::CaseInsensitive) != 0)
        candidateDirs << FS::combinePaths(info.absoluteFilePath(), QStringLiteral("bin"));
#ifdef Q_OS_MACOS
    candidateDirs << FS::combinePaths(info.absoluteFilePath(), QStringLiteral("Contents/Home/bin"));
    candidateDirs << FS::combinePaths(info.absoluteFilePath(), QStringLiteral("Home/bin"));
#endif

    for (const QString& candidateDir : candidateDirs) {
#ifdef Q_OS_WIN
        QStringList executableNames{QStringLiteral("javaw.exe"), QStringLiteral("java.exe")};
        if (QDir(candidateDir).canonicalPath() == QDir(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime/java/bin"))).canonicalPath())
            executableNames.prepend(QStringLiteral("ATW Client.exe"));
#else
        const QStringList executableNames{QStringLiteral("java")};
#endif
        for (const QString& executableName : executableNames) {
            QString executable = FS::combinePaths(candidateDir, executableName);
            if (QFileInfo(executable).isExecutable())
                return executable;
        }
    }

    return {};
}

QStringList OfflineLauncher::sanitizeJvmArgs(const QStringList& args, QStringList* removedArgs) {
    QStringList filteredArgs;

    for (const QString& arg : args) {
        if (arg == QStringLiteral("-XX:+UseG1GC") ||
            arg == QStringLiteral("-XX:+UnlockExperimentalVMOptions") ||
            arg == QStringLiteral("-XX:+UseStringDeduplication") ||
            arg == QStringLiteral("-XX:+AlwaysActAsServerClassMachine") ||
            arg == QStringLiteral("-XX:-UsePerfData") ||
            arg == QStringLiteral("-XX:+PerfDisableSharedMem") ||
            arg == QStringLiteral("-Xverify:none") ||
            arg.startsWith(QStringLiteral("-Xss")) ||
            arg.startsWith(QStringLiteral("-Xmn")) ||
            arg.startsWith(QStringLiteral("-XX:MaxGCPauseMillis=")) ||
            arg.startsWith(QStringLiteral("-XX:MaxTenuringThreshold=")) ||
            arg.startsWith(QStringLiteral("-XX:SurvivorRatio=")) ||
            arg.startsWith(QStringLiteral("-XX:G1HeapRegionSize=")) ||
            arg.startsWith(QStringLiteral("-XX:G1MixedGCCountTarget=")) ||
            arg.startsWith(QStringLiteral("-XX:G1MixedGCLiveThresholdPercent=")) ||
            // Young-generation caps and GC thread counts, for RAM-tiered and low-core tuning.
            arg.startsWith(QStringLiteral("-XX:G1NewSizePercent=")) ||
            arg.startsWith(QStringLiteral("-XX:G1MaxNewSizePercent=")) ||
            arg.startsWith(QStringLiteral("-XX:ParallelGCThreads=")) ||
            arg.startsWith(QStringLiteral("-XX:ConcGCThreads=")) ||
            // Opt-in diagnostics: memory attribution (jcmd VM.native_memory) and GC logs.
            arg == QStringLiteral("-XX:NativeMemoryTracking=summary") ||
            arg == QStringLiteral("-XX:NativeMemoryTracking=off") ||
            arg.startsWith(QStringLiteral("-Xlog:gc"))) {
            filteredArgs << arg;
        } else if (arg.startsWith(QStringLiteral("-D")) && !arg.startsWith(QStringLiteral("-Dgraal."))) {
            filteredArgs << arg;
        } else if (removedArgs) {
            removedArgs->append(arg);
        }
    }

    return filteredArgs;
}

// A list with a gap, such as ["a.zip",], ends 1.8.9 before its window. Only the shape counts: names can be in the system's code page.
static bool isPackList(const QByteArray& text) {
    const QJsonDocument list = QJsonDocument::fromJson(QString::fromLatin1(text).toUtf8());
    const QJsonArray all = list.array();
    return list.isArray() && std::all_of(all.begin(), all.end(), [](const QJsonValue& each) { return each.isString(); });
}

void OfflineLauncher::sanitizeMinecraftOptions(const QString& gameDir, int maxFps) {
    QString optionsPath = FS::combinePaths(gameDir, QStringLiteral("options.txt"));
    QFile optionsFile(optionsPath);
    if (optionsFile.exists() && optionsFile.open(QIODevice::ReadOnly | QIODevice::Text)) {
        QList<QByteArray> lines = optionsFile.readAll().split('\n');
        optionsFile.close();

        bool changed = false;
        bool foundMaxFps = false;
        for (QByteArray& line : lines) {
            QByteArray trimmed = line.trimmed();
            if (trimmed == "streamPreferredServer:") {
                line = "streamPreferredServer:default";
                changed = true;
            } else if (const qsizetype at = trimmed.indexOf(':'); (trimmed.startsWith("resourcePacks:") || trimmed.startsWith("incompatibleResourcePacks:")) && !isPackList(trimmed.mid(at + 1))) {
                line = trimmed.left(at + 1) + "[]";
                changed = true;
            } else if (trimmed.startsWith("maxFps:")) {
                foundMaxFps = true;
                const QByteArray updated = "maxFps:" + QByteArray::number(maxFps);
                if (trimmed != updated) {
                    line = updated;
                    changed = true;
                }
            }
        }

        if (!foundMaxFps) {
            lines.append("maxFps:" + QByteArray::number(maxFps));
            changed = true;
        }

        if (changed && optionsFile.open(QIODevice::WriteOnly | QIODevice::Text | QIODevice::Truncate)) {
            optionsFile.write(lines.join('\n'));
            optionsFile.close();
        }
    }

    QString lunarOptionsPath = FS::combinePaths(gameDir, QStringLiteral("optionsLC.txt"));
    QFile lunarOptionsFile(lunarOptionsPath);
    if (!lunarOptionsFile.exists() || !lunarOptionsFile.open(QIODevice::ReadOnly | QIODevice::Text))
        return;

    QJsonParseError parseError;
    QJsonDocument lunarOptionsDocument = QJsonDocument::fromJson(lunarOptionsFile.readAll(), &parseError);
    lunarOptionsFile.close();
    if (parseError.error != QJsonParseError::NoError || !lunarOptionsDocument.isObject())
        return;

    QJsonObject lunarOptions = lunarOptionsDocument.object();
    const QString maxFpsText = QString::number(maxFps);
    if (lunarOptions.value(QStringLiteral("maxFps")).toString() == maxFpsText
            && lunarOptions.value(QStringLiteral("maxFPS")).toInt() == maxFps) {
        return;
    }

    lunarOptions[QStringLiteral("maxFps")] = maxFpsText;
    lunarOptions[QStringLiteral("maxFPS")] = maxFps;
    if (!lunarOptionsFile.open(QIODevice::WriteOnly | QIODevice::Text | QIODevice::Truncate))
        return;

    lunarOptionsFile.write(QJsonDocument(lunarOptions).toJson(QJsonDocument::Compact));
    lunarOptionsFile.close();
}

void OfflineLauncher::scheduleMinecraftWindowIcon(qint64 pid) {
#ifdef Q_OS_WIN
    if (pid <= 0)
        return;

    auto context = std::make_shared<MinecraftWindowBrandingContext>();
    context->pid = static_cast<DWORD>(pid);
    context->title = gameTitle(config.gameVersion).toStdWString();
    context->loadIcons(AccentSetting::current());

    applyMinecraftWindowBranding(context);

    QTimer* timer = new QTimer(qApp);
    timer->setInterval(1000);
    timer->setTimerType(Qt::CoarseTimer);
    QObject::connect(timer, &QTimer::timeout, timer, [timer, context]() {
        if (!isWindowsProcessRunning(context->pid)) {
            timer->stop();
            timer->deleteLater();
            return;
        }

        // Follow a color change made while the game is open.
        context->loadIcons(AccentSetting::current());
        applyMinecraftWindowBranding(context);
    });
    timer->start();
#elif defined(Q_OS_LINUX)
    if (pid <= 0 || !process)
        return;
    struct Shown { quintptr window = 0; QString accent; };
    auto* timer = new QTimer(process);      // ends with the game
    timer->setInterval(1000);
    connect(timer, &QTimer::timeout, timer, [pid, title = gameTitle(config.gameVersion), shown = Shown()]() mutable {
        const quintptr window = GameWindow::find(pid);
        if (!window)
            return;
        // The game names its window again and again. Its picture only changes with the accent.
        const QString accent = AccentSetting::current();
        QVector<QImage> icons;
        if (window != shown.window || accent != shown.accent) {
            const QImage picture(gameIconPath(QStringLiteral("png"), QStringLiteral("branding/atw.png")));
            for (const int size : {32, 64, 128})
                if (!picture.isNull())
                    icons << picture.scaled(size, size, Qt::KeepAspectRatio, Qt::SmoothTransformation);
            shown = {window, accent};
        }
        GameWindow::brand(window, title, icons);
    });
    timer->start();
#else
    Q_UNUSED(pid);
#endif
}
