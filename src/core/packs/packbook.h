//
// What a list of resource packs shows: the packs in use, those for this game version and
// the rest, with every word in it. The launcher's Packs tab draws these rows itself; the
// game's Packs page gets the same rows from PackService.
//

#ifndef ATW_PACKBOOK_H
#define ATW_PACKBOOK_H

#include <QVector>

#include "packscanner.h"
#include "packselection.h"

// A piece of a name in one color. Minecraft's color codes are already worked in; its code for bold counts for nothing, because every name is bold.
struct PackSpan {
    QString text;
    int color = -1;             // -1: whatever the row uses
};

struct PackRow {
    enum class Kind { Header, Hint, Pack };
    enum class Button { None, Use, Up, Down, Remove, Low, Medium, High };

    Kind kind = Kind::Pack;
    QString text;               // header or hint; otherwise the name with color codes
    QString version;
    QString what;               // what the pack is for
    QString note;               // where it is, or what is wrong with it
    QString description;
    QString tip;
    QString warning;            // what may go wrong with a pack for another version
    FoundPack pack;
    QString installedName;      // file name in the game's folder, when it is there
    bool warn = false;          // not made for this game version
    bool usable = false;
    bool active = false;
    bool first = false;
    bool last = false;
    bool alone = false;         // only one of these can be in use, so there is no order
    bool shader = false;        // one of our looks, as a card with its picture
    int level = -1;             // Low, Medium or High of the look in use
    bool levels = false;        // it has these three

    // "Off" has no name to take away.
    bool removable() const { return active && !(alone && installedName.isEmpty()); }

    QString key() const { return active ? installedName : pack.info.path; }
};

namespace PackText {
QVector<PackSpan> spans(const QString& text);
}

class PackBook {
public:
    // Icons are read in one size, so that the launcher and the game share data/cache/packs.bin.
    static constexpr int kIconPixels = 72;
    // The first time packs are looked for, those found in this time appear together, in their order; later each as it is found.
    static constexpr int kTogetherMs = 3000;

    PackCatalog catalog;
    PackSelection::Choice choice;
    QString gameDir;
    bool scanned = false;       // until then a chosen pack may just not have been found yet

    QVector<PackRow> rows(const QString& search) const;
    QString searchHint() const;
    // 1.8.9 looks at pack_format alone, newer versions at the whole range. A pack that does not
    // fit leaves the game's list unless it is also named as knowingly incompatible.
    static bool compatible(const PackInfo& pack);
    // A pack that was just put into the game's folder.
    void addInstalled(const PackInfo& pack, const QString& name);

    // The packs in use that lie on top of others by what they are.
    QStringList overlays() const;

    // Changes to the list. The newest pack goes on top, but below the overlays that are there; up is 1 or -1.
    static void use(PackSelection::Choice& choice, const QString& name, bool compatible, const QStringList& overlays = {});
    void use(const PackInfo& pack, const QString& name, PackSelection::Choice& choice) const;
    static void remove(PackSelection::Choice& choice, const QString& name);
    static void move(PackSelection::Choice& choice, const QString& name, int up);

private:
    PackRow rowFor(const PackCatalog::Entry& entry) const;
    const PackCatalog::Entry* entryOf(const QString& name) const;
};

#endif // ATW_PACKBOOK_H
