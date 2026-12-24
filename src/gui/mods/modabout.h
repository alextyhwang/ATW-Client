//
// What one mod does, in place of the list on the Mods tab: icon, name, line and the words the game shows too.
//

#ifndef ATW_GUI_MODS_MODABOUT_H
#define ATW_GUI_MODS_MODABOUT_H

#include <QWidget>

#include "core/mods/modtexts.h"

class QLabel;
class QPushButton;
class QScrollArea;

class ModAbout : public QWidget {
    Q_OBJECT
public:
    explicit ModAbout(QWidget* parent = nullptr);

    // What only a mod of the player's has: it can be taken out again, and a Java agent gets a line of its own to start with.
    struct Own {
        bool removable = false, agent = false;
        QString option = {};
    };
    void show(const QPixmap& icon, const ModTexts::Text& text, const Own& own);

signals:
    void closed();
    void removed();
    void optionChanged(const QString& option);

private:
    QLabel* icon;
    QLabel* name;
    QLabel* line;
    QPushButton* back;
    QPushButton* remove;
    QScrollArea* scroll;
};

#endif // ATW_GUI_MODS_MODABOUT_H
