//
// Which Minecraft versions a resource pack is made for, from its pack_format.
// The versions themselves are in core/versions/gameversions.h.
//

#ifndef ATW_PACKVERSION_H
#define ATW_PACKVERSION_H

#include <QString>

namespace PackVersion {

// A game version this client can start, and the pack_format it reads.
struct Game {
    QString name;
    int format;
};

// The version the packs are chosen for: the one picked in the launcher, or the one that is running.
const Game& current();
void setCurrent(const QString& version);
// 1.8.9 names packs by file name alone and knows one format; newer games write "file/" and read a range.
bool classic();

// "1.6 - 1.8.9", "1.20.2" or "1.16.2 or newer". Empty for an unknown format.
QString describe(int minFormat, int maxFormat);

} // namespace PackVersion

#endif // ATW_PACKVERSION_H
