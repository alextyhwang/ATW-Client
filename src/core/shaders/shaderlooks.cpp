#include "shaderlooks.h"

#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>

const ShaderLook::File* ShaderLook::file(const QString& version, const QString& renderer) const {
    const auto here = seen.constFind(version);
    if (here == seen.constEnd())
        return nullptr;
    const auto found = here->constFind(renderer);
    return found == here->constEnd() ? nullptr : &found.value();
}

QVector<ShaderLook> ShaderLooks::read(const QByteArray& json) {
    static const QRegularExpression name(QStringLiteral("^[^\\\\/:*?\"<>|]+\\.zip$")), hash(QStringLiteral("^[0-9a-f]{128}$"));
    const QJsonObject root = QJsonDocument::fromJson(json).object();
    QHash<QString, ShaderLook::File> files;
    const QJsonObject from = root["files"].toObject();
    for (auto each = from.begin(); each != from.end(); ++each) {
        const QJsonObject file = each.value().toObject();
        const ShaderLook::File one{file["name"].toString(), file["url"].toString(), file["sha512"].toString().toLatin1(), qint64(file["size"].toDouble())};
        if (!name.match(one.name).hasMatch() || !one.url.startsWith(QLatin1String("https://cdn.modrinth.com/"))
                || !hash.match(QString::fromLatin1(one.sha512)).hasMatch() || one.size <= 0)
            return {};
        files.insert(each.key(), one);
    }
    QVector<ShaderLook> looks;
    for (const QJsonValue& value : root["looks"].toArray()) {
        const QJsonObject each = value.toObject();
        ShaderLook look;
        look.id = each["id"].toString();
        look.name = each["name"].toString();
        look.line = each["line"].toString();
        const QString weight = each["weight"].toString();
        look.weight = weight == QLatin1String("light") ? ShaderLook::Weight::Light : weight == QLatin1String("heavy") ? ShaderLook::Weight::Heavy : ShaderLook::Weight::Medium;
        for (const QJsonValue& profile : each["profiles"].toArray())
            look.profiles << profile.toString();
        const QJsonObject seen = each["seen"].toObject();
        for (auto version = seen.begin(); version != seen.end(); ++version) {
            const QJsonObject renderers = version.value().toObject();
            for (auto renderer = renderers.begin(); renderer != renderers.end(); ++renderer) {
                if (!files.contains(renderer.value().toString()))
                    return {};
                look.seen[version.key()].insert(renderer.key(), files.value(renderer.value().toString()));
            }
        }
        if (look.id.isEmpty() || look.name.isEmpty() || (!look.profiles.isEmpty() && look.profiles.size() != 3))
            return {};
        looks << look;
    }
    return looks;
}

const QVector<ShaderLook>& ShaderLooks::all() {
    static const QVector<ShaderLook> looks = [] {
        QFile file(QStringLiteral(":/res/shader-looks.json"));
        return file.open(QIODevice::ReadOnly) ? read(file.readAll()) : QVector<ShaderLook>();
    }();
    return looks;
}

const ShaderLook* ShaderLooks::ofFile(const QString& name) {
    for (const ShaderLook& look : all())
        for (const auto& renderers : look.seen)
            for (const ShaderLook::File& file : renderers)
                if (file.name == name)
                    return &look;
    return nullptr;
}

bool ShaderLooks::any(const QString& version, const QString& renderer) {
    for (const ShaderLook& look : all())
        if (look.file(version, renderer))
            return true;
    return false;
}
