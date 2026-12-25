#include <QApplication>
#include <QProcess>

#include "gui/mainwindow.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/smoothscroll.h"
#include "launch/launchshow.h"
#include "updater/swap.h"
#include "util/fs.h"
#include "util/linuxdesktop.h"
#include "util/macdesktop.h"

#ifndef Q_OS_MACOS
#include <QCryptographicHash>
#include <QLocalServer>
#include <QLocalSocket>

#ifdef Q_OS_WIN
#include <windows.h>
#endif

namespace {
// One launcher for each package: a second start brings the first one to the front, also one that is hidden while the game runs.
// (A Mac does that itself.) The name is a socket in the user's own
// runtime folder, and only that user may knock.
QString doorName() {
    return QStringLiteral("atw-client-") + QString::fromLatin1(QCryptographicHash::hash(FS::getPackageRoot().toUtf8(), QCryptographicHash::Sha1).toHex().left(16));
}

void openDoor(QLocalServer& door) {
    QLocalServer::removeServer(doorName());       // left by one that was killed
    door.setSocketOptions(QLocalServer::UserAccessOption);
    door.listen(doorName());
}

bool alreadyOpen(QLocalServer& door) {
    QLocalSocket knock;
    knock.connectToServer(doorName());
    if (knock.waitForConnected(1000)) {
#ifdef Q_OS_WIN
        AllowSetForegroundWindow(ASFW_ANY);
#endif
        // A Wayland desktop only lets a window come forward with the pass its starter got.
        knock.write(qgetenv("XDG_ACTIVATION_TOKEN") + '\n');
        knock.waitForBytesWritten(1000);
        return true;
    }
    openDoor(door);
    return false;
}
}
#endif

int main(int argc, char *argv[]) {
#ifdef Q_OS_LINUX
    LinuxDesktop::beforeApplication();
#endif
#ifdef Q_OS_MACOS
    MacDesktop::waitToBeAsked();
#endif
    QApplication app(argc, argv);
#ifdef Q_OS_LINUX
    LinuxDesktop::afterApplication();
#endif
    // The launcher that was here before made itself new, started this one and closed its door.
    const QStringList arguments = QCoreApplication::arguments();
    const bool updated = arguments.contains(QStringLiteral("--updated"));
#ifndef Q_OS_MACOS
    QLocalServer door;
    if (updated)
        openDoor(door);
    else if (alreadyOpen(door))
        return 0;
#endif
    // An update that was cut off is finished or taken back first, and then other programs are here than the one that runs.
    switch (Swap::settle(FS::getPackageRoot(), true, updated)) {
    case Swap::Start::Go:
        break;
    case Swap::Start::Again:
#ifndef Q_OS_MACOS
        door.close();
#endif
        QProcess::startDetached(FS::program(QStringLiteral("atw-config")), {}, FS::getPackageRoot());
        return 0;
    case Swap::Start::Leave:
        return 0;
    }
#ifdef Q_OS_LINUX
    LinuxDesktop::addToMenu();
#endif
    QApplication::setApplicationName(QStringLiteral("atw-config"));
    QApplication::setApplicationDisplayName(QStringLiteral("ATW Client Settings"));
    // Fusion, the bundled pixel font, palette and stylesheet (docs/UI_DESIGN.md).
    AtwTheme::installApplicationTheme(app);
    SmoothScroll::install(app, LaunchShow::reducedMotion());

    MainWindow mainWindow;
    QRect place;
    if (const QStringList numbers = arguments.value(arguments.indexOf(QStringLiteral("--updated")) + 1).split(QLatin1Char(',')); updated && numbers.size() == 4)
        place = QRect(numbers[0].toInt(), numbers[1].toInt(), numbers[2].toInt(), numbers[3].toInt());
    mainWindow.arrive(place);
#ifndef Q_OS_MACOS
    QObject::connect(&mainWindow, &MainWindow::replaced, &door, [&door](bool yes) { yes ? door.close() : openDoor(door); });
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
