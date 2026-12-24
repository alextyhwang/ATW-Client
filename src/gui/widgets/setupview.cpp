//
// The first start. See setupview.h.
//

#include "setupview.h"

#include <QBuffer>
#include <QCoreApplication>
#include <QDesktopServices>
#include <QFileInfo>
#include <QFrame>
#include <QGridLayout>
#include <QHBoxLayout>
#include <QImageReader>
#include <QKeyEvent>
#include <QLabel>
#include <QLocale>
#include <QPainter>
#include <QPointer>
#include <QPushButton>
#include <QScrollArea>
#include <QScrollBar>
#include <QStackedWidget>
#include <QThreadPool>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>
#include <QVariantAnimation>

#include <algorithm>

#include "config/config.h"
#include "core/packs/packbook.h"
#include "core/packs/packselection.h"
#include "core/packs/packversion.h"
#include "core/versions/gameversions.h"
#include "core/versions/versiongroups.h"
#include "core/versions/versionstore.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/accentpicker.h"
#include "gui/widgets/accountplate.h"
#include "gui/widgets/launchbutton.h"
#include "gui/widgets/segmentswitch.h"
#include "gui/widgets/setupcards.h"
#include "gui/widgets/versionpanel.h"
#include "launch/launchshow.h"
#include "util/fs.h"

using namespace AtwTheme;

namespace {
constexpr int kTile = 128, kSmallTile = 64;
constexpr int kFadeMs = 160;
constexpr int kOwnShown = 40;       // of the player's own packs; the Packs tab has them all

QPushButton* button(const QString& text, bool primary) {
    QPushButton* result = new QPushButton(text);
    if (primary)
        result->setObjectName(QStringLiteral("primary"));
    result->setCursor(Qt::PointingHandCursor);
    return result;
}

QString count(int number, const QString& one, const QString& many) {
    return QStringLiteral("%1 %2").arg(QLocale(QLocale::English).toString(number), number == 1 ? one : many);
}

QString list(const QStringList& words) {
    return words.size() < 2 ? words.join(QString()) : words.mid(0, words.size() - 1).join(QStringLiteral(", ")) + QStringLiteral(" and ") + words.last();
}

// "today", "yesterday", "in March".
QString when(const QDateTime& time) {
    const qint64 days = time.date().daysTo(QDate::currentDate());
    if (days <= 0)
        return QStringLiteral("today");
    if (days == 1)
        return QStringLiteral("yesterday");
    if (days < 14)
        return QStringLiteral("%1 days ago").arg(days);
    return QStringLiteral("in ") + QLocale(QLocale::English).toString(time.date(), days < 300 ? QStringLiteral("MMMM") : QStringLiteral("MMMM yyyy"));
}

// The band behind a heading, dark enough to read on every picture.
class Band : public QFrame {
protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        painter.fillRect(rect(), QColor(0x1B, 0x1B, 0x1E, 205));
    }
};

// Shows the page as it was until the next one has come over it.
class Leaving : public QWidget {
public:
    Leaving(QWidget* over) : QWidget(over), picture(over->grab()) {
        setAttribute(Qt::WA_TransparentForMouseEvents);
        setGeometry(over->rect());
        fade.setStartValue(1.0);
        fade.setEndValue(0.0);
        fade.setDuration(kFadeMs);
        fade.setEasingCurve(QEasingCurve::OutCubic);
        connect(&fade, &QVariantAnimation::valueChanged, this, QOverload<>::of(&QWidget::update));
        connect(&fade, &QVariantAnimation::finished, this, &QObject::deleteLater);
        QWidget::show();
        raise();
        fade.start();
    }

protected:
    void paintEvent(QPaintEvent*) override {
        QPainter painter(this);
        painter.setOpacity(fade.currentValue().toReal());
        painter.drawPixmap(0, 0, picture);
    }

private:
    QPixmap picture;
    QVariantAnimation fade;
};

QScrollArea* scroller(QWidget* page) {
    QScrollArea* scroll = new QScrollArea();
    scroll->setObjectName(QStringLiteral("pageScroll"));
    scroll->setFrameShape(QFrame::NoFrame);
    scroll->setWidgetResizable(true);
    scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    scroll->setFocusPolicy(Qt::NoFocus);
    scroll->viewport()->setAutoFillBackground(false);
    if (page) {
        scroll->setWidget(page);
        page->setAutoFillBackground(false);
    }
    return scroll;
}

QLabel* label(const QString& text, const QString& name) {
    QLabel* result = new QLabel(text);
    result->setObjectName(name);
    return result;
}

QPixmap pictureFrom(const QByteArray& bytes) {
    QBuffer buffer(const_cast<QByteArray*>(&bytes));
    QImageReader reader(&buffer);
    const QSize size = reader.size();
    if (size.isValid() && (size.width() > 4096 || size.height() > 4096))
        return {};
    if (size.width() > 192)
        reader.setScaledSize(size.scaled(144, 144, Qt::KeepAspectRatioByExpanding));
    return QPixmap::fromImage(reader.read());
}

QString gameDir(const Config& config, const QString& version) {
    return GameVersions::gameDirectory(config, GameVersions::find(version));
}

// The pack code works for one version at a time (PackVersion); the launcher's own pages set it again when they show.
struct ForVersion {
    explicit ForVersion(const QString& version) : before(PackVersion::current().name) { PackVersion::setCurrent(version); }
    ~ForVersion() { PackVersion::setCurrent(before); }
    QString before;
};
}

SetupView::SetupView(Mode mode, Config& config, AccountPlate* account, VersionStore* versions, QWidget* parent)
    : QWidget(parent), mode(mode), config(config), account(account), versions(versions), importer(new Importer(this)),
      shop(new PackShop(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/modrinth")), this)) {
    places = Import::places(config);
    pages = new QStackedWidget();
    pages->setObjectName(QStringLiteral("pageStack"));
    QVBoxLayout* root = new QVBoxLayout(this);
    root->setContentsMargins(0, 0, 0, 0);
    root->addWidget(pages);

    buildTakeover();
    if (mode == Mode::FirstStart) {
        buildColor();
        buildSignIn();
        buildVersions();
        buildPacks();
        buildReady();
    }
    connect(AccentController::instance(), &AccentController::changed, this, &SetupView::refreshTiles);
    refreshTiles();

    QPointer<SetupView> self(this);
    QThreadPool::globalInstance()->start([self]() {
        auto tell = [self](const FoundGames::Found& result) {
            QMetaObject::invokeMethod(QCoreApplication::instance(), [self, result]() {
                if (self)
                    self->foundAll(result);
            });
        };
        FoundGames::Found result = FoundGames::search();
        tell(result);
        if (result.worlds.isEmpty())
            return;
        FoundGames::measure(result);
        tell(result);
    });

    if (mode == Mode::ImportOnly) {
        show(Takeover);
        return;
    }
    connect(account, &AccountPlate::refreshed, this, [this]() {
        if (current == SignIn && this->account->isSignedIn())
            show(Versions);
    });
    connect(versions, &VersionStore::changed, this, [this]() {
        tellDownloads();
        if (current == Versions)
            fillVersions();
    });
    connect(shop, &PackShop::offers, this, [this](const QString& version, const QVector<PackOffer>& list) {
        asking.remove(version);
        offers[version] = list;
        if (current == Packs && version == packVersion)
            showPacks(version);
    });
    connect(shop, &PackShop::pictureCame, this, [this](const QString& project, const QByteArray& bytes) {
        const QPixmap picture = pictureFrom(bytes);
        if (picture.isNull())
            return;
        pictures[project] = picture;
        if (PackCard* card = packCards.value(project))
            card->setPicture(picture);
    });
    connect(shop, &PackShop::fetched, this, [this](const QString& version, const QString& project, const QString& name) {
        arriving.removeAll(version + '/' + project);
        if (name.isEmpty())
            emit message(QStringLiteral("One resource pack couldn't be downloaded. The Packs tab has more."), true);
        else
            usePack(version, name);
        fillReady();
    });
    connect(importer, &Importer::worldProgress, this, [this](qint64 done, qint64 total) {
        worldWords = QStringLiteral("Copying your worlds, %1%").arg(total > 0 ? int(done * 100 / total) : 0);
        fillReady();
    });
    show(Color);
}

SetupView::~SetupView() = default;

// ---- The frame of a page ----

SetupView::Sheet& SetupView::sheet(Page page, bool large, const QString& title, const QString& body, const QString& skip, const QString& next) {
    Sheet& s = sheets[page];
    s.page = new QWidget();
    QVBoxLayout* root = new QVBoxLayout(s.page);
    root->setContentsMargins(0, 0, 0, 0);
    root->setSpacing(0);
    root->addSpacing(12);

    QLabel* tile = new QLabel();
    const int size = large ? kTile : kSmallTile;
    tile->setFixedSize(size, size);
    tile->setAccessibleName(QStringLiteral("ATW Client"));
    tiles << tile;
    s.title = label(title, QStringLiteral("setupTitle"));
    s.body = label(body, QStringLiteral("setupBody"));
    s.body->setWordWrap(true);

    QFrame* card = new QFrame();
    card->setObjectName(QStringLiteral("card"));
    QVBoxLayout* inside = new QVBoxLayout(card);
    inside->setContentsMargins(Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding - 2);
    inside->setSpacing(12);
    if (large) {
        // The tile overlaps the header split the way LAUNCH does.
        root->addWidget(tile, 0, Qt::AlignHCenter);
        root->addSpacing(28);
        inside->addWidget(s.title);
        inside->addWidget(s.body);
    } else {
        Band* band = new Band();
        QHBoxLayout* row = new QHBoxLayout(band);
        row->setContentsMargins(12, 10, 14, 10);
        row->setSpacing(14);
        QVBoxLayout* words = new QVBoxLayout();
        words->setSpacing(4);
        words->addStretch();
        words->addWidget(s.title);
        words->addWidget(s.body);
        words->addStretch();
        row->addWidget(tile);
        row->addLayout(words, 1);
        root->addWidget(band);
        root->addSpacing(12);
    }
    root->addWidget(card, 1);

    s.content = new QVBoxLayout();
    s.content->setSpacing(6);
    inside->addLayout(s.content, 1);
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setSpacing(10);
    s.blocks = new StepBlocks();
    s.back = button(QStringLiteral("Back"), false);
    s.skip = button(skip, false);
    s.next = button(next, true);
    s.skip->setVisible(!skip.isEmpty());
    footer->addWidget(s.blocks, 0, Qt::AlignVCenter);
    footer->addStretch();
    footer->addWidget(s.back);
    footer->addWidget(s.skip);
    footer->addWidget(s.next);
    inside->addLayout(footer);
    connect(s.back, &QPushButton::clicked, this, [this]() { mode == Mode::ImportOnly ? emit finished() : go(-1); });
    pages->addWidget(s.page);
    return s;
}

QVector<SetupView::Page> SetupView::plan() const {
    if (mode == Mode::ImportOnly)
        return {Takeover};
    QVector<Page> all{Color};
    if (found.anything())
        all << Takeover;
    if (!account->isSignedIn() || current == SignIn)
        all << SignIn;
    if (GameVersions::all().size() > 1)
        all << Versions;
    // Nothing of one's own and no internet: no such page.
    bool any = false;
    for (const QString& version : picked)
        any |= !offers.contains(version) || !offers.value(version).isEmpty();
    if (any || picked.isEmpty() || !own.entries().isEmpty())
        all << Packs;
    return all << Ready;
}

void SetupView::show(Page page) {
    if (sheets[page].page != pages->currentWidget() && isVisible() && !LaunchShow::reducedMotion())
        new Leaving(this);
    current = page;
    const QVector<Page> all = plan();
    Sheet& s = sheets[page];
    s.blocks->setStep(int(all.indexOf(page)), int(all.size()));
    s.blocks->setVisible(all.size() > 1);
    s.back->setVisible(all.indexOf(page) > 0 || mode == Mode::ImportOnly);
    switch (page) {
    case Takeover: fillTakeover(); break;
    case Versions: fillVersions(); break;
    case Packs: fillPacks(); break;
    case Ready: fillReady(); break;
    default: break;
    }
    pages->setCurrentWidget(s.page);
    s.next->setFocus(Qt::OtherFocusReason);
}

void SetupView::go(int by) {
    const QVector<Page> all = plan();
    const int to = int(all.indexOf(current)) + by;
    if (to >= 0 && to < all.size())
        show(all[to]);
}

// Enter presses the blue button from everywhere, Escape goes back.
void SetupView::keyPressEvent(QKeyEvent* event) {
    Sheet& s = sheets[current];
    if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter) {
        QPushButton* focused = qobject_cast<QPushButton*>(focusWidget());
        (focused && focused->isVisible() ? focused : s.next)->click();
    } else if (event->key() == Qt::Key_Escape && s.back->isVisible()) {
        s.back->click();
    } else {
        QWidget::keyPressEvent(event);
    }
}

void SetupView::refreshTiles() {
    const qreal dpr = devicePixelRatioF();
    for (QLabel* tile : tiles) {
        QPixmap pixmap = appTile().scaled(tile->size() * dpr, Qt::KeepAspectRatio, Qt::SmoothTransformation);
        pixmap.setDevicePixelRatio(dpr);
        tile->setPixmap(pixmap);
    }
}

// ---- 1: color ----

void SetupView::buildColor() {
    Sheet& s = sheet(Color, true, QStringLiteral("Welcome! Pick your color"), QStringLiteral("You can change it later in the Game tab."), {}, QStringLiteral("Continue"));
    AccentPicker* picker = new AccentPicker(AccentPicker::Layout::Grid);
    connect(picker, &AccentPicker::picked, this, [](const QString& id) { AccentController::instance()->preview(id); });
    s.content->addWidget(picker);
    s.content->addStretch();
    connect(s.next, &QPushButton::clicked, this, [this]() {
        if (!AccentController::instance()->choose(accent().id))
            emit saveFailed();
        if (searched)
            return go(1);
        // The search takes a moment on a full computer. It is not worth more than a few seconds.
        waiting = true;
        sheets[Color].next->setEnabled(false);
        sheets[Color].next->setText(QStringLiteral("One moment"));
        QTimer::singleShot(5000, this, [this]() {
            if (waiting)
                foundAll(found);
        });
    });
}

// ---- 2: what is here already ----

void SetupView::foundAll(const FoundGames::Found& result) {
    // The second answer only adds how large the worlds are.
    if (!imported)
        found = result;
    searched = true;
    if (picked.isEmpty() && mode == Mode::FirstStart)
        fillVersions();
    if (waiting) {
        waiting = false;
        sheets[Color].next->setEnabled(true);
        sheets[Color].next->setText(QStringLiteral("Continue"));
        go(1);
    } else if (current == Takeover) {
        fillTakeover();
    }
}

void SetupView::buildTakeover() {
    const bool alone = mode == Mode::ImportOnly;
    Sheet& s = sheet(Takeover, false, QStringLiteral("Looking around"), QString(), alone ? QString() : QStringLiteral("Skip"), QStringLiteral("Bring it over"));
    badges = new QHBoxLayout();
    badges->setSpacing(8);
    s.content->addLayout(badges);
    s.content->addSpacing(6);
    optionsRow = new ImportRow(QStringLiteral("Options and key binds"), true);
    lunarRow = new ImportRow(QStringLiteral("Lunar profiles and mod settings"), true);
    serversRow = new ImportRow(QStringLiteral("Servers"), true);
    packsRow = new ImportRow(QStringLiteral("Resource packs"), true);
    worldsRow = new ImportRow(QStringLiteral("Worlds"), false);
    for (ImportRow* row : {optionsRow, lunarRow, serversRow, packsRow, worldsRow}) {
        s.content->addWidget(row);
        row->hide();
        connect(row, &ImportRow::switched, this, [this]() {
            asked = false;
            fillTakeover();
        });
    }
    s.content->addStretch();
    connect(s.skip, &QPushButton::clicked, this, [this]() { go(1); });
    connect(s.next, &QPushButton::clicked, this, &SetupView::takeOver);
    connect(importer, &Importer::settled, this, [this](const Import::Result& result) {
        for (const QString& problem : result.problems)
            emit message(problem, true);
        if (this->mode != Mode::ImportOnly) {
            // The options say now which packs are in use.
            chosen.clear();
            if (current == Packs)
                fillPacks();
            return fillReady();
        }
        if (importer->copying())
            return;
        emit message(QStringLiteral("Done. Your things are in ATW now."), false);
        emit finished();
    });
    connect(importer, &Importer::finished, this, [this](const Import::Result& result) {
        worldWords = result.worlds > 0 ? count(result.worlds, QStringLiteral("world"), QStringLiteral("worlds")) + QStringLiteral(" copied") : QString();
        for (const QString& problem : result.problems)
            emit message(problem, true);
        if (this->mode != Mode::ImportOnly)
            return fillReady();
        if (result.worlds > 0) {
            emit message(QStringLiteral("Done. Your things are in ATW now."), false);
            emit finished();
        }
    });
    connect(importer, &Importer::worldProgress, this, [this](qint64 done, qint64 total) {
        if (this->mode == Mode::ImportOnly)
            sheets[Takeover].next->setText(QStringLiteral("Copying %1%").arg(total > 0 ? int(done * 100 / total) : 0));
    });
}

void SetupView::fillTakeover() {
    Sheet& s = sheets[Takeover];
    while (QLayoutItem* item = badges->takeAt(0)) {
        if (item->widget())
            item->widget()->deleteLater();
        delete item;
    }
    QStringList names;
    for (const FoundGames::Kind kind : found.kinds) {
        // Three fit beside each other. Other launchers count when there is none of these.
        if (kind == FoundGames::Kind::Other && !names.isEmpty())
            continue;
        badges->addWidget(new FoundBadge(kind));
        names << (kind == FoundGames::Kind::Other ? QStringLiteral("games") : FoundBadge::name(kind));
    }
    if (!found.anything()) {
        s.title->setText(searched ? QStringLiteral("Nothing to bring over") : QStringLiteral("Looking around"));
        s.body->setText(searched ? QStringLiteral("There is no Minecraft, Lunar or Badlion on this computer yet.") : QStringLiteral("This takes a moment."));
        s.next->setEnabled(false);
        return;
    }
    s.title->setText(QStringLiteral("We found your ") + (names.size() > 2 ? QStringLiteral("games") : list(names)));
    s.body->setText(asked ? QStringLiteral("This takes the place of settings you changed in ATW. They are kept in data/replaced.")
                          : QStringLiteral("Bring your things over and play as you are used to. Your old folders stay as they are."));

    optionsRow->setVisible(!found.games.isEmpty());
    if (!found.games.isEmpty()) {
        const FoundGames::Game& game = found.games.first();
        optionsRow->setDetail(QStringLiteral("From %1, played %2").arg(game.name, when(game.played)));
    }
    lunarRow->setVisible(!found.lunarProfiles.isEmpty());
    QStringList profiles = found.lunarProfiles.mid(0, 3);
    if (found.lunarProfiles.size() > 3)
        profiles << QStringLiteral("%1 more").arg(found.lunarProfiles.size() - 3);
    lunarRow->setDetail(list(profiles));
    serversRow->setVisible(found.servers > 0);
    serversRow->setDetail(count(found.servers, QStringLiteral("server"), QStringLiteral("servers")));
    packsRow->setVisible(found.packs > 0);
    packsRow->setDetail(count(found.packs, QStringLiteral("pack"), QStringLiteral("packs")) + QStringLiteral(". What you use stays on"));
    worldsRow->setVisible(!found.worlds.isEmpty());
    const QString size = VersionPanel::size(found.worldBytes);
    worldsRow->setDetail(count(int(found.worlds.size()), QStringLiteral("world"), QStringLiteral("worlds")) + (size.isEmpty() ? QString() : QStringLiteral(", ") + size)
                         + QStringLiteral(". Copies them, which takes room"));
    bool any = false;
    for (ImportRow* row : {optionsRow, lunarRow, serversRow, packsRow, worldsRow})
        any |= !row->isHidden() && row->isOn();
    s.next->setText(imported ? QStringLiteral("Continue") : asked ? QStringLiteral("Replace them") : QStringLiteral("Bring it over"));
    s.next->setEnabled(any && !importer->settling() && !importer->copying());
}

void SetupView::takeOver() {
    if (imported)
        return go(1);
    // At the first start everything here is as the package came. Later the player may have changed something.
    if (mode == Mode::ImportOnly && !asked && Import::changed(places)) {
        asked = true;
        return fillTakeover();
    }
    if (mode == Mode::ImportOnly && PackSelection::gameRunning(FS::getPackageRoot()))
        return emit message(QStringLiteral("Close the game first."), true);
    auto on = [](ImportRow* row) { return !row->isHidden() && row->isOn(); };
    Import::Choice choice;
    choice.options = on(optionsRow);
    choice.lunar = on(lunarRow);
    choice.servers = on(serversRow);
    choice.packs = on(packsRow);
    choice.worlds = on(worldsRow);
    imported = true;
    importer->start(found, choice, places);
    if (mode == Mode::FirstStart)
        return go(1);
    sheets[Takeover].next->setEnabled(false);
    sheets[Takeover].next->setText(QStringLiteral("Copying"));
}

// ---- 3: sign-in ----

void SetupView::buildSignIn() {
    Sheet& s = sheet(SignIn, true, QStringLiteral("Sign in to play online"),
                     QStringLiteral("Your browser opens and you sign in with the Microsoft account that owns Minecraft. You do this once."),
                     QStringLiteral("Later"), QStringLiteral("Sign in with Microsoft"));
    s.content->addStretch();
    // Large and in the middle, not in the row of small ones.
    s.next->setFixedHeight(56);
    s.next->setMinimumWidth(320);
    s.content->addWidget(s.next, 0, Qt::AlignHCenter);
    s.content->addStretch();
    QFrame* note = new QFrame();
    note->setObjectName(QStringLiteral("setupNote"));
    QHBoxLayout* row = new QHBoxLayout(note);
    row->setContentsMargins(14, 10, 10, 10);
    row->setSpacing(12);
    QLabel* words = label(QStringLiteral("No Minecraft yet? You buy it once and own it for good."), QStringLiteral("setupBody"));
    words->setWordWrap(true);
    QPushButton* buy = button(QStringLiteral("minecraft.net"), false);
    buy->setAccessibleName(QStringLiteral("Open minecraft.net in the browser"));
    connect(buy, &QPushButton::clicked, this, []() { QDesktopServices::openUrl(QUrl(QStringLiteral("https://www.minecraft.net/get-minecraft"))); });
    row->addWidget(words, 1);
    row->addWidget(buy);
    s.content->addWidget(note);
    connect(s.skip, &QPushButton::clicked, this, [this]() { go(1); });
    connect(s.next, &QPushButton::clicked, account, &AccountPlate::promptSignInIfSignedOut);
}

// ---- 4: versions ----

void SetupView::buildVersions() {
    Sheet& s = sheet(Versions, false, QStringLiteral("What do you want to play?"),
                     QStringLiteral("They download while you go on. You can get more at any time."), {}, QStringLiteral("Continue"));
    QWidget* box = new QWidget();
    QVBoxLayout* column = new QVBoxLayout(box);
    column->setContentsMargins(0, 0, 0, 0);
    QGridLayout* grid = new QGridLayout();
    grid->setContentsMargins(0, 0, 0, 0);
    grid->setHorizontalSpacing(0);
    grid->setVerticalSpacing(3);
    grid->setColumnStretch(0, 1);
    grid->setColumnStretch(1, 1);
    column->addLayout(grid);
    column->addStretch();
    // In the order they came out, as in the version panel.
    QStringList ids;
    for (const GameVersions::Version& version : GameVersions::all())
        ids.prepend(version.id);
    const QVector<GameVersions::Group> groups = GameVersions::groups(ids);
    for (int i = 0; i < groups.size(); ++i) {
        VersionCard* card = new VersionCard(groups[i].id);
        const bool classic = groups[i].versions.contains(QLatin1String(GameVersions::kClassic));
        card->setVersion(classic ? QLatin1String(GameVersions::kClassic) : groups[i].versions.last(), {});
        if (classic)
            grid->addWidget(card, 0, 0, 1, 2);
        else
            grid->addWidget(card, 1 + (i - 1) / 2, (i - 1) % 2);
        cards << card;
        connect(card, &QAbstractButton::clicked, this, [this, card, classic](bool on) {
            if (classic)
                card->setChecked(true);     // it is inside the package
            else if (on)
                picked << card->version();
            else
                picked.removeAll(card->version());
            tellSize();
        });
    }
    s.content->setContentsMargins(-ChoiceCard::kRoom, 0, -ChoiceCard::kRoom, 0);
    s.content->addWidget(scroller(box), 1);
    sizeLabel = label(QString(), QStringLiteral("fieldValue"));
    sizeLabel->setContentsMargins(ChoiceCard::kRoom, 0, 0, 0);
    s.content->addWidget(sizeLabel);
    connect(s.next, &QPushButton::clicked, this, &SetupView::startDownloads);
}

void SetupView::fillVersions() {
    const QString classic = QLatin1String(GameVersions::kClassic), last = found.lastVersion;
    if (picked.isEmpty() && searched) {
        // What was played last, as exactly as this package has it; for somebody new the newest.
        QString first;
        for (VersionCard* card : cards)
            for (const GameVersions::Version& version : GameVersions::all())
                if (version.id == last && GameVersions::groupOf(card->version()) == GameVersions::groupOf(last))
                    card->setVersion(version.id, {});
        for (VersionCard* card : cards)
            if (!last.isEmpty() && GameVersions::groupOf(card->version()) == GameVersions::groupOf(last))
                first = card->version();
        if (first.isEmpty() && last.isEmpty())
            picked << classic << GameVersions::all().first().id;
        else
            picked << (first.isEmpty() ? classic : first) << classic;
        picked.removeDuplicates();
        emit versionPicked(picked.first());
    }
    for (VersionCard* card : cards) {
        const QString& id = card->version();
        const QString size = VersionPanel::size(versions->missingBytes(id));
        const VersionStore::State state = versions->state(id);
        QString words = id == classic ? QStringLiteral("Made for PvP. Comes with ATW")
            : state == VersionStore::State::Ready ? QStringLiteral("Ready to play")
            : state != VersionStore::State::Missing ? QStringLiteral("On its way")
            : !size.isEmpty() ? size : GameVersions::updateName(id);
        if (!last.isEmpty() && GameVersions::groupOf(id) == GameVersions::groupOf(last))
            words = id == classic ? QStringLiteral("Your last one. Comes with ATW") : QStringLiteral("Your last one") + (size.isEmpty() ? QString() : QStringLiteral(", ") + size);
        card->setVersion(id, words);
        card->setChecked(picked.contains(id) || id == classic);
    }
    tellSize();
}

void SetupView::tellSize() {
    qint64 bytes = 0;
    int coming = 0;
    bool known = true;
    for (const QString& id : picked)
        if (versions->state(id) != VersionStore::State::Ready) {
            ++coming;
            bytes += versions->missingBytes(id);
            known &= versions->missingBytes(id) > 0;
        }
    sizeLabel->setText(coming == 0 ? QStringLiteral("Nothing to download")
                       : known ? QStringLiteral("About %1 to download").arg(VersionPanel::size(bytes))
                               : count(coming, QStringLiteral("version"), QStringLiteral("versions")) + QStringLiteral(" to download"));
}

void SetupView::startDownloads() {
    for (const QString& id : picked) {
        if (versions->state(id) == VersionStore::State::Missing)
            versions->install(id);
        if (!offers.contains(id) && !asking.contains(id)) {
            asking.insert(id);
            shop->look(id);
        }
    }
    // One that was taken back again.
    for (VersionCard* card : cards)
        if (!picked.contains(card->version()))
            versions->cancel(card->version());
    if (picked.isEmpty())
        picked << QLatin1String(GameVersions::kClassic);
    emit versionPicked(picked.first());
    tellDownloads();
    go(1);
}

void SetupView::tellDownloads() {
    // The one that is running, else the one the game starts with.
    QString shows;
    for (const QString& id : picked)
        if (versions->state(id) == VersionStore::State::Loading)
            shows = id;
    qreal done = 1;
    QString words;
    if (!shows.isEmpty()) {
        const VersionStore::Progress progress = versions->progress(shows);
        done = progress.total > 0 ? qBound<qreal>(0, qreal(progress.done) / qreal(progress.total), 1) : 0;
        words = QStringLiteral("%1 %2%").arg(progress.words).arg(int(done * 100));
    }
    for (DownloadBar* bar : bars) {
        if (shows.isEmpty())
            bar->hide();
        else
            bar->tell(shows, done, words);
    }
    if (!launch || picked.isEmpty())
        return;
    const QString& first = picked.first();
    const VersionStore::State state = versions->state(first);
    const bool loading = state == VersionStore::State::Loading || state == VersionStore::State::Waiting;
    const VersionStore::Progress progress = versions->progress(first);
    const qreal part = progress.total > 0 ? qBound<qreal>(0, qreal(progress.done) / qreal(progress.total), 1) : 0;
    launch->setVersion(first, first == QLatin1String(GameVersions::kClassic) ? QStringLiteral("The original") : GameVersions::updateName(first));
    launch->setProgress(loading ? part : -1, loading ? QStringLiteral("%1 %2%").arg(progress.words).arg(int(part * 100)) : QString());
}

// ---- 5: resource packs ----

void SetupView::buildPacks() {
    Sheet& s = sheet(Packs, false, QStringLiteral("Pick a look"), QStringLiteral("Resource packs change how the game looks. You can change them at any time."),
                     {}, QStringLiteral("Continue"));
    DownloadBar* bar = new DownloadBar();
    bars << bar;
    bar->hide();
    s.content->addWidget(bar);
    packSwitchRow = new QWidget();
    QHBoxLayout* row = new QHBoxLayout(packSwitchRow);
    row->setContentsMargins(0, 2, 0, 2);
    s.content->addWidget(packSwitchRow);
    packScroll = scroller(nullptr);
    s.content->addWidget(packScroll, 1);
    connect(s.next, &QPushButton::clicked, this, [this]() {
        takePacks();
        go(1);
    });
}

void SetupView::fillPacks() {
    delete packSwitch;
    packSwitch = nullptr;
    // More than a handful would not fit beside each other; the Packs tab has all of them.
    const QStringList names = picked.mid(0, 4);
    if (names.size() > 1) {
        packSwitch = new SegmentSwitch(names);
        packSwitchRow->layout()->addWidget(packSwitch);
        connect(packSwitch, &SegmentSwitch::picked, this, [this, names](int index) { showPacks(names[index]); });
    }
    packSwitchRow->setVisible(names.size() > 1);
    if (!names.contains(packVersion))
        packVersion = names.value(0, QLatin1String(GameVersions::kClassic));
    if (packSwitch)
        packSwitch->setCurrent(int(names.indexOf(packVersion)));
    showPacks(packVersion);
    own.clear();
    scanner.start(gameDir(config, QLatin1String(GameVersions::kClassic)), FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/packs.bin")), PackBook::kIconPixels, this,
                  [this](const QVector<FoundPack>& packs) {
                      for (const FoundPack& pack : packs)
                          own.add(pack);
                  },
                  [this]() {
                      if (current == Packs)
                          showPacks(packVersion);
                  });
}

void SetupView::showPacks(const QString& version) {
    const bool same = version == packVersion;
    const int at = same && packScroll->widget() ? packScroll->verticalScrollBar()->value() : 0;
    packVersion = version;
    packCards.clear();
    const ForVersion chosenVersion(version);
    const QString folder = PackPlaces::gameFolder(gameDir(config, version));
    if (!chosen.contains(version) && !importer->settling()) {
        // What the options name is in use already: from the import, or ATW's own pack.
        QStringList used;
        for (const QString& name : PackSelection::read(gameDir(config, version)).packs)
            used << folder + '/' + name;
        chosen[version] = used;
    }

    QWidget* box = new QWidget();
    QVBoxLayout* column = new QVBoxLayout(box);
    column->setContentsMargins(0, 0, 0, 0);
    column->setSpacing(3);
    auto header = [&](const QString& text) {
        QLabel* words = label(text, QStringLiteral("fieldValue"));
        words->setContentsMargins(ChoiceCard::kRoom, column->count() ? 8 : 0, 0, 2);
        column->addWidget(words);
    };
    auto add = [&](const QString& key, const QString& title, const QString& words) {
        PackCard* card = new PackCard(title, words);
        card->setChecked(chosen[version].contains(key));
        connect(card, &QAbstractButton::toggled, this, [this, version, key](bool on) {
            chosen[version].removeAll(key);
            if (on)
                chosen[version] << key;
        });
        column->addWidget(card);
        packCards[key] = card;
        return card;
    };

    if (importer->settling()) {
        header(QStringLiteral("Bringing your things over"));
        column->addStretch();
        packScroll->setWidget(box);
        return;
    }

    QVector<const PackCatalog::Entry*> fits;
    for (const PackCatalog::Entry& entry : own.entries())
        if (entry.pack.info.listed && PackBook::compatible(entry.pack.info) && entry.pack.place != QLatin1String("Downloads"))
            fits << &entry;
    auto keyOf = [&](const PackCatalog::Entry* entry) {
        // The copy in this version's folder stands for the pack, whichever was found first. The import may have put it there.
        for (const QString& path : QStringList{entry->pack.info.path} + entry->otherPaths) {
            const QString here = folder + path.mid(path.lastIndexOf('/'));
            if (path == here || chosen[version].contains(path))
                return path;
            if (chosen[version].contains(here) && (entry->pack.info.folder || QFileInfo(here).size() == entry->pack.info.size))
                return here;
        }
        return entry->pack.info.path;
    };
    std::stable_sort(fits.begin(), fits.end(), [&](const PackCatalog::Entry* a, const PackCatalog::Entry* b) {
        return chosen[version].contains(keyOf(a)) > chosen[version].contains(keyOf(b));
    });
    if (!fits.isEmpty())
        header(QStringLiteral("Your packs"));
    for (const PackCatalog::Entry* entry : fits.mid(0, kOwnShown)) {
        const PackInfo& info = entry->pack.info;
        PackCard* card = add(keyOf(entry), PackText::plain(PackText::displayName(info.fileName())),
                             (entry->pack.place == QLatin1String("ATW Client") || keyOf(entry).startsWith(folder + '/') ? QStringLiteral("In ATW") : QStringLiteral("From ") + entry->pack.place)
                                 + (info.folder ? QString() : QStringLiteral(", ") + VersionPanel::size(info.size)));
        QPixmap icon;
        if (icon.loadFromData(info.icon))
            card->setPicture(icon);
    }
    if (fits.size() > kOwnShown)
        header(QStringLiteral("%1 more are in the Packs tab.").arg(fits.size() - kOwnShown));

    const QVector<PackOffer> list = offers.value(version);
    if (!list.isEmpty())
        header(QStringLiteral("Popular for ") + version);
    for (const PackOffer& offer : list) {
        PackCard* card = add(offer.project, offer.title, QStringLiteral("By %1, %2").arg(offer.author, VersionPanel::size(offer.size)));
        if (pictures.contains(offer.project))
            card->setPicture(pictures[offer.project]);
        else
            shop->askPicture(offer);
    }
    if (list.isEmpty() && asking.contains(version))
        header(QStringLiteral("Looking for popular packs"));
    column->addStretch();
    packScroll->setWidget(box);
    box->setAutoFillBackground(false);
    box->show();
    packScroll->verticalScrollBar()->setValue(at);
}

void SetupView::takePacks() {
    if (importer->settling())
        return;
    for (const QString& version : picked) {
        if (!chosen.contains(version))
            continue;
        const ForVersion chosenVersion(version);
        const QString dir = gameDir(config, version), folder = PackPlaces::gameFolder(dir);
        PackSelection::Choice choice = PackSelection::read(dir);
        const PackSelection::Choice before = choice;
        for (const QString& name : before.packs)
            if (!chosen[version].contains(folder + '/' + name))
                PackBook::remove(choice, name);
        for (const QString& key : chosen[version]) {
            const QVector<PackOffer> list = offers.value(version);
            const auto offer = std::find_if(list.begin(), list.end(), [&](const PackOffer& each) { return each.project == key; });
            if (offer != list.end()) {
                if (!arriving.contains(version + '/' + key)) {
                    arriving << version + '/' + key;
                    shop->fetch(version, *offer, folder);
                }
                continue;
            }
            // One that is there, but was not in use.
            const QString there = key.mid(folder.size() + 1);
            if (key.startsWith(folder + '/') && !choice.packs.contains(there))
                PackBook::use(choice, there, true);
            for (const PackCatalog::Entry& entry : own.entries())
                if (!key.startsWith(folder + '/') && (entry.pack.info.path == key || entry.otherPaths.contains(key))) {
                    QString error;
                    PackInfo pack = entry.pack.info;
                    pack.path = key;
                    const QString name = PackSelection::install(pack, dir, &error);
                    if (name.isEmpty())
                        emit message(error, true);
                    else if (!choice.packs.contains(name))
                        PackBook::use(choice, name, true);
                    break;
                }
        }
        if (!(choice == before)) {
            QString error;
            if (!PackSelection::write(dir, choice, &error))
                emit message(error, true);
        }
        chosen.remove(version);         // coming back reads what is in use then
    }
}

// A pack that was downloaded goes on top of the others.
void SetupView::usePack(const QString& version, const QString& fileName) {
    const ForVersion chosenVersion(version);
    const QString dir = gameDir(config, version);
    PackSelection::Choice choice = PackSelection::read(dir);
    PackInfo pack;
    pack.path = PackPlaces::gameFolder(dir) + '/' + fileName;
    if (PackReader::stat(pack))
        PackReader::read(pack, 16);
    PackBook::use(choice, fileName, PackBook::compatible(pack));
    QString error;
    if (!PackSelection::write(dir, choice, &error))
        emit message(error, true);
}

// ---- 6: ready ----

void SetupView::buildReady() {
    Sheet& s = sheet(Ready, false, QStringLiteral("Ready to play"), QString(), {}, QStringLiteral("Open the launcher"));
    s.next->setObjectName(QString());       // the blue one is LAUNCH
    s.content->addStretch();
    launch = new LaunchButton();
    connect(launch, &QAbstractButton::clicked, this, &SetupView::launchRequested);
    s.content->addWidget(launch, 0, Qt::AlignHCenter);
    s.content->addSpacing(14);
    summary = new QVBoxLayout();
    summary->setSpacing(6);
    s.content->addLayout(summary);
    s.content->addStretch();
    DownloadBar* bar = new DownloadBar();
    bars << bar;
    bar->hide();
    s.content->addWidget(bar);
    connect(s.next, &QPushButton::clicked, this, &SetupView::finished);
}

void SetupView::fillReady() {
    if (!launch || current != Ready)
        return;
    Sheet& s = sheets[Ready];
    s.title->setText(account->isSignedIn() ? QStringLiteral("Ready, %1!").arg(account->accountName()) : QStringLiteral("Ready to play"));
    const bool here = picked.isEmpty() || versions->state(picked.first()) == VersionStore::State::Ready;
    s.body->setText(here ? QStringLiteral("Press LAUNCH.") : QStringLiteral("Press LAUNCH now. The game starts by itself when the download is done."));
    while (QLayoutItem* item = summary->takeAt(0)) {
        delete item->widget();
        delete item;
    }
    QStringList lines;
    if (!account->isSignedIn())
        lines << QStringLiteral("Not signed in, so you can only play alone for now.");
    if (importer->settling())
        lines << QStringLiteral("Bringing your things over");
    if (!worldWords.isEmpty())
        lines << worldWords;
    if (!arriving.isEmpty())
        lines << count(int(arriving.size()), QStringLiteral("resource pack"), QStringLiteral("resource packs")) + QStringLiteral(" on the way");
    for (const QString& line : lines) {
        QLabel* words = label(line, QStringLiteral("setupBody"));
        words->setAlignment(Qt::AlignHCenter);
        summary->addWidget(words);
    }
    launch->setEnabled(!importer->settling());
    tellDownloads();
    if (!launch->hasFocus() && !s.next->hasFocus())
        launch->setFocus(Qt::OtherFocusReason);
}
