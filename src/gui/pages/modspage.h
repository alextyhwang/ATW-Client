//
// Mods tab: every mod of the chosen version in one list, Java agents too: first what gives the player something, then what
// they added, and what the game needs or gets faster by behind one line. A click on a mod tells what it does.
//

#ifndef LUNAR_CLIENT_QT_MODSPAGE_H
#define LUNAR_CLIENT_QT_MODSPAGE_H

#include "configurationpage.h"
#include "core/mods/weavemods.h"
#include "gui/mods/modlist.h"

class ModAbout;
class QFileSystemWatcher;
class QLabel;
class QLineEdit;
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
    bool classic() const;
    QString fabricFolder() const;
    QVector<ModList::Entry> entries(const QList<Mod>& weave) const;
    void turn(const QString& key, bool on);
    void showAbout(const QString& key);
    void showList();
    // Weave mods and Java agents, whichever each file is. For 1.8.9 only.
    void addFiles(const QStringList& files);
    void remove();
    // The Java agent with this key, or null.
    Agent* agentOf(const QString& key);
    void refresh();
    // Those that fit what is typed, the best first and without shelves.
    QVector<ModList::Entry> found(const QVector<ModList::Entry>& all) const;
    // What went wrong last; nothing falls back to the mods the game misses.
    void setProblem(const QString& text);

    QWidget* mainView;
    ModAbout* aboutView;
    ModList* list;
    QString about;              // the mod whose page is open
    QLineEdit* search;
    QPushButton* add;
    QPushButton* folder;
    QLabel* notice;
    QString missing;
    QFileSystemWatcher* fabricWatcher;
};

#endif //LUNAR_CLIENT_QT_MODSPAGE_H
