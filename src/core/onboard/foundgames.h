//
// What the player already has: Minecraft, Lunar, Badlion and other launchers on this computer. It only looks: nothing in
// those folders is changed, and files with sign-ins are never opened. Nothing of it leaves the computer.
//

#ifndef ATW_CORE_ONBOARD_FOUNDGAMES_H
#define ATW_CORE_ONBOARD_FOUNDGAMES_H

#include <QByteArray>
#include <QDateTime>
#include <QString>
#include <QStringList>
#include <QVector>

namespace FoundGames {

enum class Kind { Minecraft, Lunar, Badlion, Other };

// A folder with an options.txt.
struct Game {
    Kind kind = Kind::Minecraft;
    QString name;               // "Minecraft", "Lunar", "Prism"
    QString folder;
    QString version;            // "1.8.9", or "1.8" where only that much is known; empty if unknown
    int dataVersion = 0;        // the "version:" of options.txt, 0 before 1.9
    QDateTime played;           // when the game last saved its options
};

struct World {
    QString folder, name;       // name is that of the folder
    int dataVersion = 0;        // 0 before 1.9
    qint64 bytes = 0;
    QDateTime played;
};

struct Found {
    QVector<Game> games;        // the last played first, modpacks of other launchers at the end
    QVector<Kind> kinds;        // which launchers there are, in the order of Kind. Lunar and Badlion often play in Minecraft's folder
                                // and have none of their own; what is in it is there once.
    QString lunarSettings;      // Lunar's settings/game, when it has profiles
    QStringList lunarProfiles;  // folders in it, the active one first
    int servers = 0;            // different addresses in all server lists
    int packs = 0;              // zip files and folders that are packs, each name once
    QVector<World> worlds;      // the last played first
    qint64 worldBytes = 0;
    QString lastVersion;        // what was played last, as exact as it is known

    bool anything() const { return !games.isEmpty() || !lunarProfiles.isEmpty(); }
};

// Reads a few hundred small files at most, and that not on the window's thread. World::bytes stay 0 until measure().
Found search();
// How large the worlds are, which can take long.
void measure(Found& found);

// "1.21.11" for 4671, "1.8.9" for 0. Of a number in between, the release before it. Empty for one newer than all known.
QString versionOf(int dataVersion);
int dataVersionOf(const QString& version);      // 0 for 1.8.9 and for unknown ones
bool knownVersion(const QString& version);

} // namespace FoundGames

#endif // ATW_CORE_ONBOARD_FOUNDGAMES_H
