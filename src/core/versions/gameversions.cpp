#include "gameversions.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QVersionNumber>

#include <algorithm>

#include "config/config.h"
#include "util/fs.h"

const char* const GameVersions::kClassic = "1.8.9";

namespace {
using GameVersions::Version;

QStringList strings(const QJsonValue& value) {
    QStringList result;
    for (const QJsonValue& each : value.toArray())
        result << each.toString();
    return result;
}

// Catalog names become paths, so they must stay below the folder they are used in.
bool plainPath(const QString& path) {
    return !path.isEmpty() && !path.contains(QLatin1String("..")) && !path.contains(QLatin1Char(':')) && !path.startsWith(QLatin1Char('/'))
        && !path.contains(QLatin1Char('\\'));
}

QVector<Version> load() {
    QVector<Version> versions;
    Version classic;
    classic.id = QLatin1String(GameVersions::kClassic);
    classic.java = QStringLiteral("runtime/java");
    versions << classic;

    QFile file(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("versions/catalog.json")));
    if (!file.open(QIODevice::ReadOnly))
        return versions;
    static const QRegularExpression name(QStringLiteral("^\\d+(\\.\\d+){1,2}$"));
    for (const QJsonValue& value : QJsonDocument::fromJson(file.readAll()).object().value(QStringLiteral("versions")).toArray()) {
        const QJsonObject from = value.toObject();
        Version version;
        version.id = from["id"].toString();
        version.java = from["java"].toString();
        version.assetIndex = from["assetIndex"].toString();
        version.natives = from["natives"].toString();
        version.ui = from["ui"].toString();
        version.mainClass = from["mainClass"].toString();
        version.jvm = strings(from["jvm"]);
        version.classPath = strings(from["classPath"]);
        version.externalFiles = strings(from["externalFiles"]);
        version.mods = strings(from["mods"]);
        version.packFormat = from["packFormat"].toInt();
        version.vulkan = from["vulkan"].toBool();
        version.hudCaching = from["hudCaching"].toBool(true);
        QStringList paths = version.classPath + version.externalFiles + version.mods;
        paths << version.java << version.natives << version.ui;
        if (!name.match(version.id).hasMatch() || version.classic() || version.packFormat < 1 || version.mainClass.isEmpty()
                || version.classPath.isEmpty() || !std::all_of(paths.begin(), paths.end(), plainPath))
            continue;
        versions << version;
    }
    std::sort(versions.begin(), versions.end(), [](const Version& a, const Version& b) {
        return QVersionNumber::fromString(b.id) < QVersionNumber::fromString(a.id);
    });
    return versions;
}
}

bool GameVersions::Version::classic() const {
    return id == QLatin1String(kClassic);
}

const QVector<GameVersions::Version>& GameVersions::all() {
    static const QVector<Version> versions = load();
    return versions;
}

const GameVersions::Version& GameVersions::find(const QString& id) {
    const QVector<Version>& versions = all();
    for (const Version& version : versions)
        if (version.id == id)
            return version;
    return *std::find_if(versions.begin(), versions.end(), [](const Version& version) { return version.classic(); });
}

QString GameVersions::problem(const Version& version) {
    if (version.classic())
        return {};
    const QString root = FS::getPackageRoot(), files = FS::combinePaths(lunarDirectory(), QStringLiteral("offline/multiver"));
    QStringList needed{FS::combinePaths(root, version.java, QStringLiteral("bin")), FS::combinePaths(files, QStringLiteral("natives"), version.natives),
                       FS::combinePaths(lunarDirectory(), QStringLiteral("ui"), version.ui, QStringLiteral("index.html")),
                       FS::combinePaths(lunarDirectory(), QStringLiteral("shared/assets/indexes"), version.assetIndex + QStringLiteral(".json"))};
    for (const QString& name : version.classPath)
        needed << FS::combinePaths(files, name);
    for (const QString& name : version.mods)
        needed << FS::combinePaths(root, QStringLiteral("versions/mods"), name);
    for (const QString& path : needed)
        if (!QFileInfo::exists(path))
            return QStringLiteral("Minecraft %1 is incomplete in this package. Missing: %2").arg(version.id, QDir(root).relativeFilePath(path));
    return {};
}

QString GameVersions::lunarDirectory() {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/lunar"));
}

QString GameVersions::gameDirectory(const Config& config) {
    return gameDirectory(config, find(config.gameVersion));
}

QString GameVersions::gameDirectory(const Config& config, const Version& version) {
    // A folder of the player's own was chosen for 1.8.9. Newer versions would convert its worlds.
    if (version.classic())
        return config.useCustomMinecraftDir ? config.customMinecraftDir : FS::getMinecraftDirectory();
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/games"), version.id);
}
