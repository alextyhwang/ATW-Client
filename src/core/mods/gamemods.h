//
// The mods folder of a version other than 1.8.9, data/games/<version>/mods. Three kinds of jars
// lie there: ATW's own (modernlaunch.cpp puts them in), the speed mods this package picks for the
// version (atw-speed.json says which file is ours) and whatever the player added.
//
// atw-off.txt lists the jars switched off, one name per line. The game's Mods page and the
// launcher's Mods tab both write it, and nothing but a start renames files, because a running
// game holds them open: "X.jar" on the list becomes "X.jar.disabled", any other comes back.
//

#ifndef ATW_CORE_MODS_GAMEMODS_H
#define ATW_CORE_MODS_GAMEMODS_H

#include <QByteArray>
#include <QString>
#include <QStringList>
#include <QVector>

#include "core/versions/gameversions.h"

namespace Atw::Core::GameMods {

struct Entry {
    QString file;       // "sodium.jar", also while it is off
    QString name;
    bool on = true;
    bool speed = false; // one of ours
    bool present = true;    // false until the next start has downloaded it
    QString id;         // the mod's own Fabric id, empty when the file does not say

    bool operator==(const Entry& o) const { return file == o.file && name == o.name && on == o.on && speed == o.speed && present == o.present && id == o.id; }
};

struct Plan {
    QVector<GameVersions::SpeedMod> missing;    // to download before the start
    QStringList notes;                          // for the log
};

// Ours first, then by name. ATW's own mods are not in it.
QVector<Entry> list(const GameVersions::Version& version, const QString& folder);
bool setEnabled(const GameVersions::Version& version, const QString& folder, const QString& file, bool on);

// What a jar says about itself, on or off; empty when it says nothing or is not there.
QString description(const QString& folder, const QString& file);

// What a start does first: renames what was switched, takes out speed mods this package no longer
// picks and says what is missing. A copy the player added counts and replaces ours.
Plan prepare(const GameVersions::Version& version, const QString& folder);
// Puts a downloaded file in, checked by its hash, in place of our older one.
bool install(const GameVersions::SpeedMod& mod, const QByteArray& jar, const QString& folder, QString* error);
// The last step: one of our mods that needs another that is not there would stop the game, so it
// stays off for this start. So does one of two that cannot run beside each other: with ownRenderer the mod that draws the
// game itself (SpeedMod::without) goes first, otherwise the others do. A mod the player added always goes first.
// Returns lines for the log.
QStringList holdBack(const GameVersions::Version& version, const QString& folder, bool ownRenderer = false);
// Whether every copy of a mod that is there and on says about itself ("atw:beside" under "custom") that it runs beside another one after
// all. Our own build of Pure Metal does so for Iris (scripts/mac/iris-on-metal).
bool besideInstead(const QString& folder, const QString& id, const QString& other);
// The mod that draws the game itself, if this version has one, it is not switched off and the player added nothing it cannot
// run beside. Null otherwise. It may still have to be downloaded; ready says that it is there and on.
const GameVersions::SpeedMod* rendererOf(const GameVersions::Version& version, const QString& folder, bool ready = false);

} // namespace Atw::Core::GameMods

#endif // ATW_CORE_MODS_GAMEMODS_H
