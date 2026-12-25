//
// Created by nils on 11/4/21.
//

#ifndef LUNAR_CLIENT_QT_OFFLINELAUNCHER_H
#define LUNAR_CLIENT_QT_OFFLINELAUNCHER_H

#include <QObject>
#include <QProcess>
#include <QSize>

#include "launcher.h"


class OfflineLauncher : public Launcher{
Q_OBJECT
public:
    explicit OfflineLauncher(const Config& config, const bool useCustomAssetIndex, const QString& customAssetIndex, QObject* parent = nullptr);

    bool launch();
    // Skips accounts.json and starts with the offline "0" token.
    void setOfflineMode(bool offline) { offlineMode = offline; }
    // Lets the game answer the launch animation (launchshow.h) through files here.
    // The Mac: our library in Java, so that the game comes to the front only when the player asks for it (src/mac/front.mm). Empty elsewhere.
    static QStringList manners(const QString& showFolder);
    void setShow(const QString& folder, bool calm) { showFolder = folder; reducedMotion = calm; }
    // Lines for the log of the next start, which begins empty. Not for 1.8.9.
    void setNotes(const QStringList& lines) { notes = lines; }
    // Runs only the preparation of launch/preparation.h: no game, no window, below everything else on this computer. list is the file with the classes.
    void setPreparing(const QString& list, bool alone) { preparing = list; preparesAlone = alone; }
    qint64 pid() const { return launchedPid; }
    // The game of 1.8.9 that was started last has an account.
    bool signedIn() const { return withAccount; }
    // Of the game that ended last.
    int exitCode() const { return lastExitCode; }
    // The same as Windows has it, also when Java was stopped hard.
    quint32 code() const { return lastCode; }
    // The next starts leave out every mod but ATW's own, without switching anything. Not for 1.8.9.
    void setOnlyOurs(bool only) { onlyOurs = only; }
    // The size the game window opens at when it is not full screen.
    static QSize gameWindowSize(const Config& config);
    bool isProcessRunning() const;
    void endProcess();

signals:
    void error(const QString& message);
    void processStarted();
    void processFinished();

private slots:
    void onProcessFinished(int exitCode, QProcess::ExitStatus status);

private:
#ifdef Q_OS_WIN
    void scheduleRenderCore();
#endif
    static QString resolveJavaExecutable(const QString& path);
    static QString findJavaExecutable(const QString& gameVersion);
    static QStringList sanitizeJvmArgs(const QStringList& args, QStringList* removedArgs = nullptr);
    static void sanitizeMinecraftOptions(const QString& gameDir, int maxFps);
    static bool isPidRunning(qint64 pid);
    void scheduleMinecraftWindowIcon(qint64 pid);
    struct Account { QString accessToken, username, uuid, userProperties; };
    // Every version but 1.8.9, in modernlaunch.cpp.
    bool launchModern(const Account& account);

    QProcess* process = nullptr;
    qint64 launchedPid = 0;
    int lastExitCode = 0;
    quint32 lastCode = 0;
    bool onlyOurs = false;
    bool offlineMode = false, withAccount = false;
    bool reducedMotion = false;
    // Below normal priority, without a console, and with a log of its own.
    void behind(const QString& logs);
    QString showFolder, preparing;
    bool preparesAlone = false;      // on one thread
    QStringList notes;
};


#endif //LUNAR_CLIENT_QT_OFFLINELAUNCHER_H
