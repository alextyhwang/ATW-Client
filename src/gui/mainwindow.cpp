//
// Created by nils on 11/4/21.
//

#include "mainwindow.h"

#include <QApplication>
#include <QCloseEvent>
#include <QCoreApplication>
#include <QCursor>
#include <QElapsedTimer>
#include <QImage>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QFileSystemWatcher>
#include <QGuiApplication>
#include <QHBoxLayout>
#include <QIODevice>
#include <QLabel>
#include <QPainter>
#include <QProcess>
#include <QScreen>
#include <QScrollArea>
#include <QShortcut>
#include <QStackedWidget>
#include <QStyle>
#include <QVBoxLayout>

#include "pages/configurationpage.h"
#include "pages/gamepage.h"
#include "pages/logspage.h"
#include "pages/packspage.h"
#include "launch/closefade.h"
#include "launch/launcher.h"
#include "launch/launchshow.h"
#include "auth/accountsession.h"
#include "launch/preparation.h"
#include "auth/accountstore.h"
#include "auth/passwordpipe.h"
#include "buildconfig.h"
#include "config/accentsetting.h"
#include "core/versions/gameversions.h"
#include "core/versions/versiongroups.h"
#include "core/versions/versionstore.h"
#include "core/mods/weavemods.h"
#include "gui/style/atwtheme.h"
#include "core/look/facestore.h"
#include "core/shaders/lookstore.h"
#include "core/look/scenes.h"
#include "widgets/accountplate.h"
#include "widgets/versionpanel.h"
#include "widgets/customtabbar.h"
#include "widgets/fetchbutton.h"
#include "widgets/customtitlebar.h"
#include "widgets/launchbutton.h"
#include "widgets/passage.h"
#include "widgets/setupview.h"
#include "widgets/updatescene.h"
#include "widgets/updatesign.h"
#include "widgets/windowframe.h"
#include "util/fs.h"
#include "util/gamewindow.h"
#include "util/macdesktop.h"
#include "updater/updater.h"
#include "util/uisounds.h"

#ifdef ATW_CONFIG_ONLY
#ifdef Q_OS_WIN
#include <windows.h>
#else
#include <cerrno>
#include <csignal>
#include <sys/types.h>
#endif
#endif

using namespace AtwTheme;

namespace {
#ifdef ATW_CONFIG_ONLY
// A virus scanner reads a new program from end to end before it lets it start.
constexpr int kNewComesWithin = 60000;
#endif

QScrollArea* wrapPage(QWidget* page) {
    // Pages scroll only when the window is shorter than the Figma frame.
    QScrollArea* scroll = new QScrollArea();
    scroll->setObjectName(QStringLiteral("pageScroll"));
    scroll->setFrameShape(QFrame::NoFrame);
    scroll->setWidgetResizable(true);
    scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    scroll->setWidget(page);
    scroll->viewport()->setAutoFillBackground(false);
    page->setAutoFillBackground(false);
    return scroll;
}
}

#ifndef Q_OS_LINUX
static quintptr gameWindow() {
    QFile file(LaunchShow::file("pid"));
    return file.open(QIODevice::ReadOnly) ? CloseFade::find(file.readAll().trimmed().toLongLong()) : 0;
}
#endif

MainWindow::MainWindow(QWidget *parent) : QMainWindow(parent), config(Config::load()), offlineLauncher(config, false, NULL){
#ifdef ATW_CONFIG_ONLY
    setWindowTitle(QStringLiteral("ATW Config ") + BuildConfig::shown());
#else
    setWindowTitle(QStringLiteral("ATW Client ") + BuildConfig::shown());
#endif
    // Frameless, rounded Figma frame. The minimize hint keeps taskbar/Dock
    // minimizing working without drawing a native frame.
    setWindowFlags(Qt::FramelessWindowHint | Qt::Window | Qt::WindowMinimizeButtonHint);
    setAttribute(Qt::WA_TranslucentBackground);

    frame = new WindowFrame(this);
    const int m = WindowFrame::shadowMargin();

    titleBar = new CustomTitleBar(frame);
    account = new AccountPlate(config);
    titleBar->setAccount(account);
    connect(account, &AccountPlate::message, this, [this](const QString& text, bool error) { showStatus(text, error); });

    // LAUNCH, tabs and card share one pane so first-run setup can replace them.
    screens = new QStackedWidget(frame);
    screens->setObjectName(QStringLiteral("pageStack"));
    QWidget* pane = new QWidget(screens);
    screens->addWidget(pane);

    launchButton = new LaunchButton(pane);
    connect(launchButton, &QAbstractButton::clicked, this, &MainWindow::launchOrEndProcess);
    connect(launchButton, &LaunchButton::versionClicked, this, [this]() { showVersions(lower->currentWidget() != versionPanel); });

    versions = new VersionStore(this);
    connect(launchButton->fetchButton(), &QAbstractButton::clicked, this, [this]() { launchButton->fetchButton()->act(*versions); });
    lower = new QStackedWidget(pane);
    lower->setObjectName(QStringLiteral("pageStack"));
    QWidget* tabs = new QWidget(lower);
    lower->addWidget(tabs);
    versionPanel = new VersionPanel(versions, lower);
    lower->addWidget(versionPanel);
    connect(versionPanel, &VersionPanel::picked, this, &MainWindow::pickVersion);
    connect(versionPanel, &VersionPanel::closed, this, [this]() { showVersions(false); });
    told = new QTimer(this);
    told->setSingleShot(true);
    told->setInterval(0);
    connect(told, &QTimer::timeout, this, &MainWindow::tellVersion);
    connect(versions, &VersionStore::changed, this, [this](const QString& id) {
        if (versions->state(id) == VersionStore::State::Loading)
            coming = id;
        else if (coming == id)
            coming.clear();
        if (!told->isActive())
            told->start();
#ifdef ATW_CONFIG_ONLY
        QTimer::singleShot(0, this, &MainWindow::tellUpdate);
#endif
        if (id != startsWhenHere || versions->state(id) == VersionStore::State::Loading || versions->state(id) == VersionStore::State::Waiting)
            return;
        // Here now, or cancelled.
        startsWhenHere.clear();
        if (versions->state(id) == VersionStore::State::Ready && id == config.gameVersion)
            launchOrEndProcess();
    });
    connect(versions, &VersionStore::failed, this, [this](const QString& id, const QString& why) {
        if (id == startsWhenHere)
            startsWhenHere.clear();
        tellVersion();
        showStatus(why, true, 10000);
    });

    // Tab tray: 528 x 66 (9 px padding) holding the raised tabs.
    QFrame* tray = new QFrame(tabs);
    tray->setObjectName(QStringLiteral("tray"));
    tray->setFixedHeight(Metrics::TrayHeight);
    tabBar = new CustomTabBar(tray);
    QHBoxLayout* trayLayout = new QHBoxLayout(tray);
    // The tab edge is 4 px tall; it overhangs the 48 px slot by 1 px (Figma).
    trayLayout->setContentsMargins(Metrics::TrayPadding, Metrics::TrayPadding,
                                   Metrics::TrayPadding, Metrics::TrayPadding - 1);
    trayLayout->addWidget(tabBar);

    // Content card: 528 wide with 18 px padding.
    QFrame* card = new QFrame(tabs);
    card->setObjectName(QStringLiteral("card"));
    pageStack = new QStackedWidget(card);
    pageStack->setObjectName(QStringLiteral("pageStack"));
    QVBoxLayout* cardLayout = new QVBoxLayout(card);
    cardLayout->setContentsMargins(Metrics::CardPadding, Metrics::CardPadding,
                                   Metrics::CardPadding, Metrics::CardPadding);
    cardLayout->addWidget(pageStack);

    pages = {
        new GamePage(config),
        new ModsPage(config),
        new PacksPage(config),
        skinPage = new SkinPage(config, account->session())
    };
    for (ConfigurationPage* page : pages) {
        tabBar->addTab(page->title());
        pageStack->addWidget(wrapPage(page));
    }
    connect(tabBar, &QTabBar::currentChanged, pageStack, &QStackedWidget::setCurrentIndex);
    connect(skinPage, &SkinPage::signInRequested, account, &AccountPlate::signIn);
    connect(skinPage, &SkinPage::unlockRequested, account, [this]() { account->unlock(); });
    connect(skinPage, &SkinPage::wornSeen, account->faceStore(), &FaceStore::learn);
    connect(account, &AccountPlate::accountChanged, skinPage, &SkinPage::accountChanged);

    // The logs take the place of all of this while they are open.
    logsPage = new LogsPage(config);
    QFrame* logsCard = new QFrame();
    logsCard->setObjectName(QStringLiteral("card"));
    QVBoxLayout* logsLayout = new QVBoxLayout(logsCard);
    logsLayout->setContentsMargins(Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding, Metrics::CardPadding);
    logsLayout->addWidget(logsPage);
    logsScreen = new QWidget(screens);
    QVBoxLayout* logsMargin = new QVBoxLayout(logsScreen);
    logsMargin->setContentsMargins(0, Metrics::Margin, 0, 0);
    logsMargin->addWidget(logsCard);
    screens->addWidget(logsScreen);
    titleBar->logs()->show();
    connect(titleBar->logs(), &QAbstractButton::clicked, this, &MainWindow::showLogs);
    connect(logsPage, &LogsPage::closed, this, [this]() { showLogs(false); });
    QShortcut* leaveLogs = new QShortcut(QKeySequence(Qt::Key_Escape), logsScreen);
    connect(leaveLogs, &QShortcut::activated, this, [this]() { showLogs(false); });

    // Vertical rhythm follows the Figma frame: title row at 22, LAUNCH at 107,
    // tray at 210, card at 288 and a 27 px bottom margin.
    QVBoxLayout* root = new QVBoxLayout(frame);
    root->setSpacing(0);
    root->setContentsMargins(m + Metrics::Margin, m + Metrics::TitleTop, m + Metrics::Margin, m + Metrics::BottomMargin);
    root->addWidget(titleBar);
    root->addWidget(screens, 1);
    QVBoxLayout* paneLayout = new QVBoxLayout(pane);
    paneLayout->setSpacing(0);
    paneLayout->setContentsMargins(0, 0, 0, 0);
    paneLayout->addSpacing(Metrics::LaunchTop - Metrics::LaunchRoomAbove - Metrics::TitleTop - Metrics::TitleRowHeight);
    paneLayout->addWidget(launchButton, 0, Qt::AlignHCenter);
    paneLayout->addSpacing(Metrics::TrayTop - (Metrics::LaunchTop + Metrics::LaunchFaceHeight + Metrics::LaunchEdge + Metrics::LaunchRoomAbove));
    paneLayout->addWidget(lower, 1);
    QVBoxLayout* tabsLayout = new QVBoxLayout(tabs);
    tabsLayout->setSpacing(0);
    tabsLayout->setContentsMargins(0, 0, 0, 0);
    tabsLayout->addWidget(tray);
    tabsLayout->addSpacing(Metrics::CardTop - (Metrics::TrayTop + Metrics::TrayHeight));
    tabsLayout->addWidget(card, 1);
    setCentralWidget(frame);

    // Transient status line in the frame's bottom margin (replaces a status bar).
    toast = new QLabel(frame);
    toast->setObjectName(QStringLiteral("toast"));
    toast->setAttribute(Qt::WA_TransparentForMouseEvents);
    toast->hide();
    toastTimer = new QTimer(this);
    toastTimer->setSingleShot(true);
    connect(toastTimer, &QTimer::timeout, toast, &QWidget::hide);

    for (int i = 0; i < pages.size(); ++i) {
        QShortcut* shortcut = new QShortcut(QKeySequence(Qt::CTRL | Qt::Key(Qt::Key_1 + i)), this);
        connect(shortcut, &QShortcut::activated, this, [this, i]() { tabBar->setCurrentIndex(i); });
    }
    QShortcut* closeShortcut = new QShortcut(QKeySequence::Close, this);
    connect(closeShortcut, &QShortcut::activated, this, &QWidget::close);

    // Opens at the Figma frame size; resizable, with the card absorbing changes.
    setMinimumSize(Metrics::FrameWidth + 2 * m, 560 + 2 * m);
    resize(Metrics::FrameWidth + 2 * m, Metrics::FrameHeight + 2 * m);
    fitToScreen();

#ifndef ATW_CONFIG_ONLY
    connect(&offlineLauncher, &OfflineLauncher::error, this, &MainWindow::errorCallback);
    connect(&offlineLauncher, &OfflineLauncher::processStarted, this, &MainWindow::updateLaunchButtonState);
    connect(&offlineLauncher, &OfflineLauncher::processFinished, this, &MainWindow::updateLaunchButtonState);

    processCheckTimer = new QTimer(this);
    connect(processCheckTimer, &QTimer::timeout, this, &MainWindow::updateLaunchButtonState);
    processCheckTimer->start(1000);

    resetLaunchButtons();
#else
    handoffTimer = new QTimer(this);
    handoffTimer->setInterval(250);
    connect(handoffTimer, &QTimer::timeout, this, &MainWindow::pollHandoff);
#ifdef Q_OS_MACOS
    MacDesktop::whenOpenedAgain([this]() { bringForward(); });
    // The player was in another program when the game was ready. Coming back leads to the game, and only after that to this window.
    connect(qApp, &QGuiApplication::applicationStateChanged, this, [this](Qt::ApplicationState state) {
        if (state != Qt::ApplicationActive || !std::exchange(gameFirst, false))
            return;
        // Not while macOS is still busy with this one.
        QTimer::singleShot(60, this, []() {
            if (const quintptr game = gameWindow())
                GameWindow::activate(game);
        });
    });
#endif
    // Nobody is asked to sign in here: the first start did, the button at the top left does, and LAUNCH asks before an online game.
#endif

    load();
    UiSounds::prepare();
    // A launcher that was just updated has a scene with sounds of its own.
    if (!QCoreApplication::arguments().contains(QStringLiteral("--updated")))
        UiSounds::play(UiSounds::Cue::Hello);
    UiSounds::attachToApplication();
    connect(static_cast<GamePage*>(pages.first()), &GamePage::accentSaveFailed, this, [this]() {
        showStatus(QStringLiteral("Couldn't save the color. Check that the ATW folder is writable."), true, 10000);
    });
#ifdef ATW_CONFIG_ONLY
    GamePage* game = static_cast<GamePage*>(pages.first());
    auto tellProtection = [this, game]() { game->showProtection(account->isSignedIn(), AccountStore::isPasswordProtected()); };
    connect(account, &AccountPlate::refreshed, this, tellProtection);
    tellProtection();
    connect(game, &GamePage::passwordRequested, account, &AccountPlate::setPassword);
    connect(game, &GamePage::passwordDropped, account, &AccountPlate::dropPassword);
    connect(game, &GamePage::importRequested, this, [this]() {
        if (handoffPid)
            return showStatus(QStringLiteral("Close the game first."));
        apply();
        showSetup(true);
    });
    // Right after a download, and after a change of the mods, the next start is made fast while nobody waits for it (launch/preparation.h).
    auto* preparing = new QTimer(this);
    preparing->setInterval(4000);
    connect(preparing, &QTimer::timeout, this, [this]() {
        if (handoffPid || launchShow || updateScene)
            return;
        // The one that starts next first, then the others that are here.
        const GameVersions::Version& next = GameVersions::find(config.gameVersion);
        if (Preparation::wanted(next))
            return Preparation::begin(next);
        for (const GameVersions::Version& other : GameVersions::all())
            if (versions->state(other.id) == VersionStore::State::Ready && Preparation::wanted(other))
                return Preparation::begin(other);
    });
    preparing->start();
    // The packs of the shader looks for the versions that are here, so that a click on one starts at once.
    auto* looks = new LookStore(LookStore::place(), this);
    auto* getting = new QTimer(this);
    getting->setInterval(20000);
    connect(getting, &QTimer::timeout, this, [this, looks]() {
        if (looks->busy() || !coming.isEmpty())
            return;     // a version on its way has the line for itself
        QStringList ready;
        for (const GameVersions::Version& each : GameVersions::all())
            if (versions->state(each.id) == VersionStore::State::Ready)
                ready << each.id;
        // Without internet the next try is a while away.
        if (ready == looksFor && sinceLooks.elapsed() < 30 * 60 * 1000)
            return;
        looksFor = ready;
        sinceLooks.start();
        QVector<ShaderLook::File> files;
        for (const QString& id : ready)
            files += LookStore::offered(id, GameVersions::gameDirectory(config, GameVersions::find(id)));
        looks->want(files);
    });
    getting->start();
    updateSign = new UpdateSign(frame);     // not in the row, which has no room for its light
    connect(updateSign, &QAbstractButton::clicked, this, &MainWindow::openUpdate);
    if ((updater = Updater::make(this)))
        connect(updater, &Updater::changed, this, &MainWindow::tellUpdate);
    if (AccentSetting::saved().isEmpty())
        showSetup();
#endif
}

MainWindow::~MainWindow() {
#ifdef ATW_CONFIG_ONLY
    // The handed-off launcher keeps running; only drop our observation handle.
    endHandoffTracking();
    if (passwordPipe)
        passwordPipe->disconnect(this);
#endif
}

void MainWindow::fitToScreen() {
    QScreen* screen = QGuiApplication::screenAt(QCursor::pos());
    if (!screen)
        screen = QGuiApplication::primaryScreen();
    if (!screen)
        return;
    const QRect available = screen->availableGeometry();
    const int m = WindowFrame::shadowMargin();
    // Small or scaled displays: keep the visible frame inside the work area and
    // let the settings card scroll instead.
    const int maxHeight = available.height() + 2 * m;
    if (minimumHeight() > maxHeight)
        setMinimumHeight(qMax(420, maxHeight));
    QSize size = this->size().boundedTo(QSize(available.width() + 2 * m, maxHeight));
    resize(size);
    move(available.center() - QPoint(size.width() / 2, size.height() / 2));
}

void MainWindow::resizeEvent(QResizeEvent* event) {
    QMainWindow::resizeEvent(event);
    positionToast();
}

void MainWindow::positionToast() {
    if (!toast || !frame)
        return;
#ifdef ATW_CONFIG_ONLY
    if (updateSign) {
        const QRect logs(titleBar->logs()->mapTo(frame, QPoint()), titleBar->logs()->size());
        const QRect face = updateSign->face();
        updateSign->move(logs.left() - 6 - face.right(), logs.top() + (logs.height() - face.height()) / 2 - face.top());
    }
#endif
    const QRect visible = frame->frameRect();
    toast->setMaximumWidth(visible.width() - 2 * Metrics::Margin);
    toast->adjustSize();
    const int y = visible.bottom() + 1 - Metrics::BottomMargin + (Metrics::BottomMargin - toast->height()) / 2;
    toast->move(visible.left() + (visible.width() - toast->width()) / 2, y);
}

void MainWindow::showStatus(const QString& message, bool error, int timeoutMs) {
    toast->setText(message);
    toast->setProperty("tone", error ? QStringLiteral("error") : QStringLiteral("info"));
    toast->setToolTip(message);
    toast->style()->unpolish(toast);
    toast->style()->polish(toast);
    positionToast();
    toast->show();
    toast->raise();
    toastTimer->start(timeoutMs);
}

void MainWindow::showLogs(bool show) {
    titleBar->logs()->setChecked(show);
    if (show == (screens->currentWidget() == logsScreen))
        return;
    if (show)
        behindLogs = screens->currentWidget();
    screens->setCurrentWidget(show ? logsScreen : behindLogs);
}

void MainWindow::showVersions(bool show) {
    if (show)
        versionPanel->setCurrent(config.gameVersion);
    lower->setCurrentIndex(show ? 1 : 0);
    launchButton->setPanelOpen(show);
}

void MainWindow::pickVersion(const QString& version) {
    if (version == config.gameVersion)
        return;
    // What the pages show belongs to the version they were filled for.
    apply();
    config.gameVersion = version;
    config.save();
    startsWhenHere.clear();
    versionPanel->setCurrent(version);
    static_cast<GamePage*>(pages.first())->showVersion();
    tellVersion();
}

void MainWindow::tellVersion() {
    const QString& id = config.gameVersion;
    const VersionStore::State state = versions->state(id);
    const bool loading = state == VersionStore::State::Loading || state == VersionStore::State::Waiting;
    const VersionStore::Progress progress = versions->progress(id);
    const qreal done = progress.total > 0 ? qBound<qreal>(0, qreal(progress.done) / qreal(progress.total), 1) : 0;
    launchButton->setProgress(loading ? done : -1, state == VersionStore::State::Waiting ? QStringLiteral("Waiting") : loading ? QStringLiteral("%1 %2%").arg(progress.words).arg(int(done * 100)) : QString());
    launchButton->fetchButton()->tell(*versions, id);
    QString remark = GameVersions::find(id).classic() ? QStringLiteral("Made for PvP") : GameVersions::updateName(id);
    if (state == VersionStore::State::Missing) {
        // The arrow beside it says that this is a download.
        const QString size = VersionPanel::size(versions->missingBytes(id));
        remark = size.isEmpty() ? QStringLiteral("Not here yet") : size;
    }
    // This one is here, and another is on its way.
    if (state == VersionStore::State::Ready && !coming.isEmpty() && coming != id) {
        const VersionStore::Progress other = versions->progress(coming);
        remark = QStringLiteral("%1 is coming, %2%").arg(coming).arg(other.total > 0 ? int(other.done * 100 / other.total) : 0);
    }
    launchButton->setVersion(id, remark);
    frame->setScene(Scenes::file(id, Scenes::Kind::Cover));
    launchButton->setToolTip(loading && startsWhenHere == id ? QStringLiteral("Starts by itself when the download is done") : QString());
}

void MainWindow::resetLaunchButtons() {
#ifdef ATW_CONFIG_ONLY
    return;
#else
    updateLaunchButtonState();
#endif
}

void MainWindow::updateLaunchButtonState() {
#ifdef ATW_CONFIG_ONLY
    return;
#else
    launchButton->setMode(offlineLauncher.isProcessRunning() ? LaunchButton::Mode::Close
                                                             : LaunchButton::Mode::Launch);
    launchButton->setEnabled(true);
#endif
}

void MainWindow::launchOrEndProcess() {
#ifdef ATW_CONFIG_ONLY
    if (handoffPid) {
        showStatus(QStringLiteral("ATW Client is already running."));
        return;
    }
    apply();
    config.save();
    if (setup && setup->settling()) {
        startsWhenSettled = true;
        return showStatus(QStringLiteral("Still copying your packs and settings. The game starts by itself."), false, 10000);
    }
    if (versions->state(config.gameVersion) != VersionStore::State::Ready) {
        // One press is enough: the game starts once it is here.
        startsWhenHere = config.gameVersion;
        versions->install(config.gameVersion);
        tellVersion();
        return;
    }
    showVersions(false);
    // Asked here, so that the skin page has the account too, and atw-launch does not ask again.
    bool offline = false;
    if (account->session()->needsPassword()) {
        const AccountPlate::Unlocked answer = account->unlock(true);
        if (answer == AccountPlate::Unlocked::No)
            return;
        offline = answer == AccountPlate::Unlocked::Offline;
    }
    if (!startLauncherHandoff(offline))
        return;
    launchButton->setMode(LaunchButton::Mode::Busy);
    showStatus(QStringLiteral("Starting Minecraft %1...").arg(config.gameVersion));
    handoffTimer->start();
    // atw-launch writes the same package logs this window shows.
    if (logsPage)
        logsPage->startPolling();
    // Without the start animation nothing tells when the game is there.
    if (config.closeOnLaunch && !LaunchShow::supported())
        hideForGame();
#else
    if (offlineLauncher.isProcessRunning()) {
        offlineLauncher.endProcess();
        if (logsPage)
            logsPage->stopPolling();
        return;
    }
    apply();
    if (offlineLauncher.launch()) {
        if (logsPage) {
            logsPage->startPolling();
            showLogs();
        }
        if (config.closeOnLaunch)
            close();
    }
#endif
}

#ifdef ATW_CONFIG_ONLY
void MainWindow::showSetup(bool onlyImport) {
    if (setup) {
        // The last one still has something to finish, such as copying worlds.
        if (screens->currentWidget() != setup)
            showStatus(QStringLiteral("Your things are still being copied."));
        return;
    }
    setup = new SetupView(onlyImport ? SetupView::Mode::ImportOnly : SetupView::Mode::FirstStart, config, account, versions, screens);
    titleBar->showNothing();
    titleBar->logs()->hide();
    screens->addWidget(setup);
    screens->setCurrentWidget(setup);
    connect(setup, &SetupView::finished, this, &MainWindow::leaveSetup);
    connect(setup, &SetupView::settled, this, &MainWindow::setupSettled);
    connect(setup, &SetupView::versionPicked, this, &MainWindow::pickVersion);
    connect(setup, &SetupView::message, this, [this](const QString& text, bool error) { showStatus(text, error, error ? 10000 : 6000); });
    connect(setup, &SetupView::saveFailed, static_cast<GamePage*>(pages.first()), &GamePage::accentSaveFailed);
}

// The setup becomes the launcher: it sinks away while LAUNCH and the tabs come up under it.
void MainWindow::leaveSetup() {
    if (!setup || screens->currentWidget() != setup)
        return;
    // With the account and the logs, which come back above it.
    if (!handover)
        handover = new Passage(frame, Passage::Ground::Anything);
    const QRect column = setup->column();
    handover->before((titleBar->geometry() | screens->geometry()) & QRect(screens->x() + column.x(), 0, column.width(), frame->height()));
    titleBar->showAccount(true);
    titleBar->logs()->show();
    screens->setCurrentIndex(0);
    // Packs and options may be others now.
    for (ConfigurationPage* page : pages)
        page->load();
    tellVersion();
    launchButton->setFocus(Qt::OtherFocusReason);
    tellUpdate();
    handover->go(Passage::Way::Sink);
    setupSettled();
}

void MainWindow::setupSettled() {
    if (!setup || screens->currentWidget() == setup)
        return;
    if (startsWhenSettled && !setup->settling()) {
        startsWhenSettled = false;
        QTimer::singleShot(0, this, &MainWindow::launchOrEndProcess);
    }
    if (setup->working())
        return;
    screens->removeWidget(setup);
    // Taking it apart takes longer than a picture on the screen, so not while it goes away.
    QTimer::singleShot(800, setup, &QObject::deleteLater);
    setup = nullptr;
}

bool MainWindow::startLauncherHandoff(bool offline) {
    const QString root = FS::getPackageRoot();
    const QFileInfo launcher(FS::program(QStringLiteral("atw-launch")));
    if (!launcher.isFile() || !launcher.isExecutable()) {
        showStatus(QStringLiteral("atw-launch is missing from this package."), true, 10000);
        return false;
    }
    qint64 pid = 0;
    QStringList arguments;
    const GameVersions::Version& version = GameVersions::find(config.gameVersion);
    const bool shows = LaunchShow::supported();
    // Files of an earlier start would still speak here.
    LaunchShow::clear();
    doing.clear();
    if (shows) {
        const QRect f = globalFrame();
        arguments << QStringLiteral("--origin") << QStringLiteral("%1,%2,%3,%4").arg(f.x()).arg(f.y()).arg(f.width()).arg(f.height())
                  << QStringLiteral("--launcher-window") << QString::number(quintptr(winId()));
        // Without a saved password, or with a mod gone, a window opens first; the show waits for it.
        AccountStore::SavedAccount saved;
        const AccountStore::LoadStatus status = offline ? AccountStore::LoadStatus::Ok : AccountStore::load(saved);
        showPending = (status == AccountStore::LoadStatus::Locked ? account->session()->needsPassword()
                       : status != AccountStore::LoadStatus::Ok && !AccountStore::hasUsableLunarAccount())
            || (version.classic() && !Atw::Core::WeaveMods::missing(Atw::Core::WeaveMods::list()).isEmpty());
    }
    if (offline)
        arguments << QStringLiteral("--offline");
    else if (!account->session()->password().isEmpty()) {
        passwordPipe = new PasswordPipe(account->session()->password(), this);
        arguments << QStringLiteral("--password-from") << passwordPipe->name();
    }
    const bool started = QProcess::startDetached(launcher.absoluteFilePath(), arguments, root, &pid) && pid > 0;
    if (passwordPipe)
        passwordPipe->answer(pid);
    if (!started) {
        showPending = false;
        showStatus(QStringLiteral("Could not start atw-launch."), true, 10000);
        return false;
    }
    handoffPid = pid;
    stays = quitting = false;
    skinPage->rest();
    account->setPlaying(true);
    if (updater)
        updater->rest(true);
    if (shows && !showPending)
        playShow(globalFrame());
#ifdef Q_OS_WIN
    handoffHandle = OpenProcess(SYNCHRONIZE | PROCESS_QUERY_LIMITED_INFORMATION, FALSE, DWORD(pid));
#endif
    return true;
}

void MainWindow::pollHandoff() {
    bool running = false;
#ifdef Q_OS_WIN
    running = handoffHandle && WaitForSingleObject(static_cast<HANDLE>(handoffHandle), 0) == WAIT_TIMEOUT;
#else
    running = handoffPid > 0 && (::kill(pid_t(handoffPid), 0) == 0 || errno == EPERM);
#endif
    if (running) {
        if (away && LaunchShow::supported() && (LaunchShow::has("quit") || LaunchShow::has("stop"))) {
            // The last picture of the game goes away over this window, or a question about it opens above.
            if (LaunchShow::has("quit"))
                launchButton->setMode(LaunchButton::Mode::Launch);
            comeBack(false);
        }
#ifdef Q_OS_MACOS
        // Now, not when atw-launch ends some seconds later: macOS would put another program in front until then.
        if (LaunchShow::has("quit") && !std::exchange(quitting, true) && MacDesktop::inFront())
            MacDesktop::comeForward();
#endif
        tellDoing();
        // The closing animation ends on this button, so it says LAUNCH again by then.
        if (LaunchShow::supported() && LaunchShow::has("quit"))
            launchButton->setMode(LaunchButton::Mode::Launch);
        // A question covers the start, or the game stopped and crash help may start it again.
        if (!launchShow && LaunchShow::supported() && LaunchShow::has("stop"))
            showPending = true;
        if (!launchShow && LaunchShow::supported() && LaunchShow::has("go") && !LaunchShow::has("drawn") && showPending) {
            showPending = false;
            playShow(globalFrame());
        }
        // The animation was ended early, and now the game is there.
        if (config.closeOnLaunch && !launchShow && !showPending && LaunchShow::supported() && LaunchShow::has("drawn") && !LaunchShow::has("quit") && !LaunchShow::has("stop"))
            hideForGame();
        return;
    }
    endHandoffTracking();
    if (updater)
        updater->rest(false);
    showPending = false;
    if (launchShow) {
        launchShow->leave();
        showStatus(QStringLiteral("The game closed while starting. The logs at the top right say why."), true, 10000);
    }
    if (logsPage)
        logsPage->stopPolling();
    comeBack(true);
#ifdef Q_OS_MACOS
    if (isVisible() && MacDesktop::inFront())
        MacDesktop::comeForward();
#endif
    // The game is over and this window is gone: nothing is left to stay for.
    if (!isVisible() && !launchShow)
        return QCoreApplication::quit();
    launchButton->setMode(LaunchButton::Mode::Launch);
    // atw-launch may have signed in or out; show the current account.
    account->setPlaying(false);
    account->refresh();
    if (account->session()->status() == AccountSession::Status::Locked)
        account->session()->open();
}

QRect MainWindow::globalFrame() const {
    const QRect r = frame->frameRect();
    return QRect(frame->mapToGlobal(r.topLeft()), r.size());
}

void MainWindow::playShow(const QRect& frameRect) {
    showLogs(false);     // the animation starts from LAUNCH
    const QRect local = frame->frameRect();
    QImage panel = frame->grabPanels();
    const QPoint corner = launchButton->mapTo(frame, QPoint()) - local.topLeft();
    const QRect button = launchButton->buttonRect().translated(corner);
    const double pixels = panel.width() / double(local.width());
    const QRect strip = launchButton->stripRect().translated(corner);
    const QImage version = panel.copy(QRectF(strip.x() * pixels, strip.y() * pixels, strip.width() * pixels, strip.height() * pixels).toAlignedRect());
    {
        // The animation draws the button itself.
        QPainter painter(&panel);
        painter.setCompositionMode(QPainter::CompositionMode_Clear);
        painter.fillRect(button.adjusted(-2, 0, 2, 4), Qt::transparent);
    }
    launchShow = new LaunchShow(LaunchShow::gameArea(config), {frameRect, button.translated(frameRect.topLeft()), panel, version, frame->sceneImage()}, config.gameVersion);
    // This window stays where it is, unseen, and is there again behind the game.
    connect(launchShow, &LaunchShow::covered, this, [this]() {
        setWindowOpacity(0);
#ifdef Q_OS_MACOS
        MacDesktop::putAway(this, true);
#endif
    });
    connect(launchShow, &LaunchShow::finished, this, [this]() {
        launchShow = nullptr;
        // The next flight can begin somewhere else, now that it is known how long this start took.
        QTimer::singleShot(500, this, [this]() { frame->setScene(Scenes::file(config.gameVersion, Scenes::Kind::Cover)); });
        if (LaunchShow::has("stop"))
            showPending = true;
        if (config.closeOnLaunch && !stays && isVisible() && LaunchShow::has("drawn") && !LaunchShow::has("quit") && !LaunchShow::has("stop")) {
            hideForGame();
        } else if (isVisible()) {
#ifdef Q_OS_MACOS
            const quintptr game = gameWindow();
            if (!game) {
                MacDesktop::putAway(this, false);
            } else {
                MacDesktop::putUnder(this, game);
                gameFirst = !MacDesktop::inFront();
            }
#endif
            setWindowOpacity(1);
            tellDoing(true);
        }
        // Closed now or while the animation played: the music still has to fade.
        if (!isVisible() && !away)
            QTimer::singleShot(UiSounds::kFadeMs, qApp, &QCoreApplication::quit);
    });
    launchShow->open();
    UiSounds::playOpening(false);
}

void MainWindow::tellUpdate() {
    if (!updater)
        return;
    const UpdateNews& news = updater->news();
    // Not beside a download or the first start: those have their own files on the way.
    const bool offers = news.step == UpdateNews::Step::Ready && !news.tried && !updateScene && coming.isEmpty() && !(setup && screens->currentWidget() == setup);
    if (offers)
        positionToast();
    offers ? updateSign->offer(news.newName.isEmpty() ? news.version : news.newName) : updateSign->take();
    if (updateScene)
        updateScene->tell(news, handoffPid != 0);
}

void MainWindow::openUpdate() {
    if (updateScene || launchShow)
        return;
    apply();
    config.save();
    showLogs(false);
    // The skins' Java has files of the package open.
    skinPage->rest();
    const QRect from(updateSign->mapTo(this, updateSign->face().topLeft()), updateSign->face().size());
    const QPixmap now = grab();
    updateScene = new UpdateScene(updater->news(), frame->sceneImage(), this);
    connect(updateScene, &UpdateScene::unfolded, frame, &QWidget::hide);
    connect(updateScene, &UpdateScene::folded, this, &MainWindow::startNew);
    connect(updateScene, &UpdateScene::again, this, [this]() { updater->wish(); });
    connect(updateScene, &UpdateScene::notNow, this, [this]() { closeUpdate(false); });
    updateScene->open(now, from);
    updateSign->take();
    updater->wish();
}

// The launcher is there again under the scene, which goes away over it.
void MainWindow::closeUpdate(bool play) {
    if (!updateScene)
        return;
    disconnect(updateScene, nullptr, this, nullptr);
    if (updater)
        updater->wish(false);
    frame->show();
    connect(updateScene, &UpdateScene::left, this, [this, play]() {
        updateScene->deleteLater();
        updateScene = nullptr;
        launchButton->setFocus(Qt::OtherFocusReason);
        tellUpdate();
        if (play)
            launchOrEndProcess();
    });
    updateScene->raise();
    updateScene->leave(frame->grab());
}

// The programs are the new ones and only the logo is left of this window. The new launcher draws the same logo at the same place, and says when.
void MainWindow::startNew() {
    emit replaced(true);
    const QRect place = geometry();
    qint64 pid = 0;
    const QStringList arguments{QStringLiteral("--updated"), QStringLiteral("%1,%2,%3,%4").arg(place.x()).arg(place.y()).arg(place.width()).arg(place.height())};
#ifdef Q_OS_WIN
    AllowSetForegroundWindow(ASFW_ANY);
#endif
    if (!QProcess::startDetached(FS::program(QStringLiteral("atw-config")), arguments, FS::getPackageRoot(), &pid))
        pid = 0;
#ifdef Q_OS_WIN
    const HANDLE process = pid ? OpenProcess(SYNCHRONIZE | PROCESS_TERMINATE, FALSE, DWORD(pid)) : nullptr;
    const auto runs = [process]() { return process && WaitForSingleObject(process, 0) == WAIT_TIMEOUT; };
    const auto end = [process]() { TerminateProcess(process, 1); WaitForSingleObject(process, 3000); };
    const auto forget = [process]() { if (process) CloseHandle(process); };
#else
    const auto runs = [pid]() { return pid > 0 && (::kill(pid_t(pid), 0) == 0 || errno == EPERM); };
    const auto end = [pid]() { ::kill(pid_t(pid), SIGKILL); };
    const auto forget = []() {};
#endif
    auto* wait = new QTimer(this);
    wait->setInterval(30);
    QElapsedTimer since;
    since.start();
    connect(wait, &QTimer::timeout, this, [=]() {
        const bool here = Updater::hasArrived();
        if (!here && runs() && since.elapsed() < kNewComesWithin)
            return;
        wait->stop();
        wait->deleteLater();
        if (here) {
            forget();
            hide();
            // Nothing is saved any more: the settings belong to the new one.
            return QCoreApplication::exit(0);
        }
        if (runs())
            end();
        forget();
        updater->undo();
        updateScene->unfold();
        emit replaced(false);
    });
    wait->start();
}

void MainWindow::arrive(const QRect& place) {
    const UpdateNews news = Updater::justMade();
    if (news.step != UpdateNews::Step::Done)
        return show();
    if (place.isValid())
        setGeometry(place);
    updateScene = new UpdateScene(news, QImage(Scenes::file(config.gameVersion, Scenes::Kind::Cover)), this);
    connect(updateScene, &UpdateScene::notNow, this, [this]() { closeUpdate(false); });
    connect(updateScene, &UpdateScene::play, this, [this]() { closeUpdate(true); });
    const QPixmap behind = grab();
    frame->hide();
    updateScene->arrive(behind);
    show();
    raise();
    activateWindow();
    // On the screen, and the program answers: that is as far as the old one has to look after it.
    QTimer::singleShot(80, this, []() { Updater::arrived(); });
}

void MainWindow::hideForGame() {
    if (away || stays || !isVisible())
        return;
    away = true;
    // The windows of the animation close after this one, and would be the last.
    QApplication::setQuitOnLastWindowClosed(false);
    if (logsPage)
        logsPage->stopPolling();
    hide();
#ifdef Q_OS_MACOS
    MacDesktop::showInDock(false);
    // The keyboard goes with this window. macOS gives it to nobody by itself when a program has no window left.
    if (const quintptr game = gameWindow(); game && GameWindow::activePid() == QCoreApplication::applicationPid())
        GameWindow::activate(game);
#endif
    // Next to a game this looks once a second whether it still runs. Everything else comes as a file.
    handoffTimer->setInterval(1000);
    if (LaunchShow::supported()) {
        signs = new QFileSystemWatcher({LaunchShow::folder()}, this);
        connect(signs, &QFileSystemWatcher::directoryChanged, this, &MainWindow::pollHandoff);
    }
}

void MainWindow::comeBack(bool inFront) {
    if (!away)
        return;
    away = false;
    if (signs)
        signs->deleteLater();       // maybe it is the one that called
    signs = nullptr;
    handoffTimer->setInterval(250);
    if (logsPage && handoffPid)
        logsPage->startPolling();
#ifdef Q_OS_WIN
    if (!inFront) {
        if (const quintptr game = gameWindow())
            SetWindowPos(HWND(winId()), HWND(game), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
    }
#endif
#ifdef Q_OS_MACOS
    MacDesktop::showInDock(true);
#endif
    setWindowOpacity(1);
    setAttribute(Qt::WA_ShowWithoutActivating, !inFront);
    show();
    setAttribute(Qt::WA_ShowWithoutActivating, false);
    if (inFront) {
        raise();
        activateWindow();
    }
    QApplication::setQuitOnLastWindowClosed(true);
}

void MainWindow::bringForward() {
    if (launchShow)
        return;     // the animation is on the screen, and this window under it
    if (away)
        stays = true;
    comeBack(true);
    setWindowState(windowState() & ~Qt::WindowMinimized);
    show();
    raise();
    activateWindow();
}

void MainWindow::tellDoing(bool again) {
    QFile file(LaunchShow::file("doing"));
    const QString words = file.open(QIODevice::ReadOnly) ? QString::fromUtf8(file.readAll()) : QString();
    if (words.isEmpty() || (words == doing && !again))
        return;
    doing = words;
    showStatus(words, false, 10000);
}

void MainWindow::endHandoffTracking() {
    if (handoffTimer)
        handoffTimer->stop();
#ifdef Q_OS_WIN
    if (handoffHandle)
        CloseHandle(static_cast<HANDLE>(handoffHandle));
#endif
    handoffHandle = nullptr;
    handoffPid = 0;
}
#endif

void MainWindow::closeEvent(QCloseEvent *event) {
    apply();
    config.save();
    event->accept();
    // Qt does not count this as the last window while the launch animation covers it,
    // so the program would stay behind without one.
#ifdef ATW_CONFIG_ONLY
    if (!launchShow)
        QTimer::singleShot(0, qApp, &QCoreApplication::quit);
#endif
}

void MainWindow::apply() {
    for(ConfigurationPage *page : pages) {
        page->apply();
    }
    config.modLoader = QStringLiteral("Optifine");
}

void MainWindow::load() {
    // A version that is not in this package any more falls back to 1.8.9.
    config.gameVersion = GameVersions::find(config.gameVersion).id;
    for(ConfigurationPage* page : pages){
        page->load();
    }
    tellVersion();
}


void MainWindow::errorCallback(const QString &message) {
    showStatus(message, true, 10000);
    if (logsPage) {
        logsPage->stopPolling();
        showLogs();
        logsPage->appendToMainLog(QStringLiteral("[Launcher Error] ") + message);
    }
}

