//
// Created by nils on 6/7/22.
//

#include "fs.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QApplication>
#include <QStandardPaths>

#include "buildconfig.h"

QString FS::getPackageRoot() {
    QDir directory(QCoreApplication::applicationDirPath());
#ifdef Q_OS_MACOS
    if (directory.dirName() == QStringLiteral("MacOS")) {
        QDir contents(directory);
        if (contents.cdUp() && contents.dirName() == QStringLiteral("Contents")) {
            QDir bundle(contents);
            if (bundle.cdUp() && bundle.dirName().endsWith(QStringLiteral(".app"))) {
                bundle.cdUp();
                return bundle.absolutePath();
            }
        }
    }
#endif
    return directory.absolutePath();
}

QString FS::program(const QString& name) {
#if defined(Q_OS_WIN)
    return combinePaths(getPackageRoot(), name + QStringLiteral(".exe"));
#elif defined(Q_OS_MACOS)
    // The launcher's window has the name people look for (scripts/create_mac_package.py), a build has its plain one.
    const QString shown = combinePaths(getPackageRoot(), QStringLiteral("ATW Client.app/Contents/MacOS"), name);
    return QFileInfo::exists(shown) ? shown : combinePaths(getPackageRoot(), name + QStringLiteral(".app/Contents/MacOS"), name);
#else
    return combinePaths(getPackageRoot(), name);
#endif
}

QString FS::combinePaths(const QString &a, const QString &b) {
    return QDir::cleanPath(a + QDir::separator() + b);
}

QString FS::combinePaths(const QString& a, const QString& b, const QString& c) {
    return combinePaths(combinePaths(a, b), c);
}

QString FS::combinePaths(const QString& a, const QString& b, const QString& c, const QString& d) {
    return combinePaths(combinePaths(combinePaths(a, b), c), d);
}

QString FS::getLibsDirectory() {
    return combinePaths(getPackageRoot(), BuildConfig::LIBS_DIR);
}

QString FS::getAgentsDirectory() {
    return combinePaths(getPackageRoot(), BuildConfig::AGENTS_DIR);
}

QString FS::getLunarDirectory() {
#if defined(ATW_PACKAGE_MODE)
    return combinePaths(getPackageRoot(), "data/home/.lunarclient");
#elif defined(ATW_TEST_PORTABLE)
    return combinePaths(QApplication::applicationDirPath(), "data/lunarclient");
#else
    return combinePaths(QDir::homePath(), ".lunarclient");
#endif
}

QString FS::getLunarAccountsPath() {
    return combinePaths(getLunarDirectory(), "settings/game/accounts.json");
}

QStringList FS::getAllLunarAccountsPaths() {
    QStringList paths{getLunarAccountsPath()};
#ifdef ATW_PACKAGE_MODE
    const QString newer = combinePaths(getPackageRoot(), "data/lunar");
    if (QDir(newer).exists())
        paths << combinePaths(newer, "settings/game/accounts.json");
#endif
    return paths;
}

QString FS::getLunarLogsPath() {
#ifdef ATW_PACKAGE_MODE
    return combinePaths(getPackageRoot(), "logs", "launcher");
#else
    return combinePaths(getLunarDirectory(), "logs", "launcher");
#endif
}

QString FS::getMinecraftDirectory() {
#if defined(ATW_PACKAGE_MODE)
    // Keep the portable on-disk contract on every OS; Genesis gets this explicit
    // game/assets path. Do not import a host Mac Minecraft profile implicitly.
    return combinePaths(getPackageRoot(), "data/home/AppData/Roaming/.minecraft/lunarclient");
#elif defined(ATW_TEST_PORTABLE)
    return combinePaths(QApplication::applicationDirPath(), "data/minecraft");
#else
    return combinePaths(
            QDir::homePath(),

#if defined(Q_OS_WIN)
            "AppData/Roaming/.minecraft"
#elif defined(Q_OS_DARWIN)
            "Library/Application Support/minecraft"
#else
            ".minecraft"
#endif
    );
#endif
}

// Windows has the name in the package itself.
void FS::linkMinecraftFolder() {
#if defined(ATW_PACKAGE_MODE) && !defined(Q_OS_WIN)
    const QString home = combinePaths(getPackageRoot(), "data/home");
#ifdef Q_OS_MACOS
    const QString link = home + QStringLiteral("/Library/Application Support/minecraft"), ours = QStringLiteral("../../AppData/Roaming/.minecraft");
#else
    const QString link = home + QStringLiteral("/.minecraft"), ours = QStringLiteral("AppData/Roaming/.minecraft");
#endif
    if (!QFileInfo(link).isSymLink() && !QFileInfo::exists(link) && QDir().mkpath(home + QStringLiteral("/AppData/Roaming/.minecraft")) && QDir().mkpath(QFileInfo(link).path()))
        QFile::link(ours, link);
#endif
}

QString FS::getWeaveModsDirectory() {
#if defined(ATW_PACKAGE_MODE)
    return combinePaths(getPackageRoot(), "data/home/.weave/mods");
#elif defined(ATW_TEST_PORTABLE)
    return combinePaths(QApplication::applicationDirPath(), "data/weave/mods");
#else
    return combinePaths(QApplication::applicationDirPath(), "weave-mods");
#endif
}
