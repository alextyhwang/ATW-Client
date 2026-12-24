//
// Created by nils on 11/4/21.
//

#ifndef LUNAR_CLIENT_QT_MAINWINDOW_H
#define LUNAR_CLIENT_QT_MAINWINDOW_H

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

#ifdef INCLUDE_UPDATER
#include "updater/updatechecker.h"
#endif

class QLabel;
class QStackedWidget;
class AccountPlate;
class CustomTabBar;
class CustomTitleBar;
class LaunchButton;
class LaunchShow;
class PasswordPipe;
class SetupView;
class VersionPanel;
class VersionStore;
class WindowFrame;

class MainWindow : public QMainWindow {
Q_OBJECT
public:
    explicit MainWindow(QWidget* parent = nullptr);
    ~MainWindow() override;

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
    // What atw-launch does before the game, such as downloading, or why something is missing.
    void tellDoing(bool again = false);
    // Plays the launcher turning into the game over this window.
    void playShow(const QRect& frameRect);
    QRect globalFrame() const;
#endif
private slots:
    void resetLaunchButtons();
    void updateLaunchButtonState();
    void errorCallback(const QString& message);

#ifdef INCLUDE_UPDATER
    void updateAvailable(const QString& url);
    void noUpdatesAvailable();
#endif
private:
    WindowFrame* frame = nullptr;
    CustomTabBar* tabBar = nullptr;
    QStackedWidget* pageStack = nullptr;
    QStackedWidget* screens = nullptr;
    QStackedWidget* lower = nullptr;     // under LAUNCH: the tabs with their card, or the version panel
    VersionPanel* versionPanel = nullptr;
    VersionStore* versions = nullptr;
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
    LaunchShow* launchShow = nullptr;
    SetupView* setup = nullptr;      // also while it finishes something behind the launcher
    bool startsWhenSettled = false;  // LAUNCH was pressed before that
    QPointer<PasswordPipe> passwordPipe;    // until atw-launch has read it
    bool showPending = false;        // waiting for a sign-in window to be answered
    QString doing;                   // the last words from atw-launch
#endif

    Config config;

#ifdef INCLUDE_UPDATER
    UpdateChecker updaterChecker;
#endif
};


#endif //LUNAR_CLIENT_QT_MAINWINDOW_H
