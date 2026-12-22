//
// Mods tab: a switch for each optional ATW mod. The mods the game needs always
// load and are not listed. Everything else in use sits behind Manage.
//

#ifndef LUNAR_CLIENT_QT_MODSPAGE_H
#define LUNAR_CLIENT_QT_MODSPAGE_H

#include "configurationpage.h"

class AgentsModel;
class AgentsView;
class ModsModel;
class ModsView;
class QCheckBox;
class QLabel;
class QPushButton;

class ModsPage : public ConfigurationPage {
    Q_OBJECT
public:
    explicit ModsPage(Config& config, QWidget* parent = nullptr);

    QString title() override;
    QString description() override;
    QIcon icon() override;

    void apply() override;
    void load() override;

protected:
    void dragEnterEvent(QDragEnterEvent* event) override;
    void dropEvent(QDropEvent* event) override;
    void hideEvent(QHideEvent* event) override;

private:
    struct Row {
        QString id;
        QString about;
        QLabel* line;
        QCheckBox* toggle;
    };

    QWidget* createMain();
    QWidget* createOthers();
    void showOthers(bool others);
    void addMods(const QStringList& files);
    void refresh();
    // What went wrong last; nothing falls back to the mods the game misses.
    void setProblem(const QString& text);

    QWidget* mainView;
    QWidget* othersView;
    QList<Row> rows;
    QLabel* hint;
    QLabel* othersCount;
    QPushButton* manage;
    QPushButton* back;
    QLabel* notice;
    QString missing;

    ModsModel* modsModel;
    ModsView* mods;
    AgentsModel* agentsModel;
    AgentsView* agents;
};

#endif //LUNAR_CLIENT_QT_MODSPAGE_H
