//
// Java can keep the classes of a start in one file, already read and checked, and map it into the next one. The file
// is made after the game has closed, by a program of its own (modern/start, Archive), because making it inside
// the game would slow that start down. It belongs to one version and its class cache.
//

#ifndef ATW_LAUNCH_CLASSARCHIVE_H
#define ATW_LAUNCH_CLASSARCHIVE_H

#include <QString>
#include <QStringList>

#include "core/versions/gameversions.h"

namespace ClassArchive {
// Files of one version, in the class cache's folder:
//   classes.jsa  the archive          key.txt   the class cache it was made from
//   list.txt     what Java loaded     jars.txt  where the game's own loader looks, both from the last start without it
//   want.txt     the game asks for a new one: that key, and the class cache's folder
//   new.jsa      just made, with new.txt; the next start takes it, because a running game holds the old one open
QString folder(const GameVersions::Version& version);

// For Java's command line: use the archive, or collect what is needed to make one.
QStringList arguments(const GameVersions::Version& version);

// After the game: makes the archive in the background if the game asked for one.
void makeLater(const GameVersions::Version& version);

// atw-launch --archive VERSION. No window.
int run(int argc, char* argv[]);
}

#endif //ATW_LAUNCH_CLASSARCHIVE_H
