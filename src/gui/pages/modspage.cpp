#include "modspage.h"

#include "core/agents/javaagents.h"
#include "core/mods/gamemods.h"
#include "core/mods/modtexts.h"
#include "core/mods/weavemods.h"
#include "core/search/search.h"
#include "gui/mods/modabout.h"
#include "gui/mods/modlist.h"
#include "gui/style/atwtheme.h"
#include "core/versions/gameversions.h"
#include "util/fs.h"
#include "util/jarentry.h"

#include <QDesktopServices>
#include <QDir>
#include <QDragEnterEvent>
#include <QFileDialog>
#include <QFileSystemWatcher>
#include <QLabel>
#include <QLineEdit>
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

// Java agents stand in the same list as the mods, told apart by this in front of their path.
const QString kAgent = QStringLiteral("agent:");

QString agentId(const Agent& agent) { return QFileInfo(agent.path).completeBaseName(); }

// Ours come with every package; the rest is the player's.
bool shipped(const Agent& agent) {
    return QDir(FS::getPackageRoot()).relativeFilePath(QDir::fromNativeSeparators(agent.path)).startsWith(QStringLiteral("data/agents-custom/")) && !ModTexts::find(ModTexts::Group::Agents, agentId(agent), true).name.isEmpty();
}

QStringList jars(const QMimeData* data) {
    QStringList files;
    for (const QUrl& url : data->urls()) {
        if (url.toLocalFile().endsWith(QStringLiteral(".jar"), Qt::CaseInsensitive))
            files.append(url.toLocalFile());
    }
    return files;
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
    layout->addWidget(aboutView = new ModAbout(), 1);
    layout->addWidget(notice);
    aboutView->hide();
    connect(aboutView, &ModAbout::closed, this, [this]() {
        aboutView->hide();
        mainView->show();
    });
    connect(aboutView, &ModAbout::removed, this, &ModsPage::remove);
    connect(aboutView, &ModAbout::optionChanged, this, [this](const QString& option) {
        if (Agent* agent = agentOf(about)) {
            JavaAgents::setOption(*agent, option);
            this->config.save();
        }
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

    add = new QPushButton(QStringLiteral("Add"));
    add->setCursor(Qt::PointingHandCursor);
    add->setToolTip(QStringLiteral("A Weave mod or a Java agent"));
    connect(add, &QPushButton::clicked, this, [this]() {
        addFiles(QFileDialog::getOpenFileNames(this, QStringLiteral("Add"), {}, QStringLiteral("Weave Mod or Java Agent (*.jar)")));
    });
    folder = new QPushButton(QStringLiteral("Open Folder"));
    folder->setCursor(Qt::PointingHandCursor);
    connect(folder, &QPushButton::clicked, this, [this]() {
        const QString mods = classic() ? FS::getWeaveModsDirectory() : fabricFolder();
        QDir().mkpath(mods);
        QDesktopServices::openUrl(QUrl::fromLocalFile(mods));
    });
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setContentsMargins(0, 0, 0, 0);
    search = new QLineEdit();
    search->setFixedSize(176, AtwTheme::Metrics::FieldHeight);
    search->setPlaceholderText(QStringLiteral("Search"));
    search->setAccessibleName(QStringLiteral("Search mods"));
    search->setMaxLength(100);
    connect(search, &QLineEdit::textChanged, this, &ModsPage::refresh);
    footer->addWidget(search);
    footer->addStretch();
    footer->addWidget(add);
    footer->addWidget(folder);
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
        ModList::Entry entry{ModTexts::shelf(ModTexts::Group::Atw, id) == ModTexts::Shelf::Speed ? Shelf::Speed : Shelf::Main, id, words.name, words.line, ModList::icon(id)};
        entry.ours = true;
        entry.word = id;
        if (!old) {
            entry.instead = QStringLiteral("Set in the game");      // one jar has all of them
        } else {
            const WeaveMods::State state = WeaveMods::state(weave, id);
            if (!WeaveMods::optional(id)) {
                if (state == WeaveMods::State::Missing)
                    continue;       // the notice names those the game needs
                entry.instead = WeaveMods::inGame(id) ? QStringLiteral("Set in the game") : QStringLiteral("Always on");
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
        for (const Agent& agent : config.agents) {
            const bool ours = shipped(agent);
            const ModTexts::Text words = ours ? ModTexts::find(ModTexts::Group::Agents, agentId(agent), true) : ModTexts::Text();
            ModList::Entry entry{ours ? Shelf::Speed : Shelf::Yours, kAgent + agent.path, ours ? words.name : agentId(agent), ours ? words.line : QStringLiteral("Java agent"),
                                 ModList::icon(ours ? ModTexts::agentIcon(agentId(agent)) : QString()), agent.enabled};
            if (ours)
                entry.word = agentId(agent);
            if (!QFileInfo::exists(QDir(FS::getPackageRoot()).absoluteFilePath(QDir::fromNativeSeparators(agent.path)))) {
                entry.line = QStringLiteral("Its file is missing");
                entry.usable = agent.enabled;       // it can still be turned off
            }
            all << entry;
        }
    } else {
        for (const GameMods::Entry& mod : GameMods::list(GameVersions::find(config.gameVersion), fabricFolder())) {
            const ModTexts::Text words = ModTexts::find(ModTexts::Group::Fabric, mod.id, false);
            ModList::Entry entry{!mod.speed ? Shelf::Yours : ModTexts::shelf(ModTexts::Group::Fabric, mod.id) == ModTexts::Shelf::Speed ? Shelf::Speed : Shelf::Main, mod.file,
                                 words.name.isEmpty() ? mod.name : words.name, words.line.isEmpty() ? mod.file : words.line, ModList::icon(words.name.isEmpty() ? QString() : mod.id), mod.on};
            entry.word = mod.id;
            entry.hint = mod.present ? mod.file : mod.on ? QStringLiteral("Downloads at the next start") : QStringLiteral("Not downloaded");
            all << entry;
        }
    }
    // What can be switched first, then in the order above.
    std::stable_sort(all.begin(), all.end(), [](const ModList::Entry& a, const ModList::Entry& b) {
        return a.shelf != b.shelf ? a.shelf < b.shelf : a.shelf == Shelf::Main && a.instead.isEmpty() > b.instead.isEmpty();
    });
    return all;
}

QVector<ModList::Entry> ModsPage::found(const QVector<ModList::Entry>& all) const {
    if (search->text().trimmed().isEmpty())
        return all;
    QVector<QPair<int, ModList::Entry>> hits;
    Search::look(search->text(), [&](const Search& wanted) {
        for (const ModList::Entry& entry : all)
            if (const auto hit = wanted.fit(entry.word.isEmpty() ? QString() : QStringLiteral("mod:") + entry.word, entry.name, entry.line)) {
                hits.append({hit->rank, entry});
                hits.last().second.also = hit->also;
                hits.last().second.shelf = ModList::Shelf::Main;
            }
        return !hits.isEmpty();
    });
    std::stable_sort(hits.begin(), hits.end(), [](const auto& a, const auto& b) { return a.first < b.first; });
    QVector<ModList::Entry> found;
    for (const auto& hit : hits)
        found << hit.second;
    return found;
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
    } else if (Agent* agent = agentOf(key)) {
        JavaAgents::setEnabled(*agent, on);
        config.save();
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

Agent* ModsPage::agentOf(const QString& key) {
    if (key.startsWith(kAgent))
        for (Agent& agent : config.agents)
            if (kAgent + agent.path == key)
                return &agent;
    return nullptr;
}

// What one mod does, in place of the list.
void ModsPage::showAbout(const QString& key) {
    const bool old = classic();
    ModTexts::Text words = ModTexts::find(ModTexts::Group::Atw, key, old);
    QPixmap icon = ModList::icon(words.name.isEmpty() ? QString() : key);
    ModAbout::Own own;
    if (const Agent* agent = agentOf(key)) {
        if (shipped(*agent)) {
            words = ModTexts::find(ModTexts::Group::Agents, agentId(*agent), true);
            icon = ModList::icon(ModTexts::agentIcon(agentId(*agent)));
        } else {
            words = {agentId(*agent), QStringLiteral("Java agent"), {{QString(), QDir::toNativeSeparators(agent->path)}}, {}};
            own = {true, true, agent->option};
        }
    } else if (words.name.isEmpty() && old) {
        for (const Mod& mod : WeaveMods::list())
            if (mod.path == key) {
                words = {mod.name, QFileInfo(mod.path).fileName(), {{QString(), mod.id.isEmpty() ? QStringLiteral("This file is damaged, or not a mod.") : QStringLiteral("No description")}}, {}};
                own.removable = true;
            }
    } else if (words.name.isEmpty()) {
        for (const GameMods::Entry& mod : GameMods::list(GameVersions::find(config.gameVersion), fabricFolder()))
            if (mod.file == key) {
                words = ModTexts::find(ModTexts::Group::Fabric, mod.id, false);
                icon = ModList::icon(words.name.isEmpty() ? QString() : mod.id);
                if (words.name.isEmpty()) {
                    const QString described = GameMods::description(fabricFolder(), mod.file);
                    words = {mod.name, mod.file, {{QString(), described.isEmpty() ? QStringLiteral("No description") : described}}, {}};
                }
            }
    }
    if (words.name.isEmpty())
        return refresh();
    about = key;
    mainView->hide();
    aboutView->show(icon, words, own);
}

// Takes one of the player's own out: a mod goes to the recycle bin, an agent stays where its file is.
void ModsPage::remove() {
    QString problem;
    if (Agent* agent = agentOf(about)) {
        config.agents.removeAt(agent - config.agents.data());
        config.save();
    } else {
        for (const Mod& mod : WeaveMods::added(WeaveMods::list()))
            if (mod.path == about && !WeaveMods::remove(mod))
                problem = QStringLiteral("Couldn't remove %1. Close the game and try again.").arg(mod.name);
    }
    showList();
    setProblem(problem);
}

void ModsPage::showList() {
    aboutView->hide();
    mainView->show();
    refresh();
}

void ModsPage::showEvent(QShowEvent* event) {
    ConfigurationPage::showEvent(event);
    if (!event->spontaneous())
        showList();
}

void ModsPage::hideEvent(QHideEvent* event) {
    ConfigurationPage::hideEvent(event);
    if (event->spontaneous())   // minimized, not another tab
        return;
    // Nothing is read here: a window that closes hides its pages when its settings are gone.
    aboutView->hide();
    mainView->show();
}

void ModsPage::addFiles(const QStringList& files) {
    if (files.isEmpty())
        return;
    QStringList problems;
    for (const QString& file : files) {
        // An agent says in its manifest that it is one.
        if (JarEntry::read(file, "weave.mod.json").isEmpty() && JarEntry::read(file, "META-INF/MANIFEST.MF").contains("Premain-Class")) {
            if (JavaAgents::add(config.agents, file, {}))
                config.save();
            continue;
        }
        const QString problem = WeaveMods::add(file);
        if (!problem.isEmpty())
            problems.append(problem);
    }
    showList();
    setProblem(problems.join(QLatin1Char('\n')));
}

void ModsPage::dragEnterEvent(QDragEnterEvent* event) {
    if (!jars(event->mimeData()).isEmpty())
        event->acceptProposedAction();
}

void ModsPage::dropEvent(QDropEvent* event) {
    event->acceptProposedAction();
    if (!GameVersions::find(config.gameVersion).classic())
        return;   // the others go into their folder
    addFiles(jars(event->mimeData()));
}

void ModsPage::refresh() {
    const bool old = classic();
    const QList<Mod> all = old ? WeaveMods::list() : QList<Mod>();
    list->show(found(entries(all)));
    add->setVisible(old);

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
