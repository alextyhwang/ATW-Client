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
    QString getWeaveModsDirectory();
};


#endif //LUNAR_CLIENT_QT_FS_H
