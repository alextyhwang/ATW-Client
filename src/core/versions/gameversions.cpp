#include "gameversions.h"

#include <QDir>
#include <QFile>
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

// Only Modrinth's own files, by hash, and what came with the version itself. A list with anything else in it is not ours.
bool readSpeedMods(const QJsonArray& from, QVector<GameVersions::SpeedMod>& mods) {
    static const QRegularExpression name(QStringLiteral("^[^\\\\/:*?\"<>|]+\\.jar$")), hash(QStringLiteral("^[0-9a-f]{128}$"));
    for (const QJsonValue& value : from) {
        const QJsonObject each = value.toObject();
        GameVersions::SpeedMod mod{each["id"].toString(), each["name"].toString(), each["file"].toString(), each["url"].toString(),
                                   each["sha512"].toString().toLatin1(), qint64(each["size"].toDouble()), strings(each["needs"]), strings(each["without"])};
        if (mod.id.isEmpty() || mod.name.isEmpty() || !name.match(mod.file).hasMatch() || !(mod.url.startsWith(QLatin1String("https://cdn.modrinth.com/")) || mod.here())
                || !hash.match(QString::fromLatin1(mod.sha512)).hasMatch() || mod.size <= 0)
            return false;
        mods << mod;
    }
    return true;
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
    const QJsonObject catalog = QJsonDocument::fromJson(file.readAll()).object();
    // Only the small download has this: there 1.8.9 has to be downloaded like the others.
    versions.first().pin = catalog[QStringLiteral("classic")].toObject()[QStringLiteral("pin")].toString().toLatin1();
    for (const QJsonValue& value : catalog[QStringLiteral("versions")].toArray()) {
        const QJsonObject from = value.toObject();
        Version version;
        version.id = from["id"].toString();
        version.java = from["java"].toString();
        version.assetIndex = from["assetIndex"].toString();
        version.natives = from["natives"].toString();
        version.ui = from["ui"].toString();
        version.registry = from["registry"].toString();
        version.mainClass = from["mainClass"].toString();
        version.jvm = strings(from["jvm"]);
        version.classPath = strings(from["classPath"]);
        version.externalFiles = strings(from["externalFiles"]);
        version.mods = strings(from["mods"]);
        version.packFormat = from["packFormat"].toInt();
        version.pin = from["pin"].toString().toLatin1();
        version.vulkan = from["vulkan"].toBool();
        version.hudCaching = from["hudCaching"].toBool(true);
        QStringList paths = version.classPath + version.externalFiles + version.mods;
        paths << version.java << version.natives << version.ui;
        if (!readSpeedMods(from["speed"].toArray(), version.speed) || !name.match(version.id).hasMatch() || version.classic() || version.packFormat < 1 || version.pin.isEmpty() || version.mainClass.isEmpty()
                || version.classPath.isEmpty() || version.mods.isEmpty() || !std::all_of(paths.begin(), paths.end(), plainPath))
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

bool GameVersions::Version::bundled() const {
    return classic() && pin.isEmpty();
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

QString GameVersions::mark(const Version& version) {
    return FS::combinePaths(lunarDirectory(), QStringLiteral("atw-store/ready"), version.id);
}

bool GameVersions::installed(const Version& version) {
    if (version.bundled())
        return true;
    QFile file(mark(version));
    return file.open(QIODevice::ReadOnly) && file.readAll() == version.pin;
}

QString GameVersions::problem(const Version& version) {
    return installed(version) ? QString() : QStringLiteral("Minecraft %1 is not on this computer yet.").arg(version.id);
}

QString GameVersions::lunarDirectory() {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/lunar"));
}

QString GameVersions::menuDirectory(const Version& version) {
    return FS::combinePaths(lunarDirectory(), QStringLiteral("ui-atw"), version.ui);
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

QString GameVersions::modsDirectory(const Version& version) {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/games"), version.id, QStringLiteral("mods"));
}
