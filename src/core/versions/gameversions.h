//
// The Minecraft versions this package can start.
//
// 1.8.9 is the client's own version: pinned Lunar files in data/home, Weave and the Weave
// mods. It never appears in the catalog and nothing here changes how it starts.
// Every other version comes from versions/catalog.json, written by scripts/versions/package.py:
// current Lunar files in data/lunar, its own Java, and a game folder of its own under
// data/games, so options, worlds and resource packs of two versions never mix.
//

#ifndef ATW_CORE_VERSIONS_GAMEVERSIONS_H
#define ATW_CORE_VERSIONS_GAMEVERSIONS_H

#include <QString>
#include <QStringList>
#include <QVector>

class Config;

namespace GameVersions {

struct Version {
    QString id;                 // "26.4.1"
    QString java;               // folder in the package, such as runtime/java-25
    QString assetIndex;
    QString natives;            // folder under data/lunar/offline/multiver/natives
    QString ui;                 // folder under data/lunar/ui
    QString mainClass;
    QStringList jvm, classPath, externalFiles;
    QStringList mods;           // files in versions/mods, put into the game's mods folder
    int packFormat = 1;
    bool vulkan = false;        // the game's own Vulkan renderer is its default
    bool hudCaching = true;     // false where Lunar's own HUD caching hides the hotbar

    bool classic() const;
    // The ATW mod exists for this version; without it Lunar starts with its own menus.
    bool hasMods() const { return classic() || !mods.isEmpty(); }
};

extern const char* const kClassic;      // "1.8.9"

// Newest first. Always has 1.8.9.
const QVector<Version>& all();
// 1.8.9 for a name this package does not have.
const Version& find(const QString& id);
// What is missing on disk, or an empty string when the version can start.
QString problem(const Version& version);

QString lunarDirectory();
// Where the version keeps options, worlds and resource packs.
QString gameDirectory(const Config& config);
QString gameDirectory(const Config& config, const Version& version);

} // namespace GameVersions

#endif // ATW_CORE_VERSIONS_GAMEVERSIONS_H
