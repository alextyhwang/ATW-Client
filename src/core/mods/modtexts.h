//
// What each mod does, in plain words: one line for a list and the long version. The words are in res/mod-texts.json,
// which the game's Mods page reads too (ModAbout in weave-mods/atw-rebrand).
//

#ifndef ATW_CORE_MODS_MODTEXTS_H
#define ATW_CORE_MODS_MODTEXTS_H

#include <QList>
#include <QString>
#include <QStringList>

namespace ModTexts {

struct Part {
    QString head, text;     // the first has no head
};

struct Text {
    QString name, line;     // both empty when there are no words for this mod
    QList<Part> parts;
    QString picture;        // a file that is there, or empty
};

enum class Group { Atw, Fabric, Agents };

// Where the launcher lists a mod: ours, others that give the player something to see or use, and those that only make the game
// faster or that other mods need. "group" in the file says it.
enum class Shelf { Atw, Extra, Speed, None };
Shelf shelf(Group group, const QString& id);
// Our mods of this client, by name.
QStringList ours(bool classic);

// Our own mods differ between 1.8.9 (classic) and the newer versions.
Text find(Group group, const QString& id, bool classic);

// The icon that stands for one of the Java agents we ship.
QString agentIcon(const QString& id);

// The pictures, branding/mods, also for the game (-Datw.mods). Empty when the package has none.
QString pictures();

} // namespace ModTexts

#endif // ATW_CORE_MODS_MODTEXTS_H
