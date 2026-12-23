//
// Created by nils on 6/7/22.
//

#ifndef LUNAR_CLIENT_QT_FS_H
#define LUNAR_CLIENT_QT_FS_H

#include <QString>
#include <QStringList>

namespace FS {
    // Both Mac app bundles share the writable directory containing the bundles.
    // Other layouts use the executable directory. Independent of the working directory.
    QString getPackageRoot();
    // One of the package's own programs: "atw-launch" or "atw-config".
    QString program(const QString& name);
    QString combinePaths(const QString& a, const QString& b);
    QString combinePaths(const QString& a, const QString& b, const QString& c);
    QString combinePaths(const QString& a, const QString& b, const QString& c, const QString& d);

    QString getLibsDirectory();
    QString getAgentsDirectory();

    QString getLunarDirectory();
    QString getLunarAccountsPath();
    // The same file of every Lunar in the package. The first is that of 1.8.9, the one the
    // launcher reads; the other versions share a second Lunar in data/lunar.
    QStringList getAllLunarAccountsPaths();
    QString getLunarLogsPath();
    QString getMinecraftDirectory();
    // Lunar and Weave look for libraries and for the game in the system's own place below Java's user.home. On Linux that is made a link
    // to the package's folder, or Lunar would fetch it all once more, without checking it.
    void linkMinecraftFolder();
    QString getWeaveModsDirectory();
};


#endif //LUNAR_CLIENT_QT_FS_H
