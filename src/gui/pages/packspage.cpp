//
// Packs tab. Finding packs is in core/packs/packscanner, the game's list in packselection.
//

#include "packspage.h"

#include <QCoreApplication>
#include <QDesktopServices>
#include <QDir>
#include <QDragEnterEvent>
#include <QFileDialog>
#include <QFileInfo>
#include <QHBoxLayout>
#include <QLabel>
#include <QLineEdit>
#include <QMimeData>
#include <QPointer>
#include <QPushButton>
#include <QShowEvent>
#include <QStandardPaths>
#include <QStyle>
#include <QThreadPool>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>

#include <algorithm>

#include "core/look/scenes.h"
#include "core/packs/packversion.h"
#include "core/versions/gameversions.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/segmentswitch.h"
#include "util/fs.h"

// Zips and folders. Whether they are packs is seen when they are added.
static QStringList packsIn(const QMimeData* data) {
    QStringList paths;
    for (const QUrl& url : data->urls())
        if (const QString path = url.toLocalFile(); path.endsWith(QLatin1String(".zip"), Qt::CaseInsensitive) || (!path.isEmpty() && QFileInfo(path).isDir()))
            paths << path;
    return paths;
}

PacksPage::PacksPage(Config& config, QWidget* parent) : ConfigurationPage(config, parent) {
    search = new QLineEdit();
    search->setFixedSize(200, AtwTheme::Metrics::FieldHeight);
    search->setPlaceholderText(QStringLiteral("Search"));
    search->setAccessibleName(QStringLiteral("Search packs"));
    search->setMaxLength(100);
    connect(search, &QLineEdit::textChanged, this, &PacksPage::showRows);
    QHBoxLayout* header = new QHBoxLayout();
    header->setContentsMargins(0, 0, 0, 0);
    kind = new SegmentSwitch({QStringLiteral("Packs"), QStringLiteral("Shaders")});
    kind->setAccessibleName(QStringLiteral("What to show"));
    connect(kind, &SegmentSwitch::picked, this, [this]() {
        setProblem({});
        shaders() ? lookAtShaders() : scan();
        showRows();
    });
    header->addWidget(kind);
    header->addStretch();
    header->addWidget(search);

    list = new PackList(new PackListModel(this), this);
    list->setAccessibleName(QStringLiteral("Resource packs"));
    list->setMinimumHeight(150);
    connect(list, &PackList::useRequested, this, &PacksPage::use);
    connect(list, &PackList::removeRequested, this, [this](const PackRow& row) {
        if (shaders())
            return desk.use(QString());
        change([&](PackSelection::Choice& edited) { PackBook::remove(edited, row.installedName); });
    });
    connect(list, &PackList::levelRequested, &desk, &ShaderDesk::setLevel);
    connect(list, &PackList::moveRequested, this, [this](const PackRow& row, int up) {
        change([&](PackSelection::Choice& edited) { PackBook::move(edited, row.installedName, up); });
    });

    status = new QLabel();
    status->setObjectName(QStringLiteral("setupStatus"));
    status->setWordWrap(true);      // or a long line makes the page wider than the window
    add = new QPushButton(QStringLiteral("Add"));
    add->setCursor(Qt::PointingHandCursor);
    add->setToolTip(QStringLiteral("A resource pack you downloaded. You can also drop it here"));
    connect(add, &QPushButton::clicked, this, [this]() {
        addFiles(QFileDialog::getOpenFileNames(window(), QStringLiteral("Add resource packs"), QStandardPaths::writableLocation(QStandardPaths::DownloadLocation),
                                               QStringLiteral("Resource packs (*.zip)")));
    });
    setAcceptDrops(true);
    QPushButton* openFolder = new QPushButton(QStringLiteral("Open Folder"));
    openFolder->setCursor(Qt::PointingHandCursor);
    connect(openFolder, &QPushButton::clicked, this, [this]() {
        const QString folder = shaders() ? desk.place().folder() : PackPlaces::gameFolder(gameDir());
        QDir().mkpath(folder);
        QDesktopServices::openUrl(QUrl::fromLocalFile(folder));
    });
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setContentsMargins(0, 0, 0, 0);
    footer->addWidget(status, 1);
    footer->addWidget(add);
    footer->addSpacing(8);
    footer->addWidget(openFolder);

    QVBoxLayout* layout = new QVBoxLayout(this);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(0);
    layout->addLayout(header);
    layout->addSpacing(6);
    layout->addWidget(list, 1);
    layout->addSpacing(8);
    layout->addLayout(footer);

    connect(&desk, &ShaderDesk::changed, this, &PacksPage::showRows);
    connect(&desk, &ShaderDesk::load, this, [this](const QString& pack) {
        QString error;
        desk.place().use(pack, &error);
        setProblem(error);
    });

    gameTimer = new QTimer(this);
    gameTimer->setInterval(2000);
    connect(gameTimer, &QTimer::timeout, this, &PacksPage::checkGame);
}

QString PacksPage::gameDir() const {
    return QDir::cleanPath(GameVersions::gameDirectory(config));
}

void PacksPage::showEvent(QShowEvent* event) {
    ConfigurationPage::showEvent(event);
    if (event->spontaneous())
        return;
    // Each version has its own folder, list and idea of which packs fit.
    PackVersion::setCurrent(config.gameVersion);
    checkGame();
    gameTimer->start();
    if (!running)
        PackSelection::applyDefault(gameDir());
    lookAtShaders();
    scan();
}

void PacksPage::hideEvent(QHideEvent* event) {
    ConfigurationPage::hideEvent(event);
    if (!event->spontaneous())
        gameTimer->stop();
}

bool PacksPage::event(QEvent* event) {
    // Back from the browser or Explorer: pick up packs that were just added.
    if (event->type() == QEvent::WindowActivate && isVisible() && sinceScan.isValid() && sinceScan.elapsed() > 2000) {
        if (!desk.busy())
            lookAtShaders();
        scan();
    }
    return ConfigurationPage::event(event);
}

void PacksPage::scan() {
    if (scanning || adding)
        return;
    const QString dir = gameDir();
    if (dir != book.gameDir) {
        book.catalog.clear();
        book.scanned = false;
        book.gameDir = dir;
    }
    // The click that brings the window back also starts a scan, so rows are only replaced
    // when something changed: a new list under the pointer would swallow that click.
    const PackSelection::Choice before = book.choice;
    book.choice = PackSelection::read(dir);
    next.clear();
    scanning = true;
    sinceScan.start();
    if (!book.scanned || !(book.choice == before))
        showRows();
    scanner.start(dir, FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/packs.bin")),
                  PackBook::kIconPixels, this,
                  [this](const QVector<FoundPack>& packs) {
                      // The first time rows appear as they are found; later the list is replaced at once.
                      PackCatalog& target = book.scanned ? next : book.catalog;
                      for (const FoundPack& pack : packs)
                          target.add(pack);
                      if (!book.scanned)
                          showRows();
                  },
                  [this]() {
                      const bool same = book.scanned && next.sameAs(book.catalog);
                      if (book.scanned && !same)
                          book.catalog = next;
                      next.clear();
                      scanning = false;
                      book.scanned = true;
                      if (!same)
                          showRows();
                  });
}

void PacksPage::checkGame() {
    const bool now = PackSelection::gameRunning(FS::getPackageRoot());
    if (now != running) {
        running = now;
        // Packs may have been changed in the game.
        book.choice = PackSelection::read(gameDir());
        if (!desk.busy())
            lookAtShaders();
        showRows();
    }
    updateStatus();
}

bool PacksPage::shaders() const {
    return kind->current() == 1;
}

void PacksPage::lookAtShaders() {
    const GameVersions::Version& version = GameVersions::find(config.gameVersion);
    const ShaderFiles files(version.id, gameDir());
    desk.open(version.id, files.gameDir(), files.renderer(), files.active(), false);
}

// The desk's rows as this list draws them.
static QVector<PackRow> shaderRows(const ShaderDesk& desk) {
    QVector<PackRow> rows;
    const bool pictures = !Scenes::shaders().isEmpty();     // a package without them has plain rows
    for (const ShaderRow& each : desk.rows()) {
        PackRow row;
        row.kind = each.kind == ShaderRow::Kind::Header ? PackRow::Kind::Header : each.kind == ShaderRow::Kind::Hint ? PackRow::Kind::Hint : PackRow::Kind::Pack;
        row.text = each.name;
        row.version = each.note;
        row.note = each.line;
        row.installedName = row.pack.info.path = each.key;
        row.shader = pictures && each.kind == ShaderRow::Kind::Look;
        row.active = each.active;
        row.levels = row.active && desk.hasLevels();
        row.level = row.levels ? desk.level() : -1;
        row.usable = row.first = row.last = row.alone = true;
        rows << row;
    }
    return rows;
}

void PacksPage::showRows() {
    search->setVisible(!shaders());
    const bool looking = !shaders() && scanning && !book.scanned;
    soon.expect(looking);
    if (shaders()) {
        list->setRows(shaderRows(desk));
        list->setLooking(false);
        return updateStatus();
    }
    QVector<PackRow> rows = book.rows(search->text());
    const bool all = search->text().trimmed().isEmpty();
    if (all && ((looking && sinceScan.elapsed() < PackBook::kTogetherMs) || soon.holds())) {
        const auto rest = std::find_if(rows.begin() + 1, rows.end(), [](const PackRow& row) { return row.kind == PackRow::Kind::Header; });
        rows.erase(rest, rows.end());
        // "No other packs" would lie where the shapes are.
        if (rows.last().kind == PackRow::Kind::Hint && rows.size() > 2)
            rows.removeLast();
    }
    const int found = int(std::count_if(rows.begin(), rows.end(), [](const PackRow& row) { return row.kind == PackRow::Kind::Pack && !row.active; }));
    list->setRows(rows);
    const int before = Skeleton::last(QStringLiteral("packs"), 100);
    list->setLooking(looking, soon.shows() && all, before - found);
    if (book.scanned && !scanning && all && !soon.holds())
        Skeleton::remember(QStringLiteral("packs"), found);
    search->setPlaceholderText(book.searchHint());
    updateStatus();
}

void PacksPage::use(const PackRow& row) {
    setProblem({});
    if (shaders())
        return desk.use(row.installedName);
    const QString installed = row.installedName;
    const PackInfo info = row.pack.info;
    auto choose = [this, info](const QString& name) {
        change([&](PackSelection::Choice& edited) { book.use(info, name, edited); });
    };
    if (!installed.isEmpty()) {
        choose(installed);
        return;
    }
    adding = true;
    updateStatus();
    const QString dir = book.gameDir;
    QPointer<PacksPage> page(this);
    QThreadPool::globalInstance()->start([page, info, dir, choose]() {
        QString error;
        const QString name = PackSelection::install(info, dir, &error);
        QMetaObject::invokeMethod(QCoreApplication::instance(), [page, info, dir, name, error, choose]() {
            if (!page)
                return;
            page->adding = false;
            if (name.isEmpty()) {
                page->setProblem(error);
                return;
            }
            if (dir == page->book.gameDir)
                page->book.addInstalled(info, name);
            choose(name);
        }, Qt::QueuedConnection);
    });
}

void PacksPage::addFiles(const QStringList& paths) {
    checkGame();
    if (paths.isEmpty() || running || adding)
        return;
    setProblem({});
    adding = true;
    updateStatus();
    QPointer<PacksPage> page(this);
    QThreadPool::globalInstance()->start([page, paths, dir = book.gameDir]() {
        QVector<QPair<PackInfo, QString>> added;
        QStringList errors;
        for (const QString& path : paths) {
            PackInfo pack;
            QString error;
            const QString name = PackSelection::installFile(path, dir, PackBook::kIconPixels, pack, &error);
            if (!name.isEmpty())
                added.append({pack, name});
            else if (!error.isEmpty())
                errors << error;
        }
        QMetaObject::invokeMethod(QCoreApplication::instance(), [page, dir, added, errors]() {
            if (!page)
                return;
            page->adding = false;
            if (dir == page->book.gameDir) {
                for (const auto& [pack, name] : added)
                    page->book.addInstalled(pack, name);
                if (!added.isEmpty())
                    page->change([&](PackSelection::Choice& edited) {
                        for (const auto& [pack, name] : added)
                            if (pack.listed)
                                page->book.use(pack, name, edited);
                    });
            }
            if (!errors.isEmpty())
                // Two by name fit under the list; of more, only how many.
                page->setProblem(QStringList(errors.mid(0, 2)).join(QLatin1Char(' ')) + (errors.size() > 2 ? QStringLiteral(" And %1 more.").arg(errors.size() - 2) : QString()));
            page->updateStatus();
        }, Qt::QueuedConnection);
    });
}

void PacksPage::dragEnterEvent(QDragEnterEvent* event) {
    if (!shaders() && !running && !adding && !packsIn(event->mimeData()).isEmpty()) {
        list->setDropTarget(true);
        event->acceptProposedAction();
    }
}

void PacksPage::dragLeaveEvent(QDragLeaveEvent* event) {
    list->setDropTarget(false);
    event->accept();
}

void PacksPage::dropEvent(QDropEvent* event) {
    list->setDropTarget(false);
    event->acceptProposedAction();
    addFiles(packsIn(event->mimeData()));
}

void PacksPage::change(const std::function<void(PackSelection::Choice&)>& edit) {
    checkGame();
    if (running)
        return;
    PackSelection::Choice edited = PackSelection::read(book.gameDir);
    edit(edited);
    QStringList kept;
    for (const QString& name : edited.incompatible)
        if (edited.packs.contains(name))
            kept << name;
    edited.incompatible = kept;
    QString error;
    const bool saved = PackSelection::write(book.gameDir, edited, &error);
    book.choice = PackSelection::read(book.gameDir);
    showRows();
    setProblem(saved ? QString() : error);
}

void PacksPage::setProblem(const QString& message) {
    problem = message;
    updateStatus();
}

void PacksPage::updateStatus() {
    list->setLocked(running || adding);
    add->setVisible(!shaders());
    add->setEnabled(!running && !adding);
    if (shaders())
        return status->setText(running ? QStringLiteral("Change shaders in the game while it runs.") : !problem.isEmpty() ? problem : desk.status());
    status->setText(running ? QStringLiteral("Change packs in the game while it runs.")
                    : adding ? QStringLiteral("Adding the pack...")
                    : !problem.isEmpty() ? problem
                    : soon.shows() ? QStringLiteral("Looking for packs...")
                    : list->model()->rowCount() == 0 ? (search->text().trimmed().isEmpty() ? QStringLiteral("No packs. Add or drop a pack.")
                                                                                           : QStringLiteral("No matching packs."))
                    : QString());
}
