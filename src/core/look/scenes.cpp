#include "scenes.h"

#include <QDir>
#include <QFile>
#include <QVersionNumber>

#include "util/fs.h"

QString Scenes::base(const QString& version) {
    const QDir folder(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/scenes")));
    // The best one is kept as text: GCC 8 with -O3 loses a QVersionNumber that is assigned in this loop.
    auto newer = [](const QString& a, const QString& b) { return QVersionNumber::compare(QVersionNumber::fromString(a), QVersionNumber::fromString(b)) > 0; };
    QString best;
    for (const QString& name : folder.entryList({QStringLiteral("*.jpg")}, QDir::Files)) {
        const QString key = name.chopped(4);
        if (!key.contains(QLatin1Char('-')) && !newer(key, version) && (best.isEmpty() || newer(key, best)))
            best = key;
    }
    return best.isEmpty() ? QString() : folder.filePath(best);
}

QString Scenes::file(const QString& version, Kind kind) {
    const QString from = base(version);
    if (kind == Kind::Cover) {
        const QString home = file(version, Kind::Home), film = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/film")) + QLatin1Char('/') + from.section(QLatin1Char('/'), -1);
        // With a picture of the player's own there is no flight.
        const bool flies = !from.isEmpty() && home == from + QStringLiteral(".jpg") && QFile::exists(film + QStringLiteral(".json")) && QFile::exists(film + QStringLiteral(".jpg"));
        return flies ? film + QStringLiteral(".jpg") : home;
    }
    if (kind == Kind::Home) {
        // The player's own picture for the main menu.
        const QString own = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("config/background.png"));
        if (QFile::exists(own))
            return own;
    }
    const bool loading = kind == Kind::Loading;
    if (!from.isEmpty()) {
        const QString path = from + (loading ? QStringLiteral("-loading.jpg") : QStringLiteral(".jpg"));
        if (QFile::exists(path))
            return path;
    }
    return loading ? QStringLiteral(":/res/menu/loading.jpg") : QStringLiteral(":/res/menu/home.jpg");
}

QString Scenes::shaders() {
    const QString folder = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/shaders"));
    return QDir(folder).exists() ? folder : QString();
}
