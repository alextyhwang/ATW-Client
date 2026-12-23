//
// Mods tab: a switch for each optional ATW mod. The mods the game needs always
// load and are not listed. Everything else in use sits behind Manage.
//

#ifndef LUNAR_CLIENT_QT_MODSPAGE_H
#define LUNAR_CLIENT_QT_MODSPAGE_H

#include "configurationpage.h"
#include "core/mods/modtexts.h"

class AgentsModel;
class AgentsView;
class GameModsModel;
class ModAbout;
class ModsModel;
class ModsView;
class QCheckBox;
class QFileSystemWatcher;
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
    void showEvent(QShowEvent* event) override;

private:
    struct Row {
        QString id;
        QString about;
        QLabel* line;
        QCheckBox* toggle;
    };

    QWidget* createMain();
    QWidget* createOthers();
    // Versions other than 1.8.9: one ATW mod holds all of them, so this only tells what works.
    QWidget* createModern();
    // Their Fabric mods: the speed mods ATW picks and whatever the player added.
    QWidget* createFabric();
    void showFabric(bool fabric);
    void refreshFabric();
    QString fabricFolder() const;
    void showModern();
    // What one mod does, in place of the list it was clicked in.
    void showAbout(const QPixmap& icon, const ModTexts::Text& text, const QString& state, QWidget* from);
    void showOthers(bool others);
    void addMods(const QStringList& files);
    void refresh();
    // What went wrong last; nothing falls back to the mods the game misses.
    void setProblem(const QString& text);

    QWidget* mainView;
    QWidget* othersView;
    QWidget* modernView;
    QWidget* fabricView;
    QLabel* fabricHeading;
    QLabel* fabricCount;
    QPushButton* fabricManage;
    QPushButton* fabricBack;
    GameModsModel* fabricModel;
    QFileSystemWatcher* fabricWatcher;
    QLabel* modernHeading;
    QList<QLabel*> modernStates;
    QStringList modernWords;
    ModAbout* aboutView;
    QWidget* behind = nullptr;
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
