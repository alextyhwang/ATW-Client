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

#include "auth/accountsession.h"
#include "core/versions/gameversions.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/looktiles.h"
#include "gui/widgets/playerview.h"
#include "gui/widgets/segmentswitch.h"
#include "gui/widgets/widgetutils.h"

using namespace AtwTheme;

namespace {
constexpr int kPlayerWidth = 172;
constexpr int kGap = 14;
constexpr int kResultMs = 5000;    // how long "Cape changed" and the like stay
constexpr int kKeepMs = 20000;      // how long the engine stays after leaving the tab
constexpr int kLookMs = 400;        // how often to look whether its files have arrived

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
}

SkinPage::SkinPage(Config& config, QWidget* parent) : ConfigurationPage(config, parent) {
    look = new LookClient(this);
    connect(look, &LookClient::changed, this, &SkinPage::refresh);
    connect(look, &LookClient::ended, this, [this]() {
        say(QStringLiteral("The skin page stopped. Try again."), Need::Retry);
    });
    session = new AccountSession(config.msaClientId, this);
    connect(session, &AccountSession::ready, this, [this](const QString& id, const QString& token) {
        say({}, Need::Nothing);
        look->open(id, token);
        if (renewed)
            look->again();
    });
    connect(session, &AccountSession::locked, this, [this]() {
        say(QStringLiteral("Enter your master password to see your skin and capes."), Need::Password);
    });
    connect(session, &AccountSession::signedOut, this, [this]() {
        say(QStringLiteral("Sign in to see and change your skin and capes."), Need::SignIn);
    });
    connect(session, &AccountSession::failed, this, [this](const QString& message) { say(message, Need::Retry); });
    idle = new QTimer(this);
    idle->setSingleShot(true);
    idle->setInterval(kKeepMs);
    connect(idle, &QTimer::timeout, look, &LookClient::stop);
    arriving = new QTimer(this);
    arriving->setInterval(kLookMs);
    connect(arriving, &QTimer::timeout, this, &SkinPage::begin);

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
    QPushButton* turn = button(QStringLiteral("Turn"));
    undoButton = button(QStringLiteral("Undo"));
    connect(turn, &QPushButton::clicked, player, &PlayerView::turnAround);
    connect(undoButton, &QPushButton::clicked, this, &SkinPage::undo);
    QHBoxLayout* views = row();
    views->addWidget(turn, 1);
    views->addWidget(undoButton, 1);
    QVBoxLayout* left = new QVBoxLayout(panel);
    left->setContentsMargins(6, 10, 6, 6);
    left->setSpacing(6);
    left->addWidget(name);
    left->addWidget(player, 1);
    left->addWidget(arms);
    left->addLayout(views);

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
    // A new file first, then the skins worn before, then Minecraft's own.
    connect(skins, &LookTiles::picked, this, [this](int index) {
        const QVector<LookSkin>& recent = look->state().recent;
        if (index == 0)
            chooseFile();
        else if (index <= recent.size())
            tryOn(recent[index - 1]);
        else
            tryOn(look->state().stock);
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
}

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
    undo();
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
    undo();
    if (isVisible())
        begin();
    else
        refresh();
}

void SkinPage::begin() {
    if (look->running())
        return;
    renewed = false;
    const bool started = look->start();
    if (!started && !GameVersions::installed(GameVersions::find(QLatin1String(GameVersions::kClassic)))) {
        // The small download brings the engine along with Minecraft 1.8.9.
        if (!arriving->isActive()) {
            arriving->start();
            player->setExpected(true);
            say(QStringLiteral("Minecraft is on its way. Your skin shows up here in a moment."), Need::Nothing);
        }
        return;
    }
    arriving->stop();
    player->setExpected(false);
    if (!started)
        return say(QStringLiteral("Java or an ATW file is missing. Unpack ATW again to get it back."), Need::Nothing);
    say({}, Need::Nothing);
    if (LookClient::isTest()) {
        const QList<AccountStore::AccountInfo> accounts = AccountStore::accounts();
        look->open(accounts.isEmpty() ? QStringLiteral("0123") : accounts.first().uuid, QStringLiteral("made-up-token-for-the-fake-server"));
    }
    else
        session->start();
}

// ---- Trying on ----

void SkinPage::tryOn(const LookSkin& other) {
    skin = other;
    tryingSkin = true;
    dismissed = true;
    player->turnTo(PlayerView::kFront);
    refresh();
}

void SkinPage::tryCape(const QString& id) {
    cape = id;
    tryingCape = true;
    dismissed = true;
    player->turnTo(PlayerView::kBack);
    refresh();
}

void SkinPage::undo() {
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
        session->unlock(window());
        break;
    case Need::SignIn:
        emit signInRequested();
        break;
    case Need::Retry:
        if (look->running())
            session->start();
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
    if (live && now.signIn && !now.busy && !LookClient::isTest() && need == Need::Nothing && problem.isEmpty()) {
        // The saved token may have been replaced elsewhere; one new one, then the player has to help.
        if (!renewed) {
            renewed = true;
            say(QStringLiteral("Renewing your sign-in..."), Need::Nothing);
            session->start(true);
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

    const LookSkin shown = tryingSkin ? skin : now.worn.id.isEmpty() ? now.stock : now.worn;
    const QString shownCape = tryingCape ? cape : now.wornCape();
    const bool trying = tryingSkin || tryingCape, own = !shown.id.isEmpty() && shown.id != now.stock.id;
    const bool calm = live && !now.busy;

    name->setText(name->fontMetrics().elidedText(now.name, Qt::ElideRight, kPlayerWidth - 12));
    QImage capePicture;
    for (const LookCape& each : now.capes)
        if (each.id == shownCape && !each.picture.isEmpty())
            capePicture = look->picture(each.picture).whole;
    player->setLook(&look->model(), look->picture(shown.picture).whole, shown.slim, capePicture);
    undoButton->setEnabled(trying);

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
    for (const LookSkin& each : now.recent) {
        const LookPicture picture = look->picture(each.picture);
        const bool worn = each == now.worn;
        tiles << tile(worn ? QStringLiteral("Worn") : each.slim ? QStringLiteral("Slim") : QStringLiteral("Classic"),
                      each.slim ? picture.slim : picture.front, worn, each == shown);
    }
    if (!now.stock.id.isEmpty()) {
        const LookPicture picture = look->picture(now.stock.picture);
        const bool worn = now.worn.id == now.stock.id;
        LookTile stock = tile(worn ? QStringLiteral("Worn") : QStringLiteral("Default"), now.stock.slim ? picture.slim : picture.front,
                              worn, now.loaded && shown.id == now.stock.id);
        stock.enabled = calm && now.loaded;
        tiles << stock;
    }
    skins->setTiles(tiles);

    tiles.clear();
    if (!now.capes.isEmpty()) {
        tiles << tile(QStringLiteral("No cape"), {}, now.loaded && now.wornCape().isEmpty(), shownCape.isEmpty());
        tiles.last().sign = LookTile::Sign::Cross;
        for (const LookCape& each : now.capes)
            tiles << tile(each.name, look->picture(each.picture).front, each.worn, each.id == shownCape);
    }
    capes->setTiles(tiles);
    capes->setVisible(!tiles.isEmpty());
    capesHint->setVisible(tiles.isEmpty());
    capesHint->setText(now.loaded ? QStringLiteral("This account has no capes. Minecraft gives them out at events.") : QString());

    // Needing a password or a sign-in is a next step, not a failure.
    const bool bad = need != Need::Password && need != Need::SignIn && ((!problem.isEmpty() && need == Need::Retry) || (problem.isEmpty() && now.problem));
    QString text = !problem.isEmpty() ? problem : !live ? QString() : now.result && dismissed ? QString() : now.text;
    if (live && text.isEmpty() && !now.loaded && !now.problem && problem.isEmpty())
        text = QStringLiteral("Loading your skin and capes...");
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
    action->setVisible(need != Need::Nothing || (problem.isEmpty() && now.problem));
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
