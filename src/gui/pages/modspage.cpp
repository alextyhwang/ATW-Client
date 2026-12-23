#include "modspage.h"

#include "core/mods/modtexts.h"
#include "core/mods/weavemods.h"
#include "gui/agents/agentsmodel.h"
#include "gui/agents/agentsview.h"
#include "gui/mods/gamemodsmodel.h"
#include "gui/mods/modabout.h"
#include "gui/mods/modsmodel.h"
#include "gui/mods/modsview.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/pixeltoggle.h"
#include "gui/widgets/widgetutils.h"
#include "core/versions/gameversions.h"
#include "util/fs.h"

#include <QVersionNumber>
#include <QDesktopServices>
#include <QDir>
#include <QDragEnterEvent>
#include <QFileDialog>
#include <QFileSystemWatcher>
#include <QHeaderView>
#include <QItemSelectionModel>
#include <QKeyEvent>
#include <QLabel>
#include <QMimeData>
#include <QPushButton>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>

#include <functional>

using namespace Atw::Core;

namespace {
constexpr int kIcon = 48;   // the 24 px sprites, doubled

QLabel* text(const QString& words, const char* style) {
    QLabel* label = new QLabel(words);
    label->setObjectName(QLatin1String(style));
    return label;
}

// A mod in a list: a click anywhere but on its switch opens what it does.
class ModRow : public QWidget {
public:
    ModRow(const QString& name, std::function<void()> open) : open(std::move(open)) {
        setCursor(Qt::PointingHandCursor);
        setFocusPolicy(Qt::TabFocus);
        setAccessibleName(QStringLiteral("About ") + name);
        setToolTip(QStringLiteral("What it does"));
    }

protected:
    void mouseReleaseEvent(QMouseEvent* event) override {
        if (event->button() == Qt::LeftButton && rect().contains(event->position().toPoint()))
            open();
    }
    void mousePressEvent(QMouseEvent* event) override { event->accept(); }
    void keyPressEvent(QKeyEvent* event) override {
        if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter || event->key() == Qt::Key_Space)
            open();
        else
            QWidget::keyPressEvent(event);
    }

private:
    std::function<void()> open;
};

QPixmap iconOf(const QString& id) { return QPixmap(QStringLiteral(":/res/mod-icons/%1.png").arg(id)); }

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
    layout->addWidget(modernView = createModern(), 1);
    layout->addWidget(fabricView = createFabric(), 1);
    layout->addWidget(aboutView = new ModAbout(), 1);
    layout->addWidget(notice);
    othersView->hide();
    modernView->hide();
    fabricView->hide();
    aboutView->hide();
    connect(aboutView, &ModAbout::closed, this, [this]() {
        aboutView->hide();
        if (behind)
            behind->show();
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
    connect(fabricSettle, &QTimer::timeout, this, &ModsPage::refreshFabric);
    fabricWatcher = new QFileSystemWatcher(this);
    connect(fabricWatcher, &QFileSystemWatcher::directoryChanged, fabricSettle, qOverload<>(&QTimer::start));
    connect(fabricWatcher, &QFileSystemWatcher::fileChanged, fabricSettle, qOverload<>(&QTimer::start));
}

QWidget* ModsPage::createMain() {
    QWidget* view = new QWidget();
    QVBoxLayout* layout = new QVBoxLayout(view);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(0);

    for (const char* id : {"atw-overlay", "atw-levelhead", "atw-safe-walk"}) {
        const ModTexts::Text mod = ModTexts::find(ModTexts::Group::Atw, QLatin1String(id), true);
        QLabel* icon = new QLabel();
        icon->setFixedSize(kIcon, kIcon);
        icon->setPixmap(iconOf(QLatin1String(id)).scaled(kIcon, kIcon));
        QLabel* name = text(mod.name, "modName");
        QLabel* line = text(mod.line, "setupStatus");
        PixelToggle* toggle = new PixelToggle();
        toggle->setAccessibleName(mod.name);
        toggle->setAccessibleDescription(mod.line);

        QVBoxLayout* words = new QVBoxLayout();
        words->setContentsMargins(0, 0, 0, 0);
        words->setSpacing(5);
        words->addStretch();
        words->addWidget(name);
        words->addWidget(line);
        words->addStretch();
        QWidget* row = new ModRow(mod.name, [this, id]() { showAbout(iconOf(QLatin1String(id)), ModTexts::find(ModTexts::Group::Atw, QLatin1String(id), true), {}, mainView); });
        row->setMinimumHeight(kIcon);
        row->setMaximumHeight(72);
        QHBoxLayout* rowLayout = new QHBoxLayout(row);
        rowLayout->setContentsMargins(0, 0, 0, 0);
        rowLayout->setSpacing(14);
        rowLayout->addWidget(icon);
        rowLayout->addLayout(words, 1);
        rowLayout->addWidget(toggle);
        layout->addWidget(row, 4);
        rows.append({QLatin1String(id), mod.line, line, toggle});

        connect(toggle, &QCheckBox::clicked, this, [this, id = QString(QLatin1String(id)), label = mod.name](bool on) {
            const bool done = WeaveMods::setEnabled(id, on);
            refresh();
            setProblem(done ? QString() : QStringLiteral("Couldn't switch %1. Close the game and try again.").arg(label));
        });
    }

    hint = text(QStringLiteral("Click a mod to read more. Settings are in the game"), "setupStatus");
    hint->setContentsMargins(0, 12, 0, 0);
    layout->addWidget(hint);
    layout->addStretch(1);
    layout->addSpacing(8);

    manage = new QPushButton(QStringLiteral("Manage"));
    manage->setCursor(Qt::PointingHandCursor);
    manage->setAccessibleName(QStringLiteral("Manage other mods and agents"));
    connect(manage, &QPushButton::clicked, this, [this]() { showOthers(true); });
    QHBoxLayout* others = new QHBoxLayout();
    others->setContentsMargins(0, 0, 0, 0);
    others->addWidget(othersCount = text(QString(), "setupStatus"), 1);
    others->addWidget(manage);
    layout->addLayout(others);
    return view;
}

QWidget* ModsPage::createModern() {
    QWidget* view = new QWidget();
    QVBoxLayout* layout = new QVBoxLayout(view);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(0);
    layout->addWidget(modernHeading = WidgetUtils::rowLabel(QString(), AtwTheme::Metrics::LabelBlock));
    layout->addSpacing(8);
    for (const char* id : {"atw-overlay", "atw-levelhead", "atw-safe-walk", "nohitdelay", "rawinput", "atw-render-boost", "atw-audio-follow"}) {
        const ModTexts::Text mod = ModTexts::find(ModTexts::Group::Atw, QLatin1String(id), false);
        QLabel* icon = new QLabel();
        icon->setFixedSize(30, 30);
        icon->setPixmap(iconOf(QLatin1String(id)).scaled(30, 30, Qt::KeepAspectRatio, Qt::SmoothTransformation));
        QVBoxLayout* words = new QVBoxLayout();
        words->setContentsMargins(0, 0, 0, 0);
        words->setSpacing(3);
        words->addStretch();
        words->addWidget(text(mod.name, "modName"));
        words->addWidget(text(mod.line, "setupStatus"));
        words->addStretch();
        QLabel* state = text(QString(), "setupStatus");
        const int number = int(modernStates.size());
        modernStates << state;
        QWidget* row = new ModRow(mod.name, [this, id, number]() {
            showAbout(iconOf(QLatin1String(id)), ModTexts::find(ModTexts::Group::Atw, QLatin1String(id), false), modernWords.value(number), modernView);
        });
        QHBoxLayout* rowLayout = new QHBoxLayout(row);
        rowLayout->setContentsMargins(0, 0, 0, 0);
        rowLayout->setSpacing(14);
        rowLayout->addWidget(icon);
        rowLayout->addLayout(words, 1);
        rowLayout->addWidget(state);
        layout->addWidget(row, 1);
    }
    layout->addSpacing(8);
    fabricManage = new QPushButton(QStringLiteral("Manage"));
    fabricManage->setCursor(Qt::PointingHandCursor);
    fabricManage->setAccessibleName(QStringLiteral("Manage speed mods and other Fabric mods"));
    connect(fabricManage, &QPushButton::clicked, this, [this]() { showFabric(true); });
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setContentsMargins(0, 0, 0, 0);
    footer->addWidget(fabricCount = text(QString(), "setupStatus"), 1);
    footer->addWidget(fabricManage);
    layout->addLayout(footer);
    return view;
}

QString ModsPage::fabricFolder() const {
    return FS::combinePaths(GameVersions::gameDirectory(config), QStringLiteral("mods"));
}

QWidget* ModsPage::createFabric() {
    QWidget* view = new QWidget();
    fabricBack = new QPushButton(QStringLiteral("Back"));
    fabricBack->setCursor(Qt::PointingHandCursor);
    connect(fabricBack, &QPushButton::clicked, this, [this]() { showFabric(false); });
    QHBoxLayout* header = new QHBoxLayout();
    header->setContentsMargins(0, 0, 0, 0);
    header->addWidget(fabricHeading = WidgetUtils::rowLabel(QString(), AtwTheme::Metrics::LabelBlock));
    header->addStretch();
    header->addWidget(fabricBack);

    ModsView* list = new ModsView(this);
    list->setModel(fabricModel = new GameModsModel(this));
    list->setItemDelegate(new GameModRow(list));
    list->verticalHeader()->setDefaultSectionSize(GameModRow::kHeight);
    list->setVerticalScrollMode(QAbstractItemView::ScrollPerPixel);
    list->setAccessibleName(QStringLiteral("Fabric mods"));
    list->setMinimumHeight(72);
    WidgetUtils::installEmptyHint(list, QStringLiteral("None. Put a Fabric mod into the folder."));
    // The switch keeps its own clicks (GameModRow).
    connect(list, &QAbstractItemView::clicked, this, [this, list](const QModelIndex& row) {
        if (!GameModRow::onSwitch(list->visualRect(row), list->viewport()->mapFromGlobal(QCursor::pos())))
            showAbout(row.data(Qt::DecorationRole).value<QPixmap>(), fabricModel->text(row.row()), {}, fabricView);
    });
    connect(list, &QAbstractItemView::activated, this, [this](const QModelIndex& row) {
        showAbout(row.data(Qt::DecorationRole).value<QPixmap>(), fabricModel->text(row.row()), {}, fabricView);
    });
    connect(fabricModel, &GameModsModel::changed, this, [this](const QString& problem) {
        notice->setText(problem);
        notice->setVisible(!problem.isEmpty());
        refreshFabric();
    }, Qt::QueuedConnection);

    QPushButton* folder = new QPushButton(QStringLiteral("Open Folder"));
    folder->setCursor(Qt::PointingHandCursor);
    folder->setToolTip(QStringLiteral("Fabric mods you add there load with this version"));
    connect(folder, &QPushButton::clicked, this, [this]() {
        QDir().mkpath(fabricFolder());
        QDesktopServices::openUrl(QUrl::fromLocalFile(fabricFolder()));
    });
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setContentsMargins(0, 0, 0, 0);
    footer->addWidget(text(QStringLiteral("Changes apply at the next start"), "setupStatus"), 1);
    footer->addWidget(folder);

    QVBoxLayout* layout = new QVBoxLayout(view);
    layout->setSpacing(0);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->addLayout(header);
    layout->addSpacing(4);
    layout->addWidget(list, 1);
    layout->addSpacing(6);
    layout->addLayout(footer);
    return view;
}

void ModsPage::showAbout(const QPixmap& icon, const ModTexts::Text& text, const QString& state, QWidget* from) {
    behind = from;
    from->hide();
    aboutView->show(icon, text, state);
}

void ModsPage::showFabric(bool fabric) {
    refreshFabric();
    modernView->setVisible(!fabric);
    fabricView->setVisible(fabric);
    (fabric ? fabricBack : fabricManage)->setFocus(Qt::OtherFocusReason);
}

void ModsPage::refreshFabric() {
    const GameVersions::Version& version = GameVersions::find(config.gameVersion);
    if (version.classic())
        return;
    const QString folder = fabricFolder(), list = folder + QStringLiteral("/atw-off.txt");
    fabricModel->show(version, folder);
    const int number = fabricModel->rowCount();
    fabricHeading->setText(QStringLiteral("Mods in Minecraft ") + version.id);
    fabricCount->setText(QStringLiteral("Speed mods and your own: ") + (number ? QString::number(number) : QStringLiteral("none")));
    const QStringList watched = fabricWatcher->files() + fabricWatcher->directories();
    if (!watched.isEmpty())
        fabricWatcher->removePaths(watched);
    for (const QString& path : {folder, list})
        if (QFileInfo::exists(path))
            fabricWatcher->addPath(path);
}

void ModsPage::showModern() {
    const GameVersions::Version& version = GameVersions::find(config.gameVersion);
    modernView->setVisible(!version.classic());
    mainView->setVisible(version.classic());
    othersView->hide();
    fabricView->hide();
    aboutView->hide();
    if (!version.classic())
        notice->hide();
    else
        notice->setVisible(!notice->text().isEmpty());
    if (version.classic())
        return;
    refreshFabric();
    modernHeading->setText(QStringLiteral("ATW mods in Minecraft ") + version.id);
    const QVersionNumber number = QVersionNumber::fromString(version.id);
    // The same as in the game's own list, modern/src/main/java/com/atw/modern/ModList.java.
    const QString built = QStringLiteral("Built into Minecraft"), missing = QStringLiteral("Not on this version");
    modernWords = {{}, {}, {}, {}, built, missing, number >= QVersionNumber(1, 18) ? built : missing};
    for (int i = 0; i < modernStates.size(); ++i)
        modernStates[i]->setText(modernWords[i] == built ? QStringLiteral("Built in") : modernWords[i].isEmpty() ? QString() : QStringLiteral("Not here"));
}

void ModsPage::showEvent(QShowEvent* event) {
    ConfigurationPage::showEvent(event);
    if (!event->spontaneous())
        showModern();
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
    showModern();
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
    const QList<Mod> all = WeaveMods::list(), added = WeaveMods::added(all);
    for (const Row& row : rows) {
        const WeaveMods::State state = WeaveMods::state(all, row.id);
        const bool on = state == WeaveMods::State::On;
        // Setting the same value would cut the switch's slide short.
        if (row.toggle->isChecked() != on)
            row.toggle->setChecked(on);
        row.toggle->setEnabled(state != WeaveMods::State::Missing);
        row.line->setText(state == WeaveMods::State::Missing ? QStringLiteral("Its file is missing or damaged") : row.about);
    }
    modsModel->setMods(added);

    QStringList parts;
    if (!added.isEmpty())
        parts.append(count(int(added.size()), QStringLiteral("mod")));
    if (!config.agents.isEmpty())
        parts.append(count(int(config.agents.size()), QStringLiteral("Java agent")));
    othersCount->setText(QStringLiteral("Other files: ") + (parts.isEmpty() ? QStringLiteral("none") : parts.join(QStringLiteral(", "))));

    const QStringList names = WeaveMods::missing(all);
    const bool shown = notice->text() == missing;
    missing = names.isEmpty() ? QString()
        : QStringLiteral("Missing: %1. Unpack ATW again.").arg(names.join(QStringLiteral(", ")));
    if (shown)
        setProblem({});
}

void ModsPage::setProblem(const QString& problem) {
    notice->setText(problem.isEmpty() ? missing : problem);
    notice->setVisible(!notice->text().isEmpty());
    hint->setVisible(notice->text().isEmpty());   // keeps the notice in view in a short window
}

QString ModsPage::title() {
    return QStringLiteral("Mods");
}

QIcon ModsPage::icon() {
    return QIcon(":/res/icons/mod.svg");
}

QString ModsPage::description() {
    return QStringLiteral("Optional ATW mods.");
}

void ModsPage::apply() {
    // The game needs its mods, so Weave is not a choice.
    config.useWeave = true;
}

void ModsPage::load() {
    refresh();
}
