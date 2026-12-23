//
// What one mod does, in place of the list on the Mods tab: picture, name, line and the words the game shows too.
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

    void show(const QPixmap& icon, const ModTexts::Text& text, const QString& state);

signals:
    void closed();

private:
    QLabel* icon;
    QLabel* name;
    QLabel* line;
    QPushButton* back;
    QScrollArea* scroll;
};

#endif // ATW_GUI_MODS_MODABOUT_H
