//
// config/theme.json. See accentsetting.h.
//

#include "accentsetting.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSaveFile>

#include "util/fs.h"

namespace {
QJsonObject readTheme() {
    QFile file(AccentSetting::filePath());
    if (!file.open(QIODevice::ReadOnly))
        return {};
    return QJsonDocument::fromJson(file.readAll()).object();
}

bool writeTheme(const QString& key, const QJsonValue& value) {
    QJsonObject theme = readTheme();
    theme[QStringLiteral("version")] = 1;
    theme[key] = value;
    const QString path = AccentSetting::filePath();
    if (!QDir().mkpath(QFileInfo(path).absolutePath()))
        return false;
    QSaveFile file(path);
    if (!file.open(QIODevice::WriteOnly))
        return false;
    file.write(QJsonDocument(theme).toJson());
    return file.commit();
}
}

const QStringList& AccentSetting::names() {
    static const QStringList list{
        QStringLiteral("blue"), QStringLiteral("cyan"), QStringLiteral("green"), QStringLiteral("gold"),
        QStringLiteral("orange"), QStringLiteral("red"), QStringLiteral("pink"), QStringLiteral("purple")};
    return list;
}

QString AccentSetting::filePath() {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("config"), QStringLiteral("theme.json"));
}

QString AccentSetting::saved() {
    const QString name = readTheme().value(QStringLiteral("accent")).toString();
    return names().contains(name) ? name : QString();
}

QString AccentSetting::current() {
    const QString name = saved();
    return name.isEmpty() ? names().first() : name;
}

bool AccentSetting::save(const QString& name) {
    return names().contains(name) && writeTheme(QStringLiteral("accent"), name);
}

bool AccentSetting::sounds() {
    return readTheme().value(QStringLiteral("sounds")).toBool(true);
}

bool AccentSetting::saveSounds(bool on) {
    return writeTheme(QStringLiteral("sounds"), on);
}

bool AccentSetting::joinsHypixel() {
    return readTheme().value(QStringLiteral("joinHypixel")).toBool(false);
}

bool AccentSetting::saveJoinsHypixel(bool on) {
    return writeTheme(QStringLiteral("joinHypixel"), on);
}

bool AccentSetting::metal() {
    return readTheme().value(QStringLiteral("metal")).toBool(false);
}

bool AccentSetting::saveMetal(bool on) {
    return writeTheme(QStringLiteral("metal"), on);
}
