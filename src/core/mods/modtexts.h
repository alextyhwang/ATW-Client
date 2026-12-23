//
// What each mod does, in plain words: one line for a list and the long version. The words are in res/mod-texts.json,
// which the game's Mods page reads too (ModAbout in weave-mods/atw-rebrand).
//

#ifndef ATW_CORE_MODS_MODTEXTS_H
#define ATW_CORE_MODS_MODTEXTS_H

#include <QList>
#include <QString>

namespace ModTexts {

struct Part {
    QString head, text;
};

struct Picture {
    QString file, words;    // a file that is there
};

struct Text {
    QString name, line;     // both empty when there are no words for this mod
    QList<Part> parts;
    QList<Picture> pictures;
};

enum class Group { Atw, Fabric };

// Our own mods differ between 1.8.9 (classic) and the newer versions.
Text find(Group group, const QString& id, bool classic);

// The pictures, branding/mods, also for the game (-Datw.mods). Empty when the package has none.
QString pictures();

} // namespace ModTexts

#endif // ATW_CORE_MODS_MODTEXTS_H
