//
// Which packs the game uses, and in what order.
//
// Minecraft 1.8.9 keeps the list in options.txt. Lunar's optionsLC.txt wins for most
// options because Lunar replaces the text after "name:" while Minecraft reads the file,
// but Minecraft takes the pack lists from the whole line, so there options.txt wins.
// Newer Lunar versions do read them from optionsLC.txt; both files get the same list.
//

#ifndef ATW_PACKSELECTION_H
#define ATW_PACKSELECTION_H

#include <QString>
#include <QStringList>

#include "packreader.h"

namespace PackSelection {

struct Choice {
    bool made = false;          // the game or the launcher has saved a list before
    QStringList packs;          // file names; the last one is on top, as in options.txt
    QStringList incompatible;   // chosen although made for another version

    bool operator==(const Choice& other) const { return packs == other.packs && incompatible == other.incompatible; }
};

Choice read(const QString& gameDir);
// Changes only the two pack lists; every other byte of both files stays.
bool write(const QString& gameDir, const Choice& choice, QString* error = nullptr);

// The game saves its options when it closes, so nothing may be written while it runs.
bool gameRunning(const QString& packageRoot);
// The Skin tab's own Java, which is not the game. 0 for none.
void setHelper(qint64 pid);

// Puts a pack into the game's resourcepacks folder and returns its file name there.
// It is hard-linked: instant, no extra space, and removing the link leaves the original
// alone. On another drive, where links are impossible, it is copied.
QString install(const PackInfo& pack, const QString& gameDir, QString* error = nullptr);
// The same for a file or folder the player chose or dropped, which may be anything. pack gets what was read.
QString installFile(const QString& path, const QString& gameDir, int iconPixels, PackInfo& pack, QString* error = nullptr);

// A client that has never saved a list starts with ATW's Pack, if the package has it.
void applyDefault(const QString& gameDir);

} // namespace PackSelection

#endif // ATW_PACKSELECTION_H
