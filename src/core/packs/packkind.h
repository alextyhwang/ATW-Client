//
// What a resource pack is for, found from its files alone: how much of Minecraft's own textures it
// replaces, and what it adds for special cases (OptiFine's and MCPatcher's folders, custom item
// textures and the conditions they have, folders of other mods). It also picks the pictures that show
// the pack best. Only names are looked at, and a small sample of the rules inside.
//

#ifndef ATW_PACKKIND_H
#define ATW_PACKKIND_H

#include <QByteArray>
#include <QString>
#include <QVector>

#include <functional>

// A file of a pack. For one in a zip, also where it is in there.
struct PackFile {
    QByteArray name;
    quint16 flags = 0, method = 0;
    quint32 packed = 0, full = 0, crc = 0;
    qint64 offset = -1;
};

struct PackPicture {
    enum class Part : quint8 {
        Item,       // one of the items everybody knows, or another one of the pack
        Block,
        Special,    // for a special case: a renamed item, a custom one
        Sheet,      // anything else, in any shape: a mob, a painting
        Sky,
        Screen      // a page of the interface, or a sheet of letters
    };
    Part part = Part::Item;
    bool classic = false;       // has a name of 1.8.9
    PackFile file;
};

struct PackKind {
    QString words;              // "Blocks and items", "Skyblock items", "Sky"; empty if nothing is known
    bool overlay = false;       // made to lie on top of another pack
    QVector<PackPicture> pictures;      // the best first, more than are shown

    // files are all below assets/. read returns the contents of one of them, or nothing.
    static PackKind of(QVector<PackFile> files, int format, const std::function<QByteArray(const PackFile&)>& read);
};

#endif // ATW_PACKKIND_H
