//
// The list on the Mods tab: one low row for each mod, with its icon, its name, a line and its switch. A dot marks the ones
// only ATW Client has. What the game needs, or only gets faster by, is behind one line, closed until somebody wants to see it.
//

#ifndef ATW_GUI_MODS_MODLIST_H
#define ATW_GUI_MODS_MODLIST_H

#include <QAbstractButton>
#include <QPixmap>
#include <QVector>
#include <QWidget>

#include "core/mods/modtexts.h"
#include "gui/style/motion.h"

class ModFold;
class ModRow;
class Passage;
class QScrollArea;
class QVBoxLayout;

class ModList : public QWidget {
    Q_OBJECT
public:
    enum class Shelf { Main, Yours, Speed };

    struct Entry {
        Shelf shelf;
        QString key;            // the id of ours, the file of the others
        QString name, line;
        QPixmap icon;
        bool on = true;
        QString instead = {};   // in place of a switch: why there is none
        QString hint = {};
        bool usable = true;     // the switch does something
        bool ours = false;      // no other client has it
        QString word = {};      // its id in res/search-words.json
        QString also = {};      // the other word a search found it by

        bool same(const Entry& o) const { return shelf == o.shelf && key == o.key && instead.isEmpty() == o.instead.isEmpty(); }
    };

    explicit ModList(QWidget* parent = nullptr);

    // In this order, by shelf. Rows that are there already only change what they show.
    void show(const QVector<Entry>& entries);
    void setOpen(bool open);

    // The picture of a mod we have one of, else the one for others.
    static QPixmap icon(const QString& id);

signals:
    // A click on a row, and one on its switch.
    void opened(const QString& key);
    void switched(const QString& key, bool on);
    // The line in front of the fast ones was pressed.
    void folded(bool open);

private:
    void fold(bool open);

    QVector<Entry> entries;
    QVector<ModRow*> rows;
    QScrollArea* scroll;
    Passage* change;
    ModFold* line = nullptr;
    QWidget* fast = nullptr;    // what is behind the line
    Motion slide;               // the list, up to what has opened
    bool open = false;
};

#endif // ATW_GUI_MODS_MODLIST_H
