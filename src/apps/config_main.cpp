#include <QApplication>

#include "gui/mainwindow.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/smoothscroll.h"
#include "launch/launchshow.h"
#include "util/linuxdesktop.h"

#ifndef Q_OS_MACOS
#include <QCryptographicHash>
#include <QLocalServer>
#include <QLocalSocket>

#include "util/fs.h"

#ifdef Q_OS_WIN
#include <windows.h>
#endif

namespace {
// One launcher for each package: a second start brings the first one to the front, also one that is hidden while the game runs.
// (A Mac does that itself.) The name is a socket in the user's own
// runtime folder, and only that user may knock.
bool alreadyOpen(QLocalServer& door) {
    const QString name = QStringLiteral("atw-client-") + QString::fromLatin1(QCryptographicHash::hash(FS::getPackageRoot().toUtf8(), QCryptographicHash::Sha1).toHex().left(16));
    QLocalSocket knock;
    knock.connectToServer(name);
    if (knock.waitForConnected(1000)) {
#ifdef Q_OS_WIN
        AllowSetForegroundWindow(ASFW_ANY);
#endif
        // A Wayland desktop only lets a window come forward with the pass its starter got.
        knock.write(qgetenv("XDG_ACTIVATION_TOKEN") + '\n');
        knock.waitForBytesWritten(1000);
        return true;
    }
    QLocalServer::removeServer(name);       // left by one that was killed
    door.setSocketOptions(QLocalServer::UserAccessOption);
    door.listen(name);
    return false;
}
}
#endif

int main(int argc, char *argv[]) {
#ifdef Q_OS_LINUX
    LinuxDesktop::beforeApplication();
#endif
    QApplication app(argc, argv);
#ifdef Q_OS_LINUX
    LinuxDesktop::afterApplication();
#endif
#ifndef Q_OS_MACOS
    QLocalServer door;
    if (alreadyOpen(door))
        return 0;
#endif
#ifdef Q_OS_LINUX
    LinuxDesktop::addToMenu();
#endif
    QApplication::setApplicationName(QStringLiteral("atw-config"));
    QApplication::setApplicationDisplayName(QStringLiteral("ATW Client Settings"));
    // Fusion, the bundled pixel font, palette and stylesheet (docs/UI_DESIGN.md).
    AtwTheme::installApplicationTheme(app);
    SmoothScroll::install(app, LaunchShow::reducedMotion());

    MainWindow mainWindow;
    mainWindow.show();
#ifndef Q_OS_MACOS
    QObject::connect(&door, &QLocalServer::newConnection, &mainWindow, [&door, &mainWindow]() {
        QLocalSocket* knock = door.nextPendingConnection();
        QObject::connect(knock, &QLocalSocket::disconnected, knock, &QObject::deleteLater);
        QObject::connect(knock, &QLocalSocket::readyRead, &mainWindow, [knock, &mainWindow]() {
            if (const QByteArray pass = knock->readLine().trimmed(); !pass.isEmpty())
                qputenv("XDG_ACTIVATION_TOKEN", pass);
            mainWindow.bringForward();
        });
    });
#endif
    return QApplication::exec();
}
