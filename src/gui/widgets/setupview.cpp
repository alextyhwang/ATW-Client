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
#include <QThread>
#include <QThreadPool>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>

#include <algorithm>

#include "auth/accountsession.h"
#include "auth/passworddialog.h"
#include "auth/signinpanel.h"
#include "config/config.h"
#include "core/onboard/programicons.h"
#include "core/packs/packbook.h"
#include "core/packs/packselection.h"
#include "core/packs/packversion.h"
#include "core/look/facestore.h"
#include "core/versions/gameversions.h"
#include "core/versions/versiongroups.h"
#include "core/versions/versionstore.h"
#include "gui/pages/skinpage.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/accentpicker.h"
#include "gui/widgets/accountplate.h"
#include "gui/widgets/passage.h"
#include "gui/widgets/segmentswitch.h"
#include "gui/widgets/setupcards.h"
#include "gui/widgets/setupheader.h"
#include "gui/widgets/versionpanel.h"
#include "util/fs.h"

using namespace AtwTheme;

namespace {
constexpr int kRenewMs = 6000;      // how long the page waits for a new token once the password was right
constexpr int kWidest = 700;         // a wider window has the setup in its middle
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

QImage pictureFrom(const QByteArray& bytes) {
    QBuffer buffer(const_cast<QByteArray*>(&bytes));
    QImageReader reader(&buffer);
    const QSize size = reader.size();
    if (size.isValid() && (size.width() > 4096 || size.height() > 4096))
        return {};
    if (size.width() > 192)
        reader.setScaledSize(size.scaled(144, 144, Qt::KeepAspectRatioByExpanding));
    return reader.read();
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
      shop(new PackShop(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/modrinth")))), shopThread(new QThread()) {
    shop->moveToThread(shopThread);
    connect(shopThread, &QThread::finished, shop, &QObject::deleteLater);
    shopThread->start(QThread::LowPriority);
    places = Import::places(config);
    header = new SetupHeader();
    header->setFixedHeight(SetupHeader::kHeight);
    pages = new QStackedWidget();
    pages->setObjectName(QStringLiteral("pageStack"));
    blocks = new StepBlocks();
    backButton = button(QStringLiteral("Back"), false);
    skipButton = button({}, false);
    nextButton = button({}, true);
    connect(backButton, &QPushButton::clicked, this, [this]() {
        if (current == Takeover && choosing) {
            turn->before(pages->geometry());
            footTurn->before();
            choosing = false;
            fillTakeover();
            turn->go(Passage::Way::Back);
            return footTurn->go(Passage::Way::Here);
        }
        this->mode == Mode::ImportOnly ? emit finished() : go(-1);
    });
    connect(skipButton, &QPushButton::clicked, this, &SetupView::later);
    connect(nextButton, &QPushButton::clicked, this, &SetupView::next);

    CardSurface* card = new CardSurface();
    QVBoxLayout* inside = new QVBoxLayout(card);
    inside->setContentsMargins(Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding - 2);
    inside->setSpacing(0);
    stage = new QWidget();
    QVBoxLayout* staged = new QVBoxLayout(stage);
    staged->setContentsMargins(0, 0, 0, 0);
    staged->setSpacing(0);
    if (mode == Mode::FirstStart)
        staged->addWidget(bar = new DownloadBar());
    staged->addWidget(pages, 1);
    inside->addWidget(stage, 1);
    inside->addSpacing(12);
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setSpacing(10);
    footer->addWidget(blocks, 0, Qt::AlignVCenter);
    foot = new QWidget();
    QHBoxLayout* buttons = new QHBoxLayout(foot);
    buttons->setContentsMargins(0, 0, 0, 0);
    buttons->setSpacing(10);
    buttons->addStretch();
    for (QPushButton* each : {backButton, skipButton, nextButton})
        buttons->addWidget(each);
    footer->addWidget(foot, 1);
    // As high as with its buttons when there are none.
    footer->addStrut(38);
    inside->addLayout(footer);
    QVBoxLayout* root = new QVBoxLayout(this);
    root->setContentsMargins(0, 0, 0, 0);
    root->setSpacing(12);
    root->addSpacing(0);
    root->addWidget(header);
    root->addWidget(card, 1);

    turn = new Passage(stage);
    footTurn = new Passage(foot);

    buildTakeover();
    if (mode == Mode::FirstStart) {
        buildColor();
        buildVersions();
        buildSignIn();
        buildSkin();
        buildPacks();
    }

    QPointer<SetupView> self(this);
    QThreadPool::globalInstance()->start([self]() {
        auto tell = [self](const FoundGames::Found& result) {
            QMetaObject::invokeMethod(QCoreApplication::instance(), [self, result]() {
                if (self)
                    self->foundAll(result);
            });
        };
        FoundGames::Found result = FoundGames::search();
        QHash<int, QImage> pictures;
        for (const FoundGames::Kind kind : result.kinds)
            pictures[int(kind)] = ProgramIcons::of(kind);
        QMetaObject::invokeMethod(QCoreApplication::instance(), [self, pictures]() {
            if (self)
                self->logos = pictures;
        });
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
    // The store tells about every version by itself, many at once after a download. Once is enough for all of them.
    QTimer* told = new QTimer(this);
    told->setSingleShot(true);
    told->setInterval(0);
    connect(versions, &VersionStore::changed, told, [told]() {
        if (!told->isActive())
            told->start();
    });
    connect(told, &QTimer::timeout, this, [this]() {
        tellDownloads();
        if (current == Versions)
            fillVersions();
    });
    connect(shop, &PackShop::offers, this, [this](const QString& version, const QVector<PackOffer>& list) {
        asking.remove(version);
        offers[version] = list;
        for (const PackOffer& offer : list)
            QMetaObject::invokeMethod(shop, [shop = shop, offer]() { shop->askPicture(offer); });
        if (current == Packs && version == packVersion)
            changePacks(version);
    });
    connect(shop, &PackShop::pictureCame, this, [this](const QString& project, const QByteArray& bytes) {
        // Some are large, so they are read on another thread.
        QThreadPool::globalInstance()->start([self = QPointer<SetupView>(this), project, bytes]() {
            const QImage image = pictureFrom(bytes);
            QMetaObject::invokeMethod(QCoreApplication::instance(), [self, project, image]() {
                if (!self || image.isNull())
                    return;
                const QPixmap picture = QPixmap::fromImage(image);
                self->pictures[project] = picture;
                if (PackCard* card = self->packCards.value(project))
                    card->setPicture(picture);
            });
        });
    });
    connect(shop, &PackShop::fetched, this, [this](const QString& version, const QString& project, const QString& name) {
        arriving.removeAll(version + '/' + project);
        if (name.isEmpty())
            emit message(QStringLiteral("One resource pack couldn't be downloaded. The Packs tab has more."), true);
        else
            usePack(version, name);
        emit settled();
    });
    show(Color);
}

SetupView::~SetupView() {
    // What is on its way ends. If the system holds the thread, it is left to itself.
    connect(shopThread, &QThread::finished, shopThread, &QObject::deleteLater);
    shopThread->quit();
    shopThread->wait(1500);
}

void SetupView::resizeEvent(QResizeEvent* event) {
    const int beside = qMax(0, (width() - kWidest) / 2);
    layout()->setContentsMargins(beside, 0, beside, 0);
    QWidget::resizeEvent(event);
}

QRect SetupView::column() const { return QRect(header->x(), 0, header->width(), height()); }

// ---- The frame of the pages ----

QVBoxLayout* SetupView::sheet(Page page) {
    sheets[page] = new QWidget();
    QVBoxLayout* content = new QVBoxLayout(sheets[page]);
    content->setContentsMargins(0, 0, 0, 0);
    content->setSpacing(6);
    pages->addWidget(sheets[page]);
    return content;
}

void SetupView::tell(const QString& title, const QString& body, const QString& skip, const QString& next) {
    header->setText(title, body);
    skipButton->setText(skip);
    skipButton->setVisible(!skip.isEmpty());
    nextButton->setText(next);
    nextButton->setVisible(!next.isEmpty());
}

QVector<SetupView::Page> SetupView::plan() const {
    if (mode == Mode::ImportOnly)
        return {Takeover};
    QVector<Page> all{Color};
    if (found.anything())
        all << Takeover;
    if (GameVersions::all().size() > 1)
        all << Versions;
    // The one long errand, to the browser and back, while everything that was chosen is on its way.
    if (wantsSignIn() || current == SignIn)
        all << SignIn;
    if (account->isSignedIn())
        all << Skin;
    // Nothing of one's own and no internet: no such page.
    bool any = false;
    for (const QString& version : picked)
        any |= !offers.contains(version) || !offers.value(version).isEmpty();
    if (any || picked.isEmpty() || !own.entries().isEmpty() || current == Packs)
        all << Packs;
    return all;
}

void SetupView::show(Page page) {
    const Passage::Way way = page > current ? Passage::Way::Forward : page < current ? Passage::Way::Back : Passage::Way::Here;
    // The line of the download comes and goes together with a page, and then all of it changes.
    fetch();
    turn->before(bar && bar->unsettled() ? stage->rect() : pages->geometry());
    footTurn->before();
    if (bar)
        bar->settle();
    // Nobody waits for a sign-in on another page.
    if (current == SignIn && page != SignIn && signIn && signIn->state() != SignInPanel::State::Done)
        signIn->cancel();
    current = page;
    const QVector<Page> all = plan();
    // The sign-in is no page any more once it is done, but it was a step.
    signedInHere |= page == SignIn;
    const int done = signedInHere && !all.contains(SignIn) ? 1 : 0;
    blocks->setStep(int(all.indexOf(page)) + (page > SignIn ? done : 0), int(all.size()) + done);
    blocks->setVisible(all.size() > 1);
    backButton->setVisible(all.indexOf(page) > 0 || mode == Mode::ImportOnly);
    const bool last = page == all.last();
    const QString on = last ? QStringLiteral("Finish") : QStringLiteral("Continue");
    switch (page) {
    case Color:
        tell(QStringLiteral("Welcome! Pick your color"), QStringLiteral("You can change it later in the Game tab."), {}, on);
        break;
    case Takeover:
        choosing = false;
        fillTakeover();
        break;
    case SignIn:
        if (signIn && signIn->state() == SignInPanel::State::Done)
            signIn->cancel();
        another = false;
        fillSignIn();
        break;
    case Versions:
        tell(QStringLiteral("What do you want to play?"), QStringLiteral("They download while you go on. You can get more at any time."), {}, on);
        fillVersions();
        askOffers();
        break;
    case Skin:
        tell(QStringLiteral("Your skin"), QStringLiteral("Try on what you like. You can change it at any time in the Skin tab."), {}, on);
        break;
    case Packs:
        tell(QStringLiteral("Pick a look"), QStringLiteral("Resource packs change how the game looks. You can change them at any time."), {}, on);
        fillPacks();
        break;
    default: break;
    }
    pages->setCurrentWidget(sheets[page]);
    // Enter goes on from everywhere: it presses the blue button.
    QPushButton* main = page == Takeover && !choosing ? bring : nextButton;
    if (page != SignIn)
        main->setFocus(Qt::OtherFocusReason);
    else if (unlocks())
        welcome->setFocus(Qt::OtherFocusReason);
    else if (signIn)
        signIn->setFocus(Qt::OtherFocusReason);
    turn->go(way);
    footTurn->go(Passage::Way::Here);
}

void SetupView::go(int by) {
    const QVector<Page> all = plan();
    const int to = int(all.indexOf(current)) + by;
    if (to >= all.size())
        emit finished();
    else if (to >= 0)
        show(all[to]);
}

void SetupView::later() {
    go(1);
}

void SetupView::next() {
    switch (current) {
    case Color:
        settleAccent();
        if (!AccentController::instance()->choose(accent().id))
            emit saveFailed();
        if (searched)
            return go(1);
        // The search takes a moment on a full computer. It is not worth more than a few seconds.
        waiting = true;
        nextButton->setEnabled(false);
        nextButton->setText(QStringLiteral("One moment"));
        QTimer::singleShot(5000, this, [this]() {
            if (waiting)
                foundAll(found);
        });
        return;
    case Takeover: return takeOver();
    case Versions: takeVersions(); break;
    case SignIn: return welcome->submit();
    case Packs: takePacks(); break;
    default: break;
    }
    go(1);
}

// Enter presses the blue button from everywhere, Escape goes back.
void SetupView::keyPressEvent(QKeyEvent* event) {
    if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter) {
        QPushButton* focused = qobject_cast<QPushButton*>(focusWidget());
        if (focused && focused->isVisible())
            focused->click();
        else if (nextButton->isVisible())
            nextButton->click();
        else if (current == Takeover)
            bring->click();
    } else if (event->key() == Qt::Key_Escape && backButton->isVisible()) {
        backButton->click();
    } else {
        QWidget::keyPressEvent(event);
    }
}

// ---- 1: color ----

void SetupView::buildColor() {
    QVBoxLayout* content = sheet(Color);
    AccentPicker* picker = new AccentPicker(AccentPicker::Layout::Grid);
    connect(picker, &AccentPicker::picked, this, [](const QString& id) { AccentController::instance()->preview(id); });
    content->addStretch();
    content->addWidget(picker);
    content->addStretch();
}

// ---- 2: what is here already ----

void SetupView::foundAll(const FoundGames::Found& result) {
    // The second answer only adds how large the worlds are.
    if (!imported)
        found = result;
    searched = true;
    if (picked.isEmpty() && mode == Mode::FirstStart) {
        fillVersions();
        fetch();
    }
    if (waiting) {
        waiting = false;
        nextButton->setEnabled(true);
        go(1);
    } else if (current == Takeover) {
        fillTakeover();
    }
}

void SetupView::buildTakeover() {
    QVBoxLayout* content = sheet(Takeover);
    // The calm side: whose things they are, what comes over in one line, one button.
    calm = new QWidget();
    QVBoxLayout* middle = new QVBoxLayout(calm);
    middle->setContentsMargins(0, 0, 0, 0);
    middle->setSpacing(0);
    badges = new QHBoxLayout();
    badges->setSpacing(10);
    what = label(QString(), QStringLiteral("setupBody"));
    what->setAlignment(Qt::AlignHCenter);
    what->setWordWrap(true);
    bring = button(QStringLiteral("Bring everything over"), true);
    bring->setProperty("tall", true);
    bring->setMinimumWidth(320);
    choose = button(QStringLiteral("Choose"), false);
    choose->setObjectName(QStringLiteral("quiet"));
    choose->setToolTip(QStringLiteral("Leave single things out, or bring worlds too"));
    middle->addStretch(2);
    middle->addLayout(badges);
    middle->addSpacing(18);
    middle->addWidget(what);
    middle->addSpacing(26);
    middle->addWidget(bring, 0, Qt::AlignHCenter);
    middle->addSpacing(12);
    middle->addWidget(choose, 0, Qt::AlignHCenter);
    middle->addStretch(3);
    content->addWidget(calm, 1);

    // The other side, for the few who want to leave something out.
    choice = new QWidget();
    QVBoxLayout* rows = new QVBoxLayout(choice);
    rows->setContentsMargins(0, 0, 0, 0);
    rows->setSpacing(6);
    optionsRow = new ImportRow(QStringLiteral("Options and key binds"), true);
    lunarRow = new ImportRow(QStringLiteral("Lunar profiles and mod settings"), true);
    serversRow = new ImportRow(QStringLiteral("Servers"), true);
    packsRow = new ImportRow(QStringLiteral("Resource packs"), true);
    worldsRow = new ImportRow(QStringLiteral("Worlds"), false);
    for (ImportRow* row : {optionsRow, lunarRow, serversRow, packsRow, worldsRow}) {
        rows->addWidget(row);
        row->hide();
        connect(row, &ImportRow::switched, this, [this]() {
            asked = false;
            fillTakeover();
        });
    }
    rows->addStretch();
    content->addWidget(choice, 1);
    choice->hide();

    connect(bring, &QPushButton::clicked, this, &SetupView::takeOver);
    connect(choose, &QPushButton::clicked, this, [this]() {
        turn->before(pages->geometry());
        footTurn->before();
        choosing = true;
        fillTakeover();
        nextButton->setFocus(Qt::OtherFocusReason);
        turn->go(Passage::Way::Forward);
        footTurn->go(Passage::Way::Here);
    });
    connect(importer, &Importer::settled, this, [this](const Import::Result& result) {
        for (const QString& problem : result.problems)
            emit message(problem, true);
        if (this->mode == Mode::FirstStart) {
            // The options say now which packs are in use.
            chosen.clear();
            if (current == Packs) {
                packTurn->before();
                fillPacks();
                packTurn->go(Passage::Way::Here);
            }
        } else if (!importer->copying()) {
            emit message(QStringLiteral("Done. Your things are in ATW now."), false);
            emit finished();
        }
        emit settled();
    });
    connect(importer, &Importer::finished, this, [this](const Import::Result& result) {
        for (const QString& problem : result.problems)
            emit message(problem, true);
        if (result.worlds > 0)
            emit message(count(result.worlds, QStringLiteral("world is"), QStringLiteral("worlds are")) + QStringLiteral(" in ATW now."), false);
        emit settled();
    });
}

void SetupView::fillTakeover() {
    const QString skip = mode == Mode::ImportOnly ? QString() : QStringLiteral("Skip");
    calm->setVisible(!choosing);
    choice->setVisible(choosing);
    if (!found.anything()) {
        what->clear();
        bring->hide();
        choose->hide();
        return tell(searched ? QStringLiteral("Nothing to bring over") : QStringLiteral("Looking around"),
                    searched ? QStringLiteral("There is no Minecraft, Lunar or Badlion on this computer yet.") : QStringLiteral("This takes a moment."), {}, {});
    }

    while (QLayoutItem* item = badges->takeAt(0)) {
        delete item->widget();
        delete item;
    }
    logoCards.clear();
    QStringList names;
    badges->addStretch();
    for (const FoundGames::Kind kind : found.kinds) {
        // Other launchers are named only when there is nothing else.
        if (kind == FoundGames::Kind::Other && !names.isEmpty())
            continue;
        const QString name = kind == FoundGames::Kind::Minecraft ? QStringLiteral("Minecraft") : kind == FoundGames::Kind::Lunar ? QStringLiteral("Lunar")
            : kind == FoundGames::Kind::Badlion ? QStringLiteral("Badlion") : found.games.first().name;
        logoCards << new ProgramLogo(kind, name, logos.value(int(kind)));
        badges->addWidget(logoCards.last());
        names << name;
    }
    badges->addStretch();

    QStringList parts;
    optionsRow->setVisible(!found.games.isEmpty());
    if (!found.games.isEmpty()) {
        const FoundGames::Game& game = found.games.first();
        optionsRow->setDetail(QStringLiteral("From %1, played %2").arg(game.name, when(game.played)));
        parts << QStringLiteral("key binds") << QStringLiteral("options");
    }
    lunarRow->setVisible(!found.lunarProfiles.isEmpty());
    QStringList profiles = found.lunarProfiles.mid(0, 3);
    if (found.lunarProfiles.size() > 3)
        profiles << QStringLiteral("%1 more").arg(found.lunarProfiles.size() - 3);
    lunarRow->setDetail(list(profiles));
    if (!found.lunarProfiles.isEmpty())
        parts << count(int(found.lunarProfiles.size()), QStringLiteral("Lunar profile"), QStringLiteral("Lunar profiles"));
    serversRow->setVisible(found.servers > 0);
    serversRow->setDetail(count(found.servers, QStringLiteral("server"), QStringLiteral("servers")));
    if (found.servers > 0)
        parts << count(found.servers, QStringLiteral("server"), QStringLiteral("servers"));
    packsRow->setVisible(found.packs > 0);
    packsRow->setDetail(count(found.packs, QStringLiteral("pack"), QStringLiteral("packs")) + QStringLiteral(". What you use stays on"));
    if (found.packs > 0)
        parts << count(found.packs, QStringLiteral("resource pack"), QStringLiteral("resource packs"));
    worldsRow->setVisible(!found.worlds.isEmpty());
    const QString size = VersionPanel::size(found.worldBytes);
    worldsRow->setDetail(count(int(found.worlds.size()), QStringLiteral("world"), QStringLiteral("worlds")) + (size.isEmpty() ? QString() : QStringLiteral(", ") + size)
                         + QStringLiteral(". Copies them, which takes room"));
    bool any = false;
    for (ImportRow* row : {optionsRow, lunarRow, serversRow, packsRow, worldsRow})
        any |= !row->isHidden() && row->isOn();

    QString line = list(parts);
    if (!line.isEmpty())
        line[0] = line[0].toUpper();
    what->setText(imported ? QStringLiteral("Your things are in ATW.") : line + QStringLiteral("."));
    const QString act = imported ? QStringLiteral("Continue") : asked ? QStringLiteral("Replace them") : choosing ? QStringLiteral("Bring it over") : QStringLiteral("Bring everything over");
    const bool can = (any || imported) && !(mode == Mode::ImportOnly && (importer->settling() || importer->copying()));
    bring->show();
    bring->setText(act);
    bring->setEnabled(can);
    choose->setVisible(!imported);
    tell(QStringLiteral("Play as you are used to"),
         asked ? QStringLiteral("You already changed settings in ATW. These take their place; the old ones are kept in data/replaced.")
               : QStringLiteral("Your things from %1 come along. Nothing changes over there.").arg(list(names)),
         skip, choosing ? act : QString());
    nextButton->setEnabled(can);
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
    // The rows are hidden with their page while nobody chooses, so only what was set for them counts.
    Import::Choice picks;
    picks.options = on(optionsRow);
    picks.lunar = on(lunarRow);
    picks.servers = on(serversRow);
    picks.packs = on(packsRow);
    picks.worlds = on(worldsRow);
    imported = true;
    importer->start(found, picks, places);
    // Whose things they are goes into the ATW tile.
    if (!choosing && isVisible() && !Motion::reduced())
        new Flight(this, logoCards, header->tileRect().translated(header->pos()));
    if (mode == Mode::FirstStart)
        return go(1);
    fillTakeover();
    if (picks.worlds) {
        emit message(QStringLiteral("Your worlds are being copied. You can go on."), false);
        emit finished();
    }
}

// ---- 4: sign-in ----

void SetupView::buildSignIn() {
    QVBoxLayout* page = sheet(SignIn);
    // Somebody brought the saved sign-in along from another computer: its password takes the place of the trip to Microsoft.
    welcomeBox = new QWidget();
    QVBoxLayout* back = new QVBoxLayout(welcomeBox);
    back->setContentsMargins(0, 0, 0, 0);
    welcome = new PasswordPanel(PasswordPanel::Mode::Unlock);
    QPushButton* other = button(QStringLiteral("Use another account"), false);
    other->setObjectName(QStringLiteral("quiet"));
    other->setToolTip(QStringLiteral("Also when you forgot the password"));
    back->addStretch(2);
    back->addWidget(welcome);
    back->addSpacing(14);
    back->addWidget(other, 0, Qt::AlignHCenter);
    back->addStretch(3);
    page->addWidget(welcomeBox, 1);
    AccountSession* session = account->session();
    connect(welcome, &PasswordPanel::submitted, session, &AccountSession::unlock);
    connect(welcome, &PasswordPanel::waitingChanged, this, [this](bool waits) {
        nextButton->setEnabled(!waits);
        if (current == SignIn && unlocks())
            nextButton->setText(waits ? QStringLiteral("One moment") : QStringLiteral("Unlock"));
    });
    connect(other, &QPushButton::clicked, this, [this]() {
        another = true;
        fillSignIn();
        if (signIn)
            signIn->setFocus(Qt::OtherFocusReason);
    });
    auto goOn = [this, session]() {
        welcome->clear();
        if (session->last().kept == AccountWork::Kept::No)
            emit message(PasswordPanel::notKept(), false);
        if (current == SignIn && !wantsSignIn())
            go(1);
    };
    connect(session, &AccountSession::changed, this, [this, session, goOn]() {
        const AccountWork::Answer now = session->last();
        const bool typed = welcome->waits();
        if (now.status == AccountSession::Status::WrongPassword && typed)
            return welcome->wrong();
        if (now.opened() && typed && !now.last()) {
            // Microsoft may want to see the player again, which belongs on this page. Not worth more than a few seconds.
            QTimer::singleShot(kRenewMs, welcome, [this, session, goOn]() {
                if (welcome->waits() && session->last().opened())
                    goOn();
            });
            return;
        }
        if (now.opened() && typed) {
            goOn();
        } else if (typed && now.status != AccountSession::Status::Locked) {
            welcome->problem(QStringLiteral("Your sign-in could not be opened. ") + now.why);
        }
        if (now.status == AccountSession::Status::Ready && skin)
            skin->prepare();
        // The password was right, but Microsoft wants to see the player again.
        if (current == SignIn && (!signIn || signIn->state() == SignInPanel::State::Idle))
            fillSignIn();
    });

    microsoft = new QWidget();
    QVBoxLayout* content = new QVBoxLayout(microsoft);
    content->setContentsMargins(0, 0, 0, 0);
    content->setSpacing(6);
    page->addWidget(microsoft, 1);
    content->addStretch(2);
#ifdef Q_OS_MACOS
    // The Keychain belongs to atw-launch, which shows the same steps in a window of its own.
    QPushButton* start = button(QStringLiteral("Sign in with Microsoft"), true);
    start->setProperty("tall", true);
    start->setMinimumWidth(320);
    content->addWidget(start, 0, Qt::AlignHCenter);
    connect(start, &QPushButton::clicked, account, &AccountPlate::signIn);
    connect(account, &AccountPlate::accountChanged, this, [this]() {
        if (current == SignIn && account->isSignedIn() && !wantsSignIn())
            go(1);
    });
#else
    signIn = new SignInPanel(config.msaClientId);
    content->addWidget(signIn);
    connect(signIn, &SignInPanel::saved, account, &AccountPlate::signedInElsewhere);
    connect(signIn, &SignInPanel::stateChanged, this, [this]() {
        // With a name on the page there is only one way on.
        if (current == SignIn) {
            const bool done = signIn->state() == SignInPanel::State::Done;
            skipButton->setVisible(!done);
            backButton->setVisible(!done);
            buyRow->setVisible(signIn->state() == SignInPanel::State::Idle);
            if (done)
                turn->arrive();
        }
    });
    connect(signIn, &SignInPanel::finished, this, [this]() {
        if (current == SignIn)
            go(1);
    });
#endif
    content->addStretch(3);
    buyRow = new QWidget();
    QSizePolicy keep = buyRow->sizePolicy();
    keep.setRetainSizeWhenHidden(true);
    buyRow->setSizePolicy(keep);
    QHBoxLayout* row = new QHBoxLayout(buyRow);
    row->setContentsMargins(0, 0, 0, 0);
    row->setSpacing(12);
    QLabel* words = label(QStringLiteral("No Minecraft yet? You buy it once and own it for good."), QStringLiteral("setupBody"));
    words->setWordWrap(true);
    QPushButton* buy = button(QStringLiteral("minecraft.net"), false);
    buy->setAccessibleName(QStringLiteral("Open minecraft.net in the browser"));
    connect(buy, &QPushButton::clicked, this, []() { QDesktopServices::openUrl(QUrl(QStringLiteral("https://www.minecraft.net/get-minecraft"))); });
    row->addWidget(words, 1);
    row->addWidget(buy);
    content->addWidget(buyRow);
    content->addSpacing(6);
    // It may also be copied into the folder while this page waits.
    connect(account, &AccountPlate::accountChanged, this, [this, session]() {
        welcome->showAccount();
        if (current == SignIn && unlocks()) {
            session->open();
            fillSignIn();
            welcome->setFocus(Qt::OtherFocusReason);
        }
    });
    // Whether the saved one opens here, while the player still picks a color.
    if (account->isSignedIn())
        session->open();
}

// The password alone is missing.
bool SetupView::unlocks() const {
    return !another && account->isSignedIn() && account->session()->needsPassword();
}

bool SetupView::wantsSignIn() const {
    if (!account->isSignedIn() || account->session()->needsPassword())
        return true;
    const AccountSession* session = account->session();
    return session->known() && (session->status() == AccountSession::Status::Foreign || session->status() == AccountSession::Status::Expired);
}

void SetupView::fillSignIn() {
    const bool back = unlocks();
    welcomeBox->setVisible(back);
    microsoft->setVisible(!back);
    if (back)
        return tell(PasswordPanel::title(PasswordPanel::Mode::Unlock), PasswordPanel::body(PasswordPanel::Mode::Unlock), QStringLiteral("Later"),
                    welcome->waits() ? QStringLiteral("One moment") : QStringLiteral("Unlock"));
    const AccountSession* session = account->session();
    const bool expired = session->known() && session->status() == AccountSession::Status::Expired, foreign = session->known() && session->status() == AccountSession::Status::Foreign;
    // The new sign-in keeps the password the player just typed.
    if (signIn && expired && !session->password().isEmpty())
        signIn->useMasterPassword(session->password(), AccountStore::remembersPassword());
    const bool idle = !signIn || signIn->state() == SignInPanel::State::Idle;
    tell(expired || foreign ? QStringLiteral("Sign in once more") : QStringLiteral("Sign in to play online"),
         expired ? QStringLiteral("Your sign-in has run out. That happens when it isn't used for a while.")
         : foreign ? QStringLiteral("Your sign-in only opens on the computer it was made on.")
                   : QStringLiteral("Use the Microsoft account that owns Minecraft. You do this once."), QStringLiteral("Later"), {});
    if (idle)
        buyRow->show();
}

// ---- 3: versions ----

void SetupView::buildVersions() {
    QVBoxLayout* content = sheet(Versions);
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
                card->setChecked(true);     // always part of ATW
            else if (on)
                picked << card->version();
            else
                picked.removeAll(card->version());
            tellSize();
        });
    }
    content->addWidget(scroller(box), 1);
    sizeLabel = label(QString(), QStringLiteral("fieldValue"));
    sizeLabel->setContentsMargins(ChoiceCard::kRoom, 0, 0, 0);
    content->addWidget(sizeLabel);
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
        QString words = id == classic ? (state == VersionStore::State::Missing && !size.isEmpty() ? QStringLiteral("Made for PvP, %1").arg(size) : QStringLiteral("Made for PvP"))
            : state == VersionStore::State::Ready ? QStringLiteral("Ready to play")
            : state != VersionStore::State::Missing ? QStringLiteral("On its way")
            : !size.isEmpty() ? size : GameVersions::updateName(id);
        if (!last.isEmpty() && GameVersions::groupOf(id) == GameVersions::groupOf(last))
            words = QStringLiteral("Played last");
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
            bytes += qMax<qint64>(0, versions->missingBytes(id) - versions->progress(id).done);
            known &= versions->missingBytes(id) > 0;
        }
    sizeLabel->setText(coming == 0 ? QStringLiteral("Nothing to download")
                       : known ? QStringLiteral("About %1 to download").arg(VersionPanel::size(bytes))
                               : count(coming, QStringLiteral("version"), QStringLiteral("versions")) + QStringLiteral(" to download"));
}

void SetupView::takeVersions() {
    decided = true;
    fetch();
    askOffers();
    // One that was taken back again. 1.8.9 always comes, and what has arrived of the others stays.
    for (VersionCard* card : cards)
        if (!picked.contains(card->version()) && card->version() != QLatin1String(GameVersions::kClassic))
            versions->cancel(card->version());
    if (picked.isEmpty())
        picked << QLatin1String(GameVersions::kClassic);
    emit versionPicked(picked.first());
}

void SetupView::fetch() {
    if (mode != Mode::FirstStart)
        return;
    // 1.8.9 is part of ATW, and the version played last is wanted for sure. Everything else is up to the player. Called with
    // every page, so one that failed without internet is asked for again.
    QStringList certain{QLatin1String(GameVersions::kClassic)};
    if (decided)
        certain << picked;
    else if (!found.lastVersion.isEmpty())
        certain << picked.mid(0, 1);
    for (const QString& id : certain)
        if (versions->state(id) == VersionStore::State::Missing)
            versions->install(id);
    tellDownloads();
}

void SetupView::askOffers() {
    // An empty list was no internet, most likely.
    for (const QString& id : picked)
        if (offers.value(id).isEmpty() && !asking.contains(id)) {
            offers.remove(id);
            asking.insert(id);
            QMetaObject::invokeMethod(shop, [shop = shop, id]() { shop->look(id); });
        }
}

void SetupView::tellDownloads() {
    QString shows;
    QStringList next;
    for (const GameVersions::Version& version : GameVersions::all()) {
        // The others were not asked for, and to ask costs a look at the disk.
        if (!picked.contains(version.id) && !version.classic())
            continue;
        const VersionStore::State state = versions->state(version.id);
        if (state == VersionStore::State::Loading)
            shows = version.id;
        else if (state == VersionStore::State::Waiting)
            next << version.id;
    }
    if (shows.isEmpty())
        return bar->rest(versions->state(bar->shown()) == VersionStore::State::Ready);
    const VersionStore::Progress progress = versions->progress(shows);
    const qreal done = progress.total > 0 ? qBound<qreal>(0, qreal(progress.done) / qreal(progress.total), 1) : 0;
    bar->tell(shows, done, progress.total > 0 ? QStringLiteral("%1 %2%").arg(progress.words).arg(int(done * 100)) : progress.words,
              next.isEmpty() ? QString() : next.size() == 1 ? QStringLiteral("then ") + next.first() : QStringLiteral("then %1 more").arg(next.size()));
}

// ---- 5: skin and cape ----

void SetupView::buildSkin() {
    QVBoxLayout* content = sheet(Skin);
    skin = new SkinPage(config, account->session());
    content->addWidget(skin, 1);
    connect(skin, &SkinPage::wornSeen, account->faceStore(), &FaceStore::learn);
    connect(skin, &SkinPage::signInRequested, account, &AccountPlate::signIn);
    connect(skin, &SkinPage::unlockRequested, account, [this]() { account->unlock(); });
    connect(account, &AccountPlate::accountChanged, skin, [this]() {
        skin->accountChanged();
        // The page is next: the player should stand there already when it opens.
        if (account->isSignedIn())
            skin->prepare();
    });
}

// ---- 6: resource packs ----

void SetupView::buildPacks() {
    QVBoxLayout* content = sheet(Packs);
    packSwitchRow = new QWidget();
    QHBoxLayout* row = new QHBoxLayout(packSwitchRow);
    row->setContentsMargins(0, 2, 0, 2);
    content->addWidget(packSwitchRow);
    QWidget* area = new QWidget();
    QVBoxLayout* fill = new QVBoxLayout(area);
    fill->setContentsMargins(0, 0, 0, 0);
    fill->addWidget(packScroll = scroller(nullptr));
    content->addWidget(area, 1);
    packTurn = new Passage(area);
}

void SetupView::fillPacks() {
    delete packSwitch;
    packSwitch = nullptr;
    // More than a handful would not fit beside each other; the Packs tab has all of them.
    const QStringList names = picked.mid(0, 4);
    if (names.size() > 1) {
        packSwitch = new SegmentSwitch(names);
        packSwitch->setObjectName(QStringLiteral("packVersions"));
        packSwitchRow->layout()->addWidget(packSwitch);
        connect(packSwitch, &SegmentSwitch::picked, this, [this, names](int index) { changePacks(names[index]); });
    }
    packSwitchRow->setVisible(names.size() > 1);
    // The version to start with comes first. After other versions were picked nobody is where they were.
    if (names != packTabs || !names.contains(packVersion))
        packVersion = names.value(0, QLatin1String(GameVersions::kClassic));
    packTabs = names;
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
                          changePacks(packVersion);
                  });
}

void SetupView::changePacks(const QString& version) {
    const QStringList names = picked.mid(0, 4);
    const int from = int(names.indexOf(packVersion)), to = int(names.indexOf(version));
    packTurn->before();
    showPacks(version);
    packTurn->go(to > from ? Passage::Way::Forward : to < from ? Passage::Way::Back : Passage::Way::Here);
}

void SetupView::showPacks(const QString& version) {
    const ForVersion chosenVersion(version);
    const QString folder = PackPlaces::gameFolder(gameDir(config, version));
    if (!chosen.contains(version) && !importer->settling()) {
        // What the options name is in use already: from the import, or ATW's own pack.
        QStringList used;
        for (const QString& name : PackSelection::read(gameDir(config, version)).packs)
            used << folder + '/' + name;
        chosen[version] = inUse[version] = used;
    }

    struct Line {
        enum { Heading, Card, Soon } kind;
        QString key, title, words;
        QPixmap picture = {};
    };
    QVector<Line> lines;
    if (importer->settling())
        lines.append({Line::Heading, {}, QStringLiteral("Bringing your things over"), {}});

    QVector<const PackCatalog::Entry*> fits;
    for (const PackCatalog::Entry& entry : own.entries())
        if (!importer->settling() && entry.pack.info.listed && PackBook::compatible(entry.pack.info) && entry.pack.place != QLatin1String("Downloads"))
            fits << &entry;
    auto keyOf = [&](const PackCatalog::Entry* entry) {
        // The copy in this version's folder stands for the pack, whichever was found first. The import may have put it there.
        for (const QString& path : QStringList{entry->pack.info.path} + entry->otherPaths) {
            const QString here = folder + path.mid(path.lastIndexOf('/'));
            if (path == here || chosen[version].contains(path))
                return path;
            if ((chosen[version].contains(here) || inUse[version].contains(here)) && (entry->pack.info.folder || QFileInfo(here).size() == entry->pack.info.size))
                return here;
        }
        return entry->pack.info.path;
    };
    // By what was in use when the page came up: a list that grows does not sort itself again under the pointer.
    std::stable_sort(fits.begin(), fits.end(), [&](const PackCatalog::Entry* a, const PackCatalog::Entry* b) {
        return inUse[version].contains(keyOf(a)) > inUse[version].contains(keyOf(b));
    });
    if (!fits.isEmpty())
        lines.append({Line::Heading, {}, QStringLiteral("Your packs"), {}});
    for (const PackCatalog::Entry* entry : fits.mid(0, kOwnShown)) {
        const PackInfo& info = entry->pack.info;
        const QString key = keyOf(entry);
        QPixmap icon;
        icon.loadFromData(info.icon);
        lines.append({Line::Card, key, PackText::plain(PackText::displayName(info.fileName())),
                      (entry->pack.place == QLatin1String("ATW Client") || key.startsWith(folder + '/') ? QStringLiteral("In ATW") : QStringLiteral("From ") + entry->pack.place)
                          + (info.folder ? QString() : QStringLiteral(", ") + VersionPanel::size(info.size)), icon});
    }
    if (fits.size() > kOwnShown)
        lines.append({Line::Heading, {}, QStringLiteral("%1 more are in the Packs tab.").arg(fits.size() - kOwnShown), {}});

    const QVector<PackOffer> list = importer->settling() ? QVector<PackOffer>() : offers.value(version);
    const bool soon = !importer->settling() && list.isEmpty() && asking.contains(version);
    if (!list.isEmpty() || soon)
        lines.append({Line::Heading, {}, QStringLiteral("Popular for ") + version, {}});
    for (const PackOffer& offer : list) {
        lines.append({Line::Card, offer.project, offer.title, QStringLiteral("By %1, %2").arg(offer.author, VersionPanel::size(offer.size)), pictures.value(offer.project)});
        if (!pictures.contains(offer.project))
            QMetaObject::invokeMethod(shop, [shop = shop, offer]() { shop->askPicture(offer); });
    }
    // Where they will be. Never those of another version.
    for (int i = 0; soon && i < 6; ++i)
        lines.append({Line::Soon, {}, {}, {}});
    if (lines.isEmpty())
        lines.append({Line::Heading, {}, QStringLiteral("No packs without internet. The Packs tab has them later."), {}});

    // Cards that are there already stay the same objects, so a click that has begun on one still counts.
    QHash<QString, PackCard*> before;
    QList<QWidget*> gone;
    const bool same = version == packVersion && packScroll->widget();
    const int at = same ? packScroll->verticalScrollBar()->value() : 0;
    QWidget* box = same ? packScroll->widget() : new QWidget();
    if (same) {
        before = packCards;
        while (QLayoutItem* item = box->layout()->takeAt(0)) {
            if (item->widget())
                gone << item->widget();
            delete item;
        }
        delete box->layout();
    }
    packVersion = version;
    packCards.clear();
    QVBoxLayout* column = new QVBoxLayout(box);
    column->setContentsMargins(0, 0, 0, 0);
    column->setSpacing(3);
    for (const Line& line : lines) {
        if (line.kind == Line::Soon) {
            column->addWidget(new PackPlaceholder());
        } else if (line.kind == Line::Heading) {
            QLabel* words = label(line.title, QStringLiteral("fieldValue"));
            words->setContentsMargins(ChoiceCard::kRoom, column->count() ? 8 : 0, 0, 2);
            column->addWidget(words);
        } else {
            PackCard* card = before.value(line.key);
            if (card) {
                gone.removeAll(card);
            } else {
                card = new PackCard(line.title, line.words);
                card->setChecked(chosen[version].contains(line.key));
                if (!line.picture.isNull())
                    card->setPicture(line.picture);
                connect(card, &QAbstractButton::toggled, this, [this, version, key = line.key](bool on) {
                    chosen[version].removeAll(key);
                    if (on)
                        chosen[version] << key;
                });
            }
            column->addWidget(card);
            packCards[line.key] = card;
        }
    }
    column->addStretch();
    qDeleteAll(gone);
    if (!same) {
        packScroll->setWidget(box);
        box->setAutoFillBackground(false);
    }
    for (QWidget* each : box->findChildren<QWidget*>(QString(), Qt::FindDirectChildrenOnly))
        each->show();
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
                    QMetaObject::invokeMethod(shop, [shop = shop, version, wanted = *offer, folder]() { shop->fetch(version, wanted, folder); });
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
