#include "linuxdesktop.h"

#ifdef Q_OS_LINUX
#include <QDBusConnection>
#include <QDBusMessage>
#include <QDBusVariant>
#include <QDir>
#include <QFile>
#include <QGuiApplication>
#include <QSaveFile>
#include <QStandardPaths>

#include "util/fs.h"

namespace {
bool ourPlatform = false, ourTheme = false;

// A path in an entry's Exec line: in quotes, and the few signs that mean something there twice over.
QByteArray quoted(const QString& path) {
    QByteArray text = QFile::encodeName(path);
    for (const char* sign : {"\\", "\"", "`", "$"})
        text.replace(sign, QByteArray("\\") + sign);
    text.replace("\\", "\\\\");     // the file itself has the same rule
    return '"' + text.replace("%", "%%") + '"';
}
}

void LinuxDesktop::beforeApplication() {
    if (!qEnvironmentVariableIsSet("QT_QPA_PLATFORM")) {
        ourPlatform = true;
        qputenv("QT_QPA_PLATFORM", qEnvironmentVariableIsSet("DISPLAY") || !qEnvironmentVariableIsSet("WAYLAND_DISPLAY") ? "xcb;wayland" : "wayland;xcb");
    }
    // The desktop's own window for choosing files. Everything else is drawn by AtwTheme.
    if (!qEnvironmentVariableIsSet("QT_QPA_PLATFORMTHEME")) {
        ourTheme = true;
        qputenv("QT_QPA_PLATFORMTHEME", "xdgdesktopportal");
    }
}

void LinuxDesktop::afterApplication() {
    if (ourPlatform)
        qunsetenv("QT_QPA_PLATFORM");
    if (ourTheme)
        qunsetenv("QT_QPA_PLATFORMTHEME");
    // The entry's name, by which the desktop finds the icon of a window.
    QGuiApplication::setDesktopFileName(QStringLiteral("atw-client"));
}

void LinuxDesktop::addToMenu() {
    if (qgetenv("ATW_DESKTOP_ENTRY") == "0")
        return;
    const QString root = FS::getPackageRoot(), program = root + QStringLiteral("/atw-config");
    const QByteArray entry = "[Desktop Entry]\nType=Application\nName=ATW Client\nComment=Minecraft with the ATW look\n"
        "Exec=" + quoted(program) + "\nTryExec=" + QFile::encodeName(program).replace("\\", "\\\\") + "\nIcon=" + QFile::encodeName(root + QStringLiteral("/branding/atw.png")).replace("\\", "\\\\")
        + "\nTerminal=false\nCategories=Game;\nStartupWMClass=atw-config\n";
    const QString folder = QStandardPaths::writableLocation(QStandardPaths::ApplicationsLocation), path = folder + QStringLiteral("/atw-client.desktop");
    QFile known(path);
    if (known.open(QIODevice::ReadOnly) && known.readAll() == entry)
        return;
    known.close();
    QSaveFile file(path);
    if (QDir().mkpath(folder) && file.open(QIODevice::WriteOnly) && file.write(entry) == entry.size())
        file.commit();
}

void LinuxDesktop::useUtf8(QProcessEnvironment& environment) {
    // The first of these that is set counts.
    for (const char* name : {"LC_ALL", "LC_CTYPE", "LANG"})
        if (const QString value = environment.value(QLatin1String(name)).toUpper(); !value.isEmpty()) {
            if (value.contains(QLatin1String("UTF-8")) || value.contains(QLatin1String("UTF8")))
                return;
            break;
        }
    environment.remove(QStringLiteral("LC_ALL"));
    environment.insert(QStringLiteral("LC_CTYPE"), QStringLiteral("C.UTF-8"));
}

bool LinuxDesktop::reducedMotion() {
    static const bool reduced = []() {
        const QDBusConnection bus = QDBusConnection::sessionBus();
        if (!bus.isConnected())
            return false;
        QDBusMessage ask = QDBusMessage::createMethodCall(QStringLiteral("org.freedesktop.portal.Desktop"), QStringLiteral("/org/freedesktop/portal/desktop"),
                                                          QStringLiteral("org.freedesktop.portal.Settings"), QStringLiteral("Read"));
        ask.setArguments({QStringLiteral("org.gnome.desktop.interface"), QStringLiteral("enable-animations")});
        const QDBusMessage reply = bus.call(ask, QDBus::Block, 400);
        if (reply.type() != QDBusMessage::ReplyMessage || reply.arguments().isEmpty())
            return false;
        // A value in a box, on older desktops in two.
        QVariant value = reply.arguments().first();
        while (value.canConvert<QDBusVariant>())
            value = value.value<QDBusVariant>().variant();
        return value.typeId() == QMetaType::Bool && !value.toBool();
    }();
    return reduced;
}
#endif
