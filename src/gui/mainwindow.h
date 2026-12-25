//
// Created by nils on 11/4/21.
//

#ifndef LUNAR_CLIENT_QT_MAINWINDOW_H
#define LUNAR_CLIENT_QT_MAINWINDOW_H

#include <QElapsedTimer>
#include <QPointer>
#include <QMainWindow>
#include <QPushButton>
#include <QTimer>
#include <QStandardPaths>

#include "launch/offlinelauncher.h"
#include "launch/launcher.h"
#include "pages/configurationpage.h"
#include "pages/gamepage.h"
#include "pages/modspage.h"
#include "pages/logspage.h"
#include "pages/packspage.h"
#include "pages/skinpage.h"
#include "config/config.h"

class QFileSystemWatcher;
class QLabel;
class QStackedWidget;
class AccountPlate;
class CustomTabBar;
class CustomTitleBar;
class LaunchButton;
class LaunchShow;
class PasswordPipe;
class Passage;
class SetupView;
class UpdateScene;
class UpdateSign;
class Updater;
class VersionPanel;
class VersionStore;
class WindowFrame;

class MainWindow : public QMainWindow {
Q_OBJECT
public:
    explicit MainWindow(QWidget* parent = nullptr);
    ~MainWindow() override;
#ifdef ATW_CONFIG_ONLY
    // Somebody wants to see it: it was started again, or clicked in the Dock. Also while it is hidden for the game.
    void bringForward();
    // First, when an update was just made: from the logo in a window at this place, with what is new.
    void arrive(const QRect& place);

signals:
    // Another program is about to be this launcher, or it was not.
    void replaced(bool yes);
#endif

protected:
    void resizeEvent(QResizeEvent* event) override;

private:
    void launchOrEndProcess();
    void closeEvent(QCloseEvent* closeEvent) override;
    void apply();
    void load();
    void showStatus(const QString& message, bool error = false, int timeoutMs = 6000);
    void positionToast();
    void fitToScreen();
    void showLogs(bool show = true);
    void showVersions(bool show = true);
    void pickVersion(const QString& version);
    // The strip in LAUNCH: which version, or how far its download is.
    void tellVersion();
#ifdef ATW_CONFIG_ONLY
    // atw-config starts the canonical launcher, which owns sign-in and launch.
    bool startLauncherHandoff(bool offline);
    // The first start (setupview.h), shown until a color has been saved, or only its page for importing.
    void showSetup(bool onlyImport = false);
    void leaveSetup();
    // Lets the view go once nothing of it is on its way any more, and starts the game that waited for it.
    void setupSettled();
    void pollHandoff();
    void endHandoffTracking();
    // Out of sight while the game runs, and back when it leaves, stops or asks for something. In front, or below the game's last picture.
    void hideForGame();
    void comeBack(bool inFront);
    // What atw-launch does before the game, such as downloading, or why something is missing.
    void tellDoing(bool again = false);
    // Plays the launcher turning into the game over this window.
    void playShow(const QRect& frameRect);
    QRect globalFrame() const;
    // An update that is ready has a sign at the top; its scene lies over everything (updatescene.h).
    void tellUpdate();
    void openUpdate();
    void closeUpdate(bool play);
    void startNew();
#endif
private slots:
    void resetLaunchButtons();
    void updateLaunchButtonState();
    void errorCallback(const QString& message);

private:
    WindowFrame* frame = nullptr;
    CustomTabBar* tabBar = nullptr;
    QStackedWidget* pageStack = nullptr;
    QStackedWidget* screens = nullptr;
    QStackedWidget* lower = nullptr;     // under LAUNCH: the tabs with their card, or the version panel
    VersionPanel* versionPanel = nullptr;
    VersionStore* versions = nullptr;
    QStringList looksFor;                // the versions whose shader packs were asked for
    QElapsedTimer sinceLooks;
    QString coming;                      // the one that is being downloaded
    QTimer* told = nullptr;              // the store told something: tellVersion() once for all of it
    QString startsWhenHere;              // LAUNCH was pressed on this version, which is being downloaded
    LaunchButton* launchButton = nullptr;
    QLabel* toast = nullptr;
    QTimer* toastTimer = nullptr;

    QList<ConfigurationPage*> pages;

    OfflineLauncher offlineLauncher;
    LogsPage* logsPage = nullptr;
    QWidget* logsScreen = nullptr;
    QWidget* behindLogs = nullptr;   // the screen the logs were opened over
    CustomTitleBar* titleBar = nullptr;
    AccountPlate* account = nullptr;
    SkinPage* skinPage = nullptr;
    QTimer* processCheckTimer = nullptr;

#ifdef ATW_CONFIG_ONLY
    qint64 handoffPid = 0;
    void* handoffHandle = nullptr;   // Windows process handle while tracking
    QTimer* handoffTimer = nullptr;
    QFileSystemWatcher* signs = nullptr;    // the files of launchshow.h, while this window is away
    bool away = false;               // hidden for the game
    bool stays = false;              // brought back while it runs
    bool quitting = false;              // the player left the game, which ends now
    bool gameFirst = false;             // on the Mac: the game got ready while the player was in another program
    LaunchShow* launchShow = nullptr;
    SetupView* setup = nullptr;      // also while it finishes something behind the launcher
    Passage* handover = nullptr;     // from the setup to the launcher
    bool startsWhenSettled = false;  // LAUNCH was pressed before that
    QPointer<PasswordPipe> passwordPipe;    // until atw-launch has read it
    bool showPending = false;        // waiting for a sign-in window to be answered
    QString doing;                   // the last words from atw-launch
    Updater* updater = nullptr;      // null for a copy that does not update itself
    UpdateSign* updateSign = nullptr;
    UpdateScene* updateScene = nullptr;
#endif

    Config config;
};


#endif //LUNAR_CLIENT_QT_MAINWINDOW_H
