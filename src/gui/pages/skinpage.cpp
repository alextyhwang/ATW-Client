#include "skinpage.h"

#include <QFileDialog>
#include <QFrame>
#include <QHBoxLayout>
#include <QLabel>
#include <QPushButton>
#include <QStackedWidget>
#include <QShowEvent>
#include <QStandardPaths>
#include <QStyle>
#include <QTimer>
#include <QVBoxLayout>

#include <algorithm>

#include "auth/accountsession.h"
#include "core/versions/gameversions.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/crown.h"
#include "gui/widgets/looktiles.h"
#include "gui/widgets/playerview.h"
#include "gui/widgets/segmentswitch.h"
#include "gui/widgets/skeleton.h"
#include "gui/widgets/widgetutils.h"

using namespace AtwTheme;

namespace {
constexpr int kPlayerWidth = 172;
constexpr int kGap = 14;
constexpr int kResultMs = 5000;    // how long "Cape changed" and the like stay
constexpr int kKeepMs = 20000;      // how long the engine stays after leaving the tab
constexpr int kLookMs = 400;        // how often to look whether its files have arrived
constexpr int kHearMs = 1500;       // how long the engine may take to say something about a new token

QPushButton* button(const QString& text) {
    QPushButton* result = new QPushButton(text);
    result->setCursor(Qt::PointingHandCursor);
    return result;
}

void setPrimary(QPushButton* button, bool primary) {
    const QString name = primary ? QStringLiteral("primary") : QString();
    if (button->objectName() == name)
        return;
    button->setObjectName(name);
    button->style()->unpolish(button);
    button->style()->polish(button);
}

QHBoxLayout* row() {
    QHBoxLayout* layout = new QHBoxLayout();
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(8);
    return layout;
}

// A made-up Minecraft alone knows one made-up token. Beside a made-up Microsoft (ATW_SIGNIN_TEST) the real way is taken.
bool withoutSignIn() {
#ifdef ATW_TESTING
    if (!qEnvironmentVariableIsEmpty("ATW_SIGNIN_TEST"))
        return false;
#endif
    return LookClient::isTest();
}
}

SkinPage::SkinPage(Config& config, AccountSession* session, QWidget* parent) : ConfigurationPage(config, parent), session(session) {
    soon = std::make_unique<Skeleton>([this]() { refresh(); });
    look = new LookClient(this);
    connect(look, &LookClient::changed, this, &SkinPage::refresh);
    connect(look, &LookClient::ended, this, [this]() {
        say(QStringLiteral("The skin page stopped. Try again."), Need::Retry);
    });
    connect(session, &AccountSession::changed, this, &SkinPage::hearSession);
    idle = new QTimer(this);
    idle->setSingleShot(true);
    idle->setInterval(kKeepMs);
    connect(idle, &QTimer::timeout, look, &LookClient::stop);
    arriving = new QTimer(this);
    arriving->setInterval(kLookMs);
    connect(arriving, &QTimer::timeout, this, &SkinPage::begin);

    hearing = new QTimer(this);
    hearing->setSingleShot(true);
    hearing->setInterval(kHearMs);
    connect(hearing, &QTimer::timeout, this, &SkinPage::refresh);

    // Left: the player, on the game page's darker panel.
    QWidget* panel = new QWidget();
    panel->setObjectName(QStringLiteral("lookPanel"));
    panel->setStyleSheet(QStringLiteral("QWidget#lookPanel { background-color: #1B1B1E; }"));
    panel->setFixedWidth(kPlayerWidth);
    name = WidgetUtils::fieldValue();
    name->setAlignment(Qt::AlignCenter);
    player = new PlayerView();
    player->setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Expanding);
    arms = new SegmentSwitch({QStringLiteral("Classic"), QStringLiteral("Slim")});
    arms->setAccessibleName(QStringLiteral("Arms"));
    connect(arms, &SegmentSwitch::picked, this, [this](int index) {
        LookSkin other = tryingSkin ? skin : look->state().worn;
        other.slim = index == 1;
        tryOn(other);
    });
    QVBoxLayout* left = new QVBoxLayout(panel);
    left->setContentsMargins(6, 10, 6, 6);
    left->setSpacing(6);
    left->addWidget(name);
    left->addWidget(player, 1);
    left->addWidget(arms);

    // Right: one switch and one button, then all the room for the skins or the capes.
    tabs = new SegmentSwitch({QStringLiteral("Skins"), QStringLiteral("Capes")});
    tabs->setAccessibleName(QStringLiteral("Skins or capes"));
    wear = button(QStringLiteral("Wear skin"));
    connect(wear, &QPushButton::clicked, this, &SkinPage::wearNow);
    QHBoxLayout* head = row();
    head->addWidget(tabs);
    head->addStretch();
    head->addWidget(wear);

    skins = new LookTiles({3, 2, 8, {16, 32}});
    skins->setAccessibleName(QStringLiteral("Skins"));
    // A new file first, then the skins worn before and the included ones.
    connect(skins, &LookTiles::picked, this, [this](int index) {
        const QVector<LookSkin>& list = look->state().skins;
        if (index == 0)
            chooseFile();
        else if (index <= list.size()) {
            const LookSkin chosen = list[index - 1];
            tryOn(chosen);
            if (chosen.name == QLatin1String("Technoblade"))
                crown->begin();
        }
    });
    connect(skins, &LookTiles::removed, this, [this](int index) {
        const QVector<LookSkin>& list = look->state().skins;
        if (index < 1 || index > list.size())
            return;
        const LookSkin gone = list[index - 1];
        if (tryingSkin && skin == gone)
            tryingSkin = false;
        look->remove(gone);
        refresh();
    });
    capes = new LookTiles({3, 3, 8, {10, 16}});
    capes->setAccessibleName(QStringLiteral("Capes"));
    connect(capes, &LookTiles::picked, this, [this](int index) {
        const LookState& now = look->state();
        if (index <= now.capes.size())
            tryCape(index == 0 ? QString() : now.capes[index - 1].id);
    });
    capesHint = new QLabel();
    capesHint->setObjectName(QStringLiteral("setupStatus"));
    capesHint->setWordWrap(true);
    lists = new QStackedWidget();
    lists->setObjectName(QStringLiteral("pageStack"));
    lists->addWidget(new TileScroll(skins, nullptr));
    capeScroll = new TileScroll(capes, capesHint);
    lists->addWidget(capeScroll);
    connect(tabs, &SegmentSwitch::picked, this, [this](int index) {
        lists->setCurrentIndex(index);
        player->turnTo(index == 1 ? PlayerView::kBack : PlayerView::kFront);
        placed = false;
        refresh();
    });

    QVBoxLayout* right = new QVBoxLayout();
    right->setContentsMargins(0, 0, 0, 0);
    right->setSpacing(8);
    right->addLayout(head);
    right->addWidget(lists, 1);

    QHBoxLayout* columns = new QHBoxLayout();
    columns->setContentsMargins(0, 0, 0, 0);
    columns->setSpacing(kGap);
    columns->addWidget(panel);
    columns->addLayout(right, 1);

    QVBoxLayout* layout = new QVBoxLayout(this);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->addLayout(columns);

    message = new QFrame(this);
    message->setObjectName(QStringLiteral("lookMessage"));
    status = new QLabel();
    status->setObjectName(QStringLiteral("setupStatus"));
    status->setWordWrap(true);
    action = button(QStringLiteral("Try again"));
    connect(action, &QPushButton::clicked, this, &SkinPage::act);
    QVBoxLayout* words = new QVBoxLayout(message);
    words->setContentsMargins(14, 11, 11, 9);
    words->setSpacing(8);
    words->addWidget(status);
    words->addWidget(action, 0, Qt::AlignLeft);
    message->hide();
    messageTimer = new QTimer(this);
    messageTimer->setSingleShot(true);
    messageTimer->setInterval(kResultMs);
    connect(messageTimer, &QTimer::timeout, this, [this]() {
        dismissed = true;
        refresh();
    });
    connect(AccentController::instance(), &AccentController::changed, this, &SkinPage::refresh);
    refresh();
    crown = new Crown(player, this);
}

SkinPage::~SkinPage() = default;

// ---- When the engine runs ----

void SkinPage::showEvent(QShowEvent* event) {
    ConfigurationPage::showEvent(event);
    if (event->spontaneous())
        return;
    idle->stop();
    begin();
}

void SkinPage::hideEvent(QHideEvent* event) {
    ConfigurationPage::hideEvent(event);
    if (event->spontaneous())
        return;
    wornOnly();
    arriving->stop();
    idle->start();
}

bool SkinPage::event(QEvent* event) {
    // Back after a game.
    if (event->type() == QEvent::WindowActivate && isVisible())
        begin();
    return ConfigurationPage::event(event);
}

void SkinPage::rest() {
    look->stop();
    refresh();
}

void SkinPage::accountChanged() {
    renewed = false;
    look->stop();
    wornOnly();
    if (isVisible())
        begin();
    else
        refresh();
}

void SkinPage::hearSession() {
    if (!look->running() || withoutSignIn())
        return;
    const AccountWork::Answer& now = session->last();
    switch (now.status) {
    case AccountSession::Status::Ready: {
        // The engine still says what it thought of the token before.
        const bool again = renewed || look->state().problem;
        hearing->start();
        look->open(now.id, now.token);
        if (again)
            look->again();
        return say({}, Need::Nothing);
    }
    case AccountSession::Status::Renewing:
        return say(QStringLiteral("Renewing your sign-in..."), Need::Nothing);
    case AccountSession::Status::Locked:
    case AccountSession::Status::WrongPassword:
        return say(QStringLiteral("Your sign-in is locked. Unlock it to see your skin and capes."), Need::Password);
    case AccountSession::Status::SignedOut:
        return say(QStringLiteral("Sign in to see and change your skin and capes."), Need::SignIn);
    case AccountSession::Status::Foreign:
        return say(QStringLiteral("Your sign-in only opens on the computer it was made on. Sign in once more here."), Need::SignIn);
    case AccountSession::Status::Expired:
        return say(QStringLiteral("Your sign-in has run out. Sign in once more."), Need::SignIn);
    case AccountSession::Status::Offline:
        return say(QStringLiteral("Microsoft can't be reached. Check your internet connection."), Need::Retry);
    case AccountSession::Status::Failed:
        return say(now.why.isEmpty() ? QStringLiteral("Your sign-in could not be opened.") : now.why, Need::Retry);
    }
}

void SkinPage::begin() {
    if (look->running()) {
        // Back on the page: the password may have been typed elsewhere, or the internet may be there again.
        if (need == Need::Password || (need == Need::Retry && session->status() == AccountSession::Status::Offline))
            session->open();
        return;
    }
    hearing->stop();
    renewed = false;
    const bool started = look->start();
    if (!started && !GameVersions::installed(GameVersions::find(QLatin1String(GameVersions::kClassic)))) {
        // The small download brings the engine along with Minecraft 1.8.9.
        if (!arriving->isActive()) {
            arriving->start();
            say(QStringLiteral("Minecraft is on its way. Your skin shows up here in a moment."), Need::Nothing);
        }
        return;
    }
    arriving->stop();
    const QList<AccountStore::AccountInfo> accounts = AccountStore::accounts();
    known = accounts.isEmpty() ? QString() : accounts.first().name;
    somebody = withoutSignIn() || ((!accounts.isEmpty() || AccountStore::hasUsableLunarAccount(&known)) && !session->needsPassword());
    if (!started)
        return say(QStringLiteral("Java or an ATW file is missing. Unpack ATW again to get it back."), Need::Nothing);
    say({}, Need::Nothing);
    if (withoutSignIn()) {
        look->open(accounts.isEmpty() ? QStringLiteral("0123") : accounts.first().uuid, QStringLiteral("made-up-token-for-the-fake-server"));
    }
    else
        session->open();
}

// ---- Trying on ----

void SkinPage::tryOn(const LookSkin& other) {
    ordered = resend = false;
    skin = other;
    tryingSkin = true;
    dismissed = true;
    player->turnTo(PlayerView::kFront);
    refresh();
}

void SkinPage::tryCape(const QString& id) {
    ordered = resend = false;
    cape = id;
    tryingCape = true;
    dismissed = true;
    player->turnTo(PlayerView::kBack);
    refresh();
}

void SkinPage::wornOnly() {
    ordered = resend = false;
    tryingSkin = tryingCape = false;
    refresh();
}

void SkinPage::chooseFile() {
    if (choosing)
        return;
    choosing = true;
    refresh();
    const QString file = QFileDialog::getOpenFileName(window(), QStringLiteral("Choose a skin"),
        QStandardPaths::writableLocation(QStandardPaths::DownloadLocation), QStringLiteral("Skins (*.png)"));
    choosing = false;
    refresh();
    if (file.isEmpty())
        return;
    dismissed = false;
    look->openFile(file);
}

void SkinPage::wearNow() {
    ordered = true;
    switch (wearing) {
    case Wear::Skin:
        look->wear(skin);
        break;
    case Wear::Cape:
        look->wearCape(cape);
        break;
    case Wear::TakeOff:
        cape.clear();
        tryingCape = true;
        look->wearCape(cape);
        break;
    case Wear::Nothing:
        break;
    }
}

// ---- Messages ----

void SkinPage::say(const QString& text, Need next) {
    problem = text;
    need = next;
    refresh();
}

void SkinPage::act() {
    switch (need) {
    case Need::Password:
        emit unlockRequested();
        break;
    case Need::SignIn:
        emit signInRequested();
        break;
    case Need::Retry:
        if (look->running())
            session->open();
        else
            begin();
        break;
    case Need::Nothing:
        look->again();
        break;
    }
}

void SkinPage::refresh() {
    const LookState& now = look->state();
    const bool live = look->running();
    if (now.busy || !now.signIn)
        hearing->stop();
    if (now.result && !now.busy)
        ordered = false;
    // The token works, so another day it may be refused and renewed once more.
    if (live && now.loaded && !now.busy && !now.problem && need == Need::Nothing && problem.isEmpty())
        renewed = false;
    if (live && now.signIn && !now.busy && !hearing->isActive() && !withoutSignIn() && need == Need::Nothing && problem.isEmpty()) {
        // The saved token may have been replaced elsewhere; one new one, then the player has to help.
        if (!renewed) {
            renewed = true;
            resend = ordered;
            say(QStringLiteral("Renewing your sign-in..."), Need::Nothing);
            session->open(true);
            return;
        }
        problem = QStringLiteral("Minecraft did not accept your sign-in. Sign in again.");
        need = Need::SignIn;
    }
    if (now.busy)
        dismissed = false;
    if (live && !now.worn.id.isEmpty())
        emit wornSeen(now.account, look->picture(now.worn.picture).whole);
    if (now.opened != opened) {
        opened = now.opened;
        if (!opened.id.isEmpty()) {
            skin = opened;
            tryingSkin = true;
            player->turnTo(PlayerView::kFront);
        }
    }
    if (tryingSkin && skin == now.worn)
        tryingSkin = false;
    if (tryingCape && (cape == now.wornCape() || (!now.loaded && !now.busy)))
        tryingCape = false;

    // Loading: until it is known what the account wears, and then until the pictures of its capes are here. While a
    // picture is only missing the engine is not busy, and other work has words.
    const bool stale = hearing->isActive() && now.problem;     // about the token before
    const bool loading = live && !now.loaded && (somebody || session->known()) && need == Need::Nothing && (!now.problem || stale || !problem.isEmpty());
    const bool drawing = live && now.loaded && now.busy && now.text.isEmpty()
        && std::any_of(now.capes.begin(), now.capes.end(), [](const LookCape& each) { return each.picture.isEmpty(); });
    soon->expect(loading || drawing);
    const bool shapes = soon->shows(), blank = soon->holds(), empty = loading || blank;

    const LookSkin shown = tryingSkin ? skin : now.worn.id.isEmpty() ? now.stock : now.worn;
    const QString shownCape = tryingCape ? cape : now.wornCape();
    const bool own = !shown.id.isEmpty() && shown.id != now.stock.id;
    const bool calm = live && !now.busy;

    name->setText(name->fontMetrics().elidedText(now.name.isEmpty() && live ? known : now.name, Qt::ElideRight, kPlayerWidth - 12));
    QImage capePicture;
    for (const LookCape& each : now.capes)
        if (each.id == shownCape && !each.picture.isEmpty())
            capePicture = look->picture(each.picture).whole;
    // Nobody else's skin while that of the account is on its way.
    const bool nobody = empty && !tryingSkin;
    player->setLook(&look->model(), nobody ? QImage() : look->picture(shown.picture).whole, shown.slim, nobody ? QImage() : capePicture);
    player->setExpected(arriving->isActive() || (nobody && shapes));

    arms->setCurrent(shown.slim ? 1 : 0);
    arms->setEnabled(calm && own);

    // What is being tried on in this tab comes first, then in the other.
    const bool onCapes = tabs->current() == 1;
    if (tryingSkin && !(onCapes && tryingCape))
        wearing = Wear::Skin;
    else if (tryingCape && !cape.isEmpty())
        wearing = Wear::Cape;
    else if (onCapes || tryingCape)
        wearing = Wear::TakeOff;
    else
        wearing = Wear::Nothing;
    wear->setText(wearing == Wear::Cape ? QStringLiteral("Wear cape") : wearing == Wear::TakeOff ? QStringLiteral("Take off") : QStringLiteral("Wear skin"));
    setPrimary(wear, wearing == Wear::TakeOff ? tryingCape : wearing != Wear::Nothing);
    wear->setEnabled(live && now.ready && wearing != Wear::Nothing && (wearing != Wear::TakeOff || !now.wornCape().isEmpty()));

    if (resend && wear->isEnabled() && !now.problem && !hearing->isActive() && need == Need::Nothing && problem.isEmpty()) {
        resend = false;
        QTimer::singleShot(0, this, &SkinPage::wearNow);
    }

    auto tile = [&](const QString& label, const QImage& picture, bool worn, bool looking) {
        LookTile result;
        result.name = label;
        result.picture = picture;
        result.worn = worn;
        result.shown = looking;
        result.enabled = calm;
        return result;
    };
    QVector<LookTile> tiles;
    LookTile file = tile(choosing ? QStringLiteral("Choosing...") : QStringLiteral("Upload"), {}, false, false);
    file.sign = LookTile::Sign::Plus;
    file.enabled = calm && now.loaded && !choosing;
    tiles << file;
    const auto fill = [&](const char* what, const LookTiles* list) {
        const int count = Skeleton::last(QLatin1String(what), list->fits());
        while (tiles.size() < count)
            tiles << LookTile::shape();
    };
    if (shapes && (blank || (loading && now.skins.isEmpty())))
        fill("skins", skins);
    else for (const LookSkin& each : now.skins) {
        const LookPicture picture = look->picture(each.picture);
        const QString label = !each.name.isEmpty() ? each.name : each.worn ? QStringLiteral("Worn") : each.slim ? QStringLiteral("Slim") : QStringLiteral("Classic");
        tiles << tile(label, each.slim ? picture.slim : picture.front, each.worn, each == shown || (each.worn && !tryingSkin));
        tiles.last().removable = live;
    }
    skins->setTiles(tiles);
    if (live && now.loaded && !now.busy && !blank)
        Skeleton::remember(QStringLiteral("skins"), int(tiles.size()));

    tiles.clear();
    if (shapes && empty) {
        fill("capes", capes);
    } else if (!now.capes.isEmpty()) {
        tiles << tile(QStringLiteral("No cape"), {}, now.loaded && now.wornCape().isEmpty(), shownCape.isEmpty());
        tiles.last().sign = LookTile::Sign::Cross;
        for (const LookCape& each : now.capes) {
            tiles << tile(each.name, look->picture(each.picture).front, each.worn, each.id == shownCape);
            if (shapes && drawing && each.picture.isEmpty())
                tiles.last().soon = LookTile::Soon::Picture;
        }
    }
    if (live && now.loaded && !now.busy && !blank)
        Skeleton::remember(QStringLiteral("capes"), int(tiles.size()));
    capes->setTiles(tiles);
    capes->setVisible(!tiles.isEmpty());
    capesHint->setVisible(tiles.isEmpty());
    capesHint->setText(now.loaded && !blank ? QStringLiteral("This account has no capes. Minecraft gives them out at events.") : QString());

    // Needing a password or a sign-in is a next step, not a failure.
    const bool bad = !stale && need != Need::Password && need != Need::SignIn && ((!problem.isEmpty() && need == Need::Retry) || (problem.isEmpty() && now.problem));
    QString text = !problem.isEmpty() ? problem : stale ? QStringLiteral("Renewing your sign-in...") : !live ? QString() : loading || (now.result && dismissed) ? QString() : now.text;
    if (live && now.result && !dismissed && !text.isEmpty()) {
        if (!messageTimer->isActive())
            messageTimer->start();
    } else {
        messageTimer->stop();
    }
    status->setText(text);
    status->setStyleSheet(QStringLiteral("color: %1;").arg(QColor(Color::Value).name()));
    message->setStyleSheet(QStringLiteral("QFrame#lookMessage { background-color: #1B1B1E; border: none; border-left: 3px solid %1; }")
                               .arg(bad ? QColor(Color::Danger).name() : tint(Color::Accent).name()));
    action->setText(need == Need::Password ? QStringLiteral("Unlock") : need == Need::SignIn ? QStringLiteral("Sign in") : QStringLiteral("Try again"));
    setPrimary(action, need == Need::Password || need == Need::SignIn);
    action->setVisible(need != Need::Nothing || (problem.isEmpty() && now.problem && !stale));
    action->setEnabled(need != Need::Nothing || now.again);
    message->setVisible(!text.isEmpty());
    placeMessage();

    if (!placed && onCapes && !now.wornCape().isEmpty() && isVisible()) {
        placed = true;
        for (int i = 0; i < now.capes.size(); ++i)
            if (now.capes[i].worn)
                // After the list has taken in its new tiles.
                QTimer::singleShot(0, this, [this, i]() { capeScroll->reveal(i + 1, false); });
    }
}

void SkinPage::resizeEvent(QResizeEvent* event) {
    ConfigurationPage::resizeEvent(event);
    placeMessage();
}

// At the end of the list; in the middle of it while there is nothing to cover.
void SkinPage::placeMessage() {
    if (!message->isVisibleTo(this))
        return;
    layout()->activate();
    const QRect list(lists->mapTo(this, QPoint()), lists->size());
    const int width = list.width() - 9;     // without the scroll bar
    message->setFixedWidth(width);
    message->layout()->invalidate();
    const int height = message->layout()->heightForWidth(width);
    message->setFixedHeight(height);
    message->move(list.left(), look->state().loaded ? list.bottom() + 1 - height : list.top() + (list.height() - height) / 2);
    message->raise();
}
