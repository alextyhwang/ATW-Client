//
// Mods tab: every mod of the chosen version in one list, ATW's own first, then others that give the player something, then
// the player's own, and the ones that only make the game faster behind one line. A click on a mod tells what it does.
//

#ifndef LUNAR_CLIENT_QT_MODSPAGE_H
#define LUNAR_CLIENT_QT_MODSPAGE_H

#include "configurationpage.h"
#include "core/mods/weavemods.h"
#include "gui/mods/modlist.h"

class AgentsModel;
class AgentsView;
class ModAbout;
class ModsModel;
class ModsView;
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
    QWidget* createMain();
    // Removing mods, and Java agents. For 1.8.9 only.
    QWidget* createOthers();
    bool classic() const;
    QString fabricFolder() const;
    QVector<ModList::Entry> entries(const QList<Mod>& weave) const;
    void turn(const QString& key, bool on);
    void showAbout(const QString& key);
    void showList();
    void showOthers(bool others);
    void addMods(const QStringList& files);
    void refresh();
    // What went wrong last; nothing falls back to the mods the game misses.
    void setProblem(const QString& text);

    QWidget* mainView;
    QWidget* othersView;
    ModAbout* aboutView;
    ModList* list;
    QLabel* hint;
    QPushButton* manage;
    QPushButton* folder;
    QPushButton* back;
    QLabel* notice;
    QString missing;
    QFileSystemWatcher* fabricWatcher;

    ModsModel* modsModel;
    ModsView* mods;
    AgentsModel* agentsModel;
    AgentsView* agents;
};

#endif //LUNAR_CLIENT_QT_MODSPAGE_H
