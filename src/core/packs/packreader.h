//
// Reads what the Packs tab shows about one resource pack: pack.mcmeta, a small icon, a
// fingerprint and what it is for (packkind.h). Of a zip it opens only the directory at the end,
// those two entries and a few rules, with a limit on every size, so a damaged or huge file
// costs no more than a normal one.
//

#ifndef ATW_PACKREADER_H
#define ATW_PACKREADER_H

#include <QByteArray>
#include <QString>
#include <QVector>

#include "packkind.h"

struct PackInfo {
    enum class State : quint8 {
        NotAPack,   // some other zip or folder
        Damaged,    // pack.mcmeta cannot be read; the game leaves it out too
        Ready
    };

    QString path;
    bool folder = false;
    qint64 size = 0;            // with modified: when to read the pack again
    qint64 modified = 0;

    State state = State::NotAPack;
    int format = 0;             // pack_format, the only number 1.8.9 knows; 0 if missing
    int minFormat = 0;          // full range for newer games
    int maxFormat = 0;
    bool listed = false;        // the 1.8 game lists it (it needs pack_format and description)
    QString description;        // may contain color codes
    QByteArray icon;            // PNG no larger than the size asked for; empty without pack.png
    QByteArray identity;        // equal for copies of the same pack
    PackFile iconFile;
    PackKind kind;

    QString fileName() const;
    bool fits(int gameFormat) const { return minFormat > 0 && minFormat <= gameFormat && gameFormat <= maxFormat; }
};

// What a pack looks like: a few of its own pictures, small, as PNG. Those of items and blocks are square.
struct PackLook {
    static constexpr int kItems = 5, kSpecial = 18, kBlocks = 5;

    QByteArray icon;            // larger than PackInfo's
    QVector<QByteArray> items, blocks;  // up to kSpecial items where they are what the pack is for
    QByteArray wide;            // a sky or a page of the interface, when there are no items and blocks
};

namespace PackReader {
// Fills size and modified. For a folder they come from pack.mcmeta and pack.png.
// False if it is not a zip file or a folder with a pack.mcmeta.
bool stat(PackInfo& pack);
// Reads the pack at pack.path; stat() must have run. iconPixels is the display size.
void read(PackInfo& pack, int iconPixels);
// Opens the pictures that were chosen when the pack was read, and only those. classic: 1.8.9, whose files have other names.
PackLook look(const PackInfo& pack, bool classic);
// Bytes on the disk. A folder is counted with everything in it, which can take a second.
qint64 size(const PackInfo& pack);
}

namespace PackText {
// The player's name for a pack: no ".zip", no "!  " used to sort it first. Color codes stay.
QString displayName(const QString& fileName);
// Without color codes.
QString plain(const QString& text);
}

#endif // ATW_PACKREADER_H
