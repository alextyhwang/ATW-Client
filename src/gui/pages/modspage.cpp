#include "modspage.h"

#include "core/mods/gamemods.h"
#include "core/mods/modtexts.h"
#include "core/mods/weavemods.h"
#include "gui/agents/agentsmodel.h"
#include "gui/agents/agentsview.h"
#include "gui/mods/modabout.h"
#include "gui/mods/modlist.h"
#include "gui/mods/modsmodel.h"
#include "gui/mods/modsview.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/widgetutils.h"
#include "core/versions/gameversions.h"
#include "util/fs.h"

#include <QDesktopServices>
#include <QDir>
#include <QDragEnterEvent>
#include <QFileDialog>
#include <QFileSystemWatcher>
#include <QItemSelectionModel>
#include <QLabel>
#include <QMimeData>
#include <QPushButton>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>

#include <algorithm>

using namespace Atw::Core;

namespace {
QLabel* text(const QString& words, const char* style) {
    QLabel* label = new QLabel(words);
    label->setObjectName(QLatin1String(style));
    return label;
}

QString count(int number, const QString& one) {
    return number == 1 ? QStringLiteral("1 ") + one : QStringLiteral("%1 %2s").arg(number).arg(one);
}

QStringList jars(const QMimeData* data) {
    QStringList files;
    for (const QUrl& url : data->urls()) {
        if (url.toLocalFile().endsWith(QStringLiteral(".jar"), Qt::CaseInsensitive))
            files.append(url.toLocalFile());
    }
    return files;
}

// Keeps buttons that act on a selected row off until there is one.
void enableWithSelection(QAbstractItemView* view, const QList<QPushButton*>& buttons) {
    auto update = [view, buttons]() {
        for (QPushButton* button : buttons)
            button->setEnabled(view->selectionModel()->hasSelection());
    };
    QObject::connect(view->selectionModel(), &QItemSelectionModel::selectionChanged, view, update);
    QObject::connect(view->model(), &QAbstractItemModel::modelReset, view, update);
    update();
}
}

ModsPage::ModsPage(Config& config, QWidget* parent) : ConfigurationPage(config, parent) {
    notice = text(QString(), "modNotice");
    notice->setWordWrap(true);
    notice->hide();

    QVBoxLayout* layout = new QVBoxLayout(this);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(8);
    layout->addWidget(mainView = createMain(), 1);
    layout->addWidget(othersView = createOthers(), 1);
    layout->addWidget(aboutView = new ModAbout(), 1);
    layout->addWidget(notice);
    othersView->hide();
    aboutView->hide();
    connect(aboutView, &ModAbout::closed, this, [this]() {
        aboutView->hide();
        mainView->show();
    });
    setAcceptDrops(true);

    // Follow changes made in the folder itself, once a copy has settled.
    QDir().mkpath(FS::getWeaveModsDirectory());
    QTimer* settle = new QTimer(this);
    settle->setSingleShot(true);
    settle->setInterval(300);
    connect(settle, &QTimer::timeout, this, &ModsPage::refresh);
    QFileSystemWatcher* watcher = new QFileSystemWatcher({FS::getWeaveModsDirectory()}, this);
    connect(watcher, &QFileSystemWatcher::directoryChanged, settle, qOverload<>(&QTimer::start));
    // The game's Mods page writes its list there while this window is open.
    QTimer* fabricSettle = new QTimer(this);
    fabricSettle->setSingleShot(true);
    fabricSettle->setInterval(300);
    connect(fabricSettle, &QTimer::timeout, this, &ModsPage::refresh);
    fabricWatcher = new QFileSystemWatcher(this);
    connect(fabricWatcher, &QFileSystemWatcher::directoryChanged, fabricSettle, qOverload<>(&QTimer::start));
    connect(fabricWatcher, &QFileSystemWatcher::fileChanged, fabricSettle, qOverload<>(&QTimer::start));
}

QWidget* ModsPage::createMain() {
    QWidget* view = new QWidget();
    list = new ModList();
    list->setMinimumHeight(150);
    list->setOpen(config.showSpeedMods);
    connect(list, &ModList::opened, this, &ModsPage::showAbout);
    connect(list, &ModList::switched, this, &ModsPage::turn);
    connect(list, &ModList::folded, this, [this](bool open) {
        config.showSpeedMods = open;
        config.save();
    });

    manage = new QPushButton(QStringLiteral("Manage"));
    manage->setCursor(Qt::PointingHandCursor);
    manage->setAccessibleName(QStringLiteral("Manage other mods and agents"));
    connect(manage, &QPushButton::clicked, this, [this]() { showOthers(true); });
    folder = new QPushButton(QStringLiteral("Open Folder"));
    folder->setCursor(Qt::PointingHandCursor);
    folder->setToolTip(QStringLiteral("Fabric mods you put there load with this version"));
    connect(folder, &QPushButton::clicked, this, [this]() {
        QDir().mkpath(fabricFolder());
        QDesktopServices::openUrl(QUrl::fromLocalFile(fabricFolder()));
    });
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setContentsMargins(0, 0, 0, 0);
    footer->addWidget(hint = text(QString(), "setupStatus"), 1);
    footer->addWidget(folder);
    footer->addWidget(manage);
    QVBoxLayout* layout = new QVBoxLayout(view);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(8);
    layout->addWidget(list, 1);
    layout->addLayout(footer);
    return view;
}

bool ModsPage::classic() const { return GameVersions::find(config.gameVersion).classic(); }

QString ModsPage::fabricFolder() const {
    return FS::combinePaths(GameVersions::gameDirectory(config), QStringLiteral("mods"));
}

// Which mods there are, on which shelf. Ours come from the words (res/mod-texts.json), the rest from the folder of the version.
QVector<ModList::Entry> ModsPage::entries(const QList<Mod>& weave) const {
    using Shelf = ModList::Shelf;
    const bool old = classic();
    QVector<ModList::Entry> all;
    for (const QString& id : ModTexts::ours(old)) {
        const ModTexts::Text words = ModTexts::find(ModTexts::Group::Atw, id, old);
        ModList::Entry entry{ModTexts::shelf(ModTexts::Group::Atw, id) == ModTexts::Shelf::Speed ? Shelf::Speed : Shelf::Atw, id, words.name, words.line, ModList::icon(id)};
        if (!old) {
            entry.instead = QStringLiteral("Set in the game");      // one jar has all of them
        } else {
            const WeaveMods::State state = WeaveMods::state(weave, id);
            if (!WeaveMods::optional(id)) {
                if (state == WeaveMods::State::Missing)
                    continue;       // the notice names those the game needs
                entry.instead = QStringLiteral("Always on");
            } else if (state == WeaveMods::State::Missing) {
                entry.line = QStringLiteral("Its file is missing or damaged");
                entry.usable = false;
            }
            entry.on = state != WeaveMods::State::Off && (state != WeaveMods::State::Missing);
        }
        all << entry;
    }
    if (old) {
        for (const Mod& mod : WeaveMods::added(weave)) {
            ModList::Entry entry{Shelf::Yours, mod.path, mod.name, QFileInfo(mod.path).fileName(), ModList::icon({}), mod.enabled};
            if (mod.id.isEmpty())
                entry.line = QStringLiteral("Damaged, or not a mod");
            all << entry;
        }
    } else {
        for (const GameMods::Entry& mod : GameMods::list(GameVersions::find(config.gameVersion), fabricFolder())) {
            const ModTexts::Text words = ModTexts::find(ModTexts::Group::Fabric, mod.id, false);
            ModList::Entry entry{!mod.speed ? Shelf::Yours : ModTexts::shelf(ModTexts::Group::Fabric, mod.id) == ModTexts::Shelf::Speed ? Shelf::Speed : Shelf::Extra, mod.file,
                                 words.name.isEmpty() ? mod.name : words.name, words.line.isEmpty() ? mod.file : words.line, ModList::icon(words.name.isEmpty() ? QString() : mod.id), mod.on};
            entry.hint = mod.present ? mod.file : mod.on ? QStringLiteral("Downloads at the next start") : QStringLiteral("Not downloaded while it is off");
            all << entry;
        }
    }
    // What can be switched first, then by name; the fast ones in the order they matter.
    std::stable_sort(all.begin(), all.end(), [](const ModList::Entry& a, const ModList::Entry& b) {
        return a.shelf != b.shelf ? a.shelf < b.shelf : a.shelf == Shelf::Atw && a.instead.isEmpty() > b.instead.isEmpty();
    });
    return all;
}

void ModsPage::turn(const QString& key, bool on) {
    QString problem;
    const auto shown = entries(classic() ? WeaveMods::list() : QList<Mod>());
    const auto entry = std::find_if(shown.begin(), shown.end(), [&key](const ModList::Entry& each) { return each.key == key; });
    if (entry == shown.end())
        return refresh();
    if (!classic()) {
        if (!GameMods::setEnabled(GameVersions::find(config.gameVersion), fabricFolder(), key, on))
            problem = QStringLiteral("Couldn't switch %1. Check that the ATW folder is writable.").arg(entry->name);
    } else {
        bool done = false;
        if (entry->shelf != ModList::Shelf::Yours)
            done = WeaveMods::setEnabled(key, on);
        else
            for (const Mod& mod : WeaveMods::list())
                if (mod.path == key)
                    done = WeaveMods::setEnabled(mod, on);
        if (!done)
            problem = QStringLiteral("Couldn't switch %1. Close the game and try again.").arg(entry->name);
    }
    refresh();
    setProblem(problem);
}

// What one mod does, in place of the list.
void ModsPage::showAbout(const QString& key) {
    const bool old = classic();
    ModTexts::Text words = ModTexts::find(ModTexts::Group::Atw, key, old);
    QString id = key;
    if (words.name.isEmpty() && !old)
        for (const GameMods::Entry& mod : GameMods::list(GameVersions::find(config.gameVersion), fabricFolder()))
            if (mod.file == key) {
                id = mod.id;
                words = ModTexts::find(ModTexts::Group::Fabric, id, false);
                if (words.name.isEmpty()) {
                    const QString own = GameMods::description(fabricFolder(), mod.file);
                    words = {mod.name, mod.file, {{QString(), own.isEmpty() ? QStringLiteral("Its author wrote no description.") : own}}};
                }
            }
    if (words.name.isEmpty())
        // A Weave mod says nothing about itself, but it can be removed there.
        return showOthers(true);
    mainView->hide();
    aboutView->show(ModList::icon(id), words, {});
}

void ModsPage::showList() {
    othersView->hide();
    aboutView->hide();
    mainView->show();
    refresh();
}

void ModsPage::showEvent(QShowEvent* event) {
    ConfigurationPage::showEvent(event);
    if (!event->spontaneous())
        showList();
}

QWidget* ModsPage::createOthers() {
    QWidget* view = new QWidget();
    const int headerHeight = AtwTheme::Metrics::LabelBlock;

    back = new QPushButton(QStringLiteral("Back"));
    back->setCursor(Qt::PointingHandCursor);
    connect(back, &QPushButton::clicked, this, [this]() { showOthers(false); });
    QHBoxLayout* header = new QHBoxLayout();
    header->setContentsMargins(0, 0, 0, 0);
    header->addWidget(WidgetUtils::rowLabel(QStringLiteral("Other Weave mods"), headerHeight));
    header->addStretch();
    header->addWidget(back);

    mods = new ModsView(this);
    mods->setModel(modsModel = new ModsModel(this));
    mods->setAccessibleName(QStringLiteral("Other Weave mods"));
    mods->setMinimumHeight(72);
    WidgetUtils::installEmptyHint(mods, QStringLiteral("None. Drop a .jar here or choose Add."));
    connect(modsModel, &ModsModel::changed, this, &ModsPage::setProblem);
    // Later, because the view is still working on the row it changed.
    connect(modsModel, &ModsModel::changed, this, &ModsPage::refresh, Qt::QueuedConnection);

    QPushButton* add = new QPushButton(QStringLiteral("Add"));
    QPushButton* remove = new QPushButton(QStringLiteral("Remove"));
    QPushButton* openFolder = new QPushButton(QStringLiteral("Open Folder"));
    enableWithSelection(mods, {remove});
    connect(add, &QPushButton::clicked, this, [this]() {
        addMods(QFileDialog::getOpenFileNames(this, QStringLiteral("Add Weave Mods"), {}, QStringLiteral("Weave Mod (*.jar)")));
    });
    connect(remove, &QPushButton::clicked, this, [this]() {
        for (const QModelIndex& row : mods->selectionModel()->selectedRows())
            modsModel->removeRow(row.row());
    });
    connect(openFolder, &QPushButton::clicked, this, []() {
        QDesktopServices::openUrl(QUrl::fromLocalFile(FS::getWeaveModsDirectory()));
    });

    agents = new AgentsView(this);
    agents->setModel(agentsModel = new AgentsModel(config.agents, this));
    agents->setAccessibleName(QStringLiteral("Java agents"));
    agents->setMinimumHeight(72);
    WidgetUtils::installEmptyHint(agents, QStringLiteral("None. Drop a .jar here or choose Add."));
    connect(agentsModel, &QAbstractItemModel::rowsInserted, this, &ModsPage::refresh);
    connect(agentsModel, &QAbstractItemModel::rowsRemoved, this, &ModsPage::refresh);

    QPushButton* agentsAdd = new QPushButton(QStringLiteral("Add"));
    QPushButton* agentsRemove = new QPushButton(QStringLiteral("Remove"));
    QPushButton* agentsMoveUp = new QPushButton(QStringLiteral("Move Up"));
    QPushButton* agentsMoveDown = new QPushButton(QStringLiteral("Move Down"));
    enableWithSelection(agents, {agentsRemove, agentsMoveUp, agentsMoveDown});
    connect(agentsAdd, &QPushButton::clicked, this, [this]() {
        const QStringList files = QFileDialog::getOpenFileNames(this, QStringLiteral("Add Java Agents"), {}, QStringLiteral("Java Agent (*.jar)"));
        for (const QString& file : files)
            agentsModel->addAgent(file, {});
        if (!files.isEmpty())
            agents->selectRow(agentsModel->rowCount({}) - 1);
    });
    connect(agentsRemove, &QPushButton::clicked, this, [this]() {
        for (const QModelIndex& row : agents->selectionModel()->selectedRows())
            agentsModel->removeRow(row.row());
    });
    // Agents run in this order.
    connect(agentsMoveUp, &QPushButton::clicked, this, [this]() {
        const int row = agents->currentIndex().row();
        if (row > 0)
            agentsModel->moveRow({}, row - 1, {}, row + 1);
    });
    connect(agentsMoveDown, &QPushButton::clicked, this, [this]() {
        const int row = agents->currentIndex().row();
        if (row >= 0 && row < agentsModel->rowCount({}) - 1)
            agentsModel->moveRow({}, row, {}, row + 2);
    });

    QVBoxLayout* layout = new QVBoxLayout(view);
    layout->setSpacing(0);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->addLayout(header);
    layout->addSpacing(4);
    layout->addWidget(mods, 1);
    layout->addSpacing(6);
    layout->addLayout(WidgetUtils::buttonRow({add, remove}, {openFolder}));
    layout->addSpacing(AtwTheme::Metrics::GroupGap);
    layout->addWidget(WidgetUtils::rowLabel(QStringLiteral("Java agents"), headerHeight));
    layout->addSpacing(4);
    layout->addWidget(agents, 1);
    layout->addSpacing(6);
    layout->addLayout(WidgetUtils::buttonRow({agentsAdd, agentsRemove, agentsMoveUp, agentsMoveDown}));
    return view;
}

void ModsPage::showOthers(bool others) {
    mainView->setVisible(!others);
    othersView->setVisible(others);
    (others ? back : manage)->setFocus(Qt::OtherFocusReason);
}

void ModsPage::hideEvent(QHideEvent* event) {
    ConfigurationPage::hideEvent(event);
    if (event->spontaneous())   // minimized, not another tab
        return;
    showList();
}

void ModsPage::addMods(const QStringList& files) {
    if (files.isEmpty())
        return;
    QStringList problems;
    for (const QString& file : files) {
        const QString problem = WeaveMods::add(file);
        if (!problem.isEmpty())
            problems.append(problem);
    }
    refresh();
    setProblem(problems.join(QLatin1Char('\n')));
}

void ModsPage::dragEnterEvent(QDragEnterEvent* event) {
    if (!jars(event->mimeData()).isEmpty())
        event->acceptProposedAction();
}

void ModsPage::dropEvent(QDropEvent* event) {
    event->acceptProposedAction();
    if (!GameVersions::find(config.gameVersion).classic())
        return;   // these are Weave mods
    showOthers(true);
    addMods(jars(event->mimeData()));
}

void ModsPage::refresh() {
    const bool old = classic();
    const QList<Mod> all = old ? WeaveMods::list() : QList<Mod>();
    list->show(entries(all));
    manage->setVisible(old);
    folder->setVisible(!old);
    if (old)
        modsModel->setMods(WeaveMods::added(all));
    hint->setText(old && !config.agents.isEmpty() ? count(int(config.agents.size()), QStringLiteral("Java agent")) : QString());

    if (const QStringList before = fabricWatcher->files() + fabricWatcher->directories(); !before.isEmpty())
        fabricWatcher->removePaths(before);
    if (!old)
        for (const QString& path : {fabricFolder(), fabricFolder() + QStringLiteral("/atw-off.txt")})
            if (QFileInfo::exists(path))
                fabricWatcher->addPath(path);

    const QStringList names = old ? WeaveMods::missing(all) : QStringList();
    const bool shown = notice->text() == missing;
    missing = names.isEmpty() ? QString()
        : QStringLiteral("Missing: %1. Unpack ATW again.").arg(names.join(QStringLiteral(", ")));
    if (shown)
        setProblem({});
}

void ModsPage::setProblem(const QString& problem) {
    notice->setText(problem.isEmpty() ? missing : problem);
    notice->setVisible(!notice->text().isEmpty());
}

QString ModsPage::title() {
    return QStringLiteral("Mods");
}

QIcon ModsPage::icon() {
    return QIcon(":/res/icons/mod.svg");
}

QString ModsPage::description() {
    return QStringLiteral("What is in the game.");
}

void ModsPage::apply() {
    // The game needs its mods, so Weave is not a choice.
    config.useWeave = true;
}

void ModsPage::load() {
    refresh();
}
