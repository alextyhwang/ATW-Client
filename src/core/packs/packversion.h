//
// Which Minecraft versions a resource pack is made for, from its pack_format.
// To support another game version, add it to gameVersions() and pass it along.
//

#ifndef ATW_PACKVERSION_H
#define ATW_PACKVERSION_H

#include <QString>
#include <QVector>

namespace PackVersion {

// A game version this client can start, and the pack_format it reads.
struct Game {
    QString name;
    int format;
};

const QVector<Game>& gameVersions();
// The version ATW Client starts today.
const Game& current();

// "1.6 - 1.8.9", "1.20.2" or "1.16.2 or newer". Empty for an unknown format.
QString describe(int minFormat, int maxFormat);

} // namespace PackVersion

#endif // ATW_PACKVERSION_H
