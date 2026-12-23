#include "modtexts.h"

#include "util/fs.h"

#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>

namespace {
const QJsonObject& words() {
    static const QJsonObject all = [] {
        QFile file(QStringLiteral(":/res/mod-texts.json"));
        return file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()).object() : QJsonObject();
    }();
    return all;
}
}

ModTexts::Text ModTexts::find(Group group, const QString& id, bool classic) {
    const QJsonObject mod = words()[group == Group::Atw ? QStringLiteral("atw") : QStringLiteral("fabric")].toObject()[id].toObject();
    if (mod.isEmpty())
        return {};
    const QJsonObject here = mod[classic ? QStringLiteral("1.8.9") : QStringLiteral("newer")].toObject();
    const auto word = [&](const char* key) {
        const QString name = QLatin1String(key);
        return (here.contains(name) ? here[name] : mod[name]).toString();
    };
    Text text{word("name"), word("line"), {}, {}};
    // The same headings in the same order as in the game.
    const struct { const char* key; const char* head; } heads[] = {{"see", "What it does"}, {"use", "When it helps"}, {"keys", "Keys and commands"},
        {"cost", "FPS"}, {"not", "What it does not do"}, {"where", "Versions"}};
    for (const auto& each : heads) {
        QString part = word(each.key);
        if (qstrcmp(each.key, "see") == 0 && here.contains(QStringLiteral("more")))
            part += QLatin1Char(' ') + here[QStringLiteral("more")].toString();
        if (!part.isEmpty())
            text.parts.append({QLatin1String(each.head), part});
    }
    const QString folder = pictures();
    const auto add = [&](const QString& name, const QString& below) {
        const QString file = folder + QLatin1Char('/') + name + QStringLiteral(".jpg");
        if (!folder.isEmpty() && QFile::exists(file))
            text.pictures.append({file, below});
    };
    const QJsonArray shown = (here.contains(QStringLiteral("pictures")) ? here : mod)[QStringLiteral("pictures")].toArray();
    for (const QJsonValue& each : shown)
        add(each.toArray().at(0).toString(), each.toArray().at(1).toString());
    if (shown.isEmpty())
        add(id, QString());
    return text;
}

QString ModTexts::pictures() {
    const QString folder = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/mods"));
    return QDir(folder).exists() ? folder : QString();
}
