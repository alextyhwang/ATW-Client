//
// Makes a version's first start as fast as the later ones. After a download and after a change of the mods, "atw-launch --prepare VERSION" runs
// the game's Java without the game and without a window: it loads the classes of a start on every core and keeps them (modern/start, ClassCache and
// Classic). Without it the first start does that on one core while the player waits, and the cache is lost when the game closes too early.
//

#ifndef ATW_LAUNCH_PREPARATION_H
#define ATW_LAUNCH_PREPARATION_H

#include <QString>

#include <functional>

#include "core/versions/gameversions.h"

class Config;

namespace Preparation {

// Whether the version is here and something changed since it was prepared. Reads names and dates of files only.
bool wanted(const GameVersions::Version& version);
// Starts it in a program of its own, if it is wanted. Several wait for each other.
void begin(const GameVersions::Version& version);
// What --prepare does. The launcher's own exit code.
int run(const Config& config);
// Before a start: when this version is being prepared right now, that is the work this start needs. Returns when it is done, or after a while.
// waits is called once if there is something to wait for.
void await(const GameVersions::Version& version, const std::function<void()>& waits = {});
// Ends one that runs, because its files are about to be replaced. It starts again by itself later.
void stop();
// The names of the classes a start needs, or an empty string. Without them only the order is missing.
QString list(const GameVersions::Version& version);

} // namespace Preparation

#endif // ATW_LAUNCH_PREPARATION_H
