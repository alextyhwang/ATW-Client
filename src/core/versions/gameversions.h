//
// The Minecraft versions this package can start.
//
// 1.8.9 is the client's own version: pinned Lunar files in data/home, Weave and the Weave
// mods. It never appears in the catalog and nothing here changes how it starts.
// The package only describes every other version, in versions/catalog.json, written by scripts/versions/package.py.
// VersionStore downloads them: current Lunar files in data/lunar, its own Java, and a game folder of its own
// under data/games, so options, worlds and resource packs of two versions never mix.
//

#ifndef ATW_CORE_VERSIONS_GAMEVERSIONS_H
#define ATW_CORE_VERSIONS_GAMEVERSIONS_H

#include <QByteArray>
#include <QString>
#include <QStringList>
#include <QVector>

class Config;

namespace GameVersions {

// A mod that makes a version faster. The package only names it; the launcher downloads it (speedmods.h).
struct SpeedMod {
    QString id;                 // the mod's own Fabric id
    QString name, file, url;
    QByteArray sha512;          // in hex
    qint64 size = 0;
    QStringList needs;          // ids of other speed mods it cannot start without
    QStringList without;        // ids of mods it cannot run beside: it draws the game itself (GameMods::holdBack)

    // A build of our own, which comes with the version instead of from Modrinth: url is its place in the package.
    bool here() const { return url == QLatin1String("versions/mods/") + file; }
};

struct Version {
    QString id;                 // "26.4.1"
    QString java;               // folder in the package, such as runtime/java-25
    QString assetIndex;
    QString natives;            // folder under data/lunar/offline/multiver/natives
    QString ui;                 // folder under data/lunar/ui-atw: Lunar's menu page with our menus linked in
    QString registry;           // the class that holds Lunar's services, by which our menus reach its mods
    QString mainClass;
    QStringList jvm, classPath, externalFiles;
    QStringList mods;           // files in versions/mods, put into the game's mods folder
    QVector<SpeedMod> speed;    // on by default
    int packFormat = 1;
    QByteArray pin;             // changes with any file the version needs
    bool vulkan = false;        // the game's own Vulkan renderer is its default
    bool hudCaching = true;     // false where Lunar's own HUD caching hides the hotbar

    bool classic() const;
    bool bundled() const;   // came with the package, so there is nothing to download
};

extern const char* const kClassic;      // "1.8.9"

// Newest first. Always has 1.8.9.
const QVector<Version>& all();
// 1.8.9 for a name this package does not have.
const Version& find(const QString& id);
// Whether everything it needs is on this computer. 1.8.9 always is.
bool installed(const Version& version);
// The file that says so. The installer (versioninstaller.h) writes it last, with the version's pin in it.
QString mark(const Version& version);
// Why the version cannot start, for the player, or an empty string.
QString problem(const Version& version);

QString lunarDirectory();
// Lunar's menu page as the version uses it.
QString menuDirectory(const Version& version);
// Where the version keeps options, worlds and resource packs.
QString gameDirectory(const Config& config);
QString gameDirectory(const Config& config, const Version& version);
// Where a version other than 1.8.9 has its mods.
QString modsDirectory(const Version& version);

} // namespace GameVersions

#endif // ATW_CORE_VERSIONS_GAMEVERSIONS_H
