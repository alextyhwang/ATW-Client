//
// Created by nils on 12/1/21.
//

#include "config.h"

#include <QStandardPaths>
#include <QJsonObject>
#include <QProcess>
#include <QJsonArray>
#include <QFileInfo>
#include <QDir>
#include <QFile>
#include <QJsonDocument>
#include <QApplication>

#include "util/systemmemory.h"

#if defined(ATW_TEST_PORTABLE) || defined(ATW_PACKAGE_MODE)
#define ATW_LOCAL_PACKAGE_PATHS
#endif

static QString resolvePortablePath(const QString& path) {
#ifdef ATW_LOCAL_PACKAGE_PATHS
    if (path.isEmpty() || QDir::isAbsolutePath(path))
        return path;

    return QDir(FS::getPackageRoot()).filePath(path);
#else
    return path;
#endif
}

static QString storePortablePath(const QString& path) {
#ifdef ATW_LOCAL_PACKAGE_PATHS
    if (path.isEmpty() || !QDir::isAbsolutePath(path))
        return path;

    QDir appDir(FS::getPackageRoot());
    const QString relativePath = appDir.relativeFilePath(path);
    if (!relativePath.startsWith("..") && !QDir::isAbsolutePath(relativePath))
        return QDir::toNativeSeparators(relativePath);
#endif

    return path;
}

#ifdef ATW_TEST_PORTABLE
static const QString defaultJvmArgs = QString();
#elif defined(Q_OS_MACOS)
// Conservative Java 17 baseline. Heap sizing stays in Config; avoid the x86
// tuning string and fixed young-generation size on an unqualified Mac stack.
static const QString defaultJvmArgs = QStringLiteral("-XX:+UseG1GC");
#else
static const QString defaultJvmArgs = QStringLiteral(
    "-Xverify:none "
    "-Xss2M "
    "-Xmn1G "
    "-XX:+UnlockExperimentalVMOptions "
    "-XX:+UseG1GC "
    "-XX:MaxGCPauseMillis=40 "
    "-XX:+AlwaysActAsServerClassMachine "
    "-XX:MaxTenuringThreshold=1 "
    "-XX:SurvivorRatio=32 "
    "-XX:G1HeapRegionSize=8M "
    "-XX:G1MixedGCCountTarget=4 "
    "-XX:G1MixedGCLiveThresholdPercent=90 "
    "-XX:-UsePerfData "
    "-XX:+PerfDisableSharedMem "
    "-XX:+UseLargePages "
    "-XX:+AlwaysPreTouch "
    "-XX:+UseFastStosb "
    "-XX:+EliminateLocks "
    "-XX:+EnableJVMCIProduct "
    "-XX:+EnableJVMCI "
    "-XX:+UseJVMCICompiler "
    "-XX:+EagerJVMCI"
);
#endif

static QString packageJavaPath() {
    return FS::combinePaths(
        FS::combinePaths(FS::getPackageRoot(), QStringLiteral("runtime"), QStringLiteral("java")),
        QStringLiteral("bin"),
#ifdef Q_OS_WIN
        QStringLiteral("java.exe")
#else
        QStringLiteral("java")
#endif
    );
}

// Written with the settings since version 2. Before that the launcher stayed open by default and wrote so without being asked, so a
// "closeOnLaunch": false from then says nothing about what the player wants, while a true was chosen.
static const int kSettingsVersion = 2;

static bool readCloseOnLaunch(const QJsonObject& settings) {
    return settings["closeOnLaunch"].toBool(true) || settings["settingsVersion"].toInt(1) < 2;
}

static QString legacyConfigFilePath() {
    return QStandardPaths::writableLocation(QStandardPaths::GenericConfigLocation) + QStringLiteral("/atw-client/settings.json");
}

void Config::save() {
    QJsonObject saveObj;

    saveObj["settingsVersion"] = kSettingsVersion;
    saveObj["version"] = gameVersion;
    saveObj["modLoader"] = modLoader;

    saveObj["keepMemorySame"] = keepMemorySame;
    saveObj["initialMemory"] = initialMemory;
    saveObj["maxMemory"] = maximumMemory;

    saveObj["useCustomJre"] = useCustomJre;
    saveObj["customJrePath"] = storePortablePath(customJrePath);

    saveObj["closeOnLaunch"] = closeOnLaunch;
    saveObj["autoLaunchOnOpen"] = autoLaunchOnOpen;
    saveObj["showSpeedMods"] = showSpeedMods;

    saveObj["jvmArgs"] = jvmArgs;
    saveObj["javaOptimizationProfile"] = javaOptimizationProfile;
    saveObj["useLargePages"] = useLargePages;
    saveObj["showGpuReminder"] = showGpuReminder;
    saveObj["enableLunarEnable"] = enableLunarEnable;

    saveObj["useCustomMinecraftDir"] = useCustomMinecraftDir;
    saveObj["customMinecraftDir"] = storePortablePath(customMinecraftDir);

    saveObj["joinServerOnLaunch"] = joinServerOnLaunch;
    saveObj["serverIp"] = serverIp;

    saveObj["useWeave"] = useWeave;
    saveObj["weaveOffline"] = weaveOffline;
    saveObj["macInputContinuity"] = macInputContinuity;

    saveObj["windowWidth"] = windowWidth;
    saveObj["windowHeight"] = windowHeight;
    saveObj["maxFps"] = maxFps;
    saveObj["msaClientId"] = msaClientId;

    QJsonArray arr;
    for(const Agent& agent : agents){
        QJsonObject agentObj;
        agentObj["path"] = storePortablePath(agent.path);
        agentObj["option"] = agent.option;
        agentObj["enabled"] = agent.enabled;

        arr.append(agentObj);
    }

    saveObj["agents"] = arr;

    saveJsonToConfig(saveObj);
}

Config Config::load() {
    QJsonObject jsonObj = loadJsonFromConfig();

    QJsonArray arr = jsonObj["agents"].toArray();

    QList<Agent> agents;

    for(auto val : arr){
        if(val.isObject()){
            QJsonObject obj = val.toObject();

            QString path = resolvePortablePath(obj["path"].toString());
            QString option = obj["option"].toString({});
            bool enabled = obj["enabled"].toBool(true);

            if(QFile::exists(path)){
                agents.append({path, option, enabled});
            }
        }else{
            QString path = resolvePortablePath(val.toString());
            agents.append({path, {}});
        }
    }

    QString jvmArgs = jsonObj["jvmArgs"].toString(defaultJvmArgs).trimmed();
    if (jvmArgs.isEmpty())
        jvmArgs = defaultJvmArgs;

    return {
        jsonObj["version"].toString("1.8.9"),
        jsonObj["modLoader"].toString("Optifine"),
        jsonObj["keepMemorySame"].toBool(true),
        jsonObj["initialMemory"].toInt(Atw::recommendedHeapMb(Atw::systemMemoryBytes())),
        jsonObj["maxMemory"].toInt(Atw::recommendedHeapMb(Atw::systemMemoryBytes())),
        jsonObj["useCustomJre"].toBool(
#ifdef ATW_PACKAGE_MODE
            true
#else
            false
#endif
        ),
        resolvePortablePath(jsonObj["customJrePath"].toString(
#ifdef ATW_PACKAGE_MODE
            packageJavaPath()
#else
            QString()
#endif
        )),
        jvmArgs,
        jsonObj["javaOptimizationProfile"].toString(QStringLiteral("stable-g1")),
        jsonObj["useLargePages"].toBool(false),
        jsonObj["showGpuReminder"].toBool(true),
        jsonObj["enableLunarEnable"].toBool(true),
        readCloseOnLaunch(jsonObj),
        jsonObj["autoLaunchOnOpen"].toBool(true),
        jsonObj["showSpeedMods"].toBool(false),
        jsonObj["useCustomMinecraftDir"].toBool(false),
        resolvePortablePath(jsonObj["customMinecraftDir"].toString()),
        jsonObj["joinServerOnLaunch"].toBool(false),
        jsonObj["serverIp"].toString(),
        jsonObj["windowWidth"].toInt(640),
        jsonObj["windowHeight"].toInt(480),
        jsonObj["maxFps"].toInt(480) > 0 ? jsonObj["maxFps"].toInt(480) : 480,
        jsonObj["useWeave"].toBool(
#ifdef ATW_PACKAGE_MODE
            true
#else
            false
#endif
        ),
        jsonObj["weaveOffline"].toBool(true),
        jsonObj["macInputContinuity"].toBool(false),
        agents,
        jsonObj["msaClientId"].toString().trimmed()
    };
}

void Config::saveJsonToConfig(const QJsonObject &jsonObject) {
    const QString filePath = configFilePath();
    QString path = QFileInfo(filePath).absolutePath();
    QDir dir;
    if(!dir.exists(path)){
        dir.mkpath(path);
    }

    QFile configFile(filePath);

    configFile.open(QIODevice::WriteOnly);

    configFile.write(QJsonDocument(jsonObject).toJson());

    configFile.close();
}

QJsonObject Config::loadJsonFromConfig() {
    QFile configFile(configFilePath());
    if (!configFile.open(QIODevice::ReadOnly | QIODevice::Text)) {
        return {};
    }

    QJsonObject jsonObj = QJsonDocument::fromJson(configFile.readAll()).object();

    configFile.close();

    return jsonObj;
}

QString Config::configFilePath() {
#ifdef ATW_LOCAL_PACKAGE_PATHS
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("config"), QStringLiteral("settings.json"));
#else
    return legacyConfigFilePath();
#endif
}
