#include "modtexts.h"

#include <QDir>
#include <QFile>
#include <QJsonDocument>
#include <QJsonObject>

#include "util/fs.h"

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
    const struct { const char* key; const char* head; } heads[] = {{"see", ""}, {"keys", "Keys"}, {"cost", "FPS"}, {"not", "Note"}};
    for (const auto& each : heads) {
        QString part = word(each.key);
        if (qstrcmp(each.key, "see") == 0 && here.contains(QStringLiteral("more")))
            part += QLatin1Char(' ') + here[QStringLiteral("more")].toString();
        if (!part.isEmpty())
            text.parts.append({QLatin1String(each.head), part});
    }
    // The game shows others for single settings; the one without a word is the mod's own.
    const QJsonObject shown = (here.contains(QStringLiteral("pictures")) ? here : mod)[QStringLiteral("pictures")].toObject();
    const QString file = pictures() + QLatin1Char('/') + shown[QString()].toString(id) + QStringLiteral(".jpg");
    if (!pictures().isEmpty() && QFile::exists(file))
        text.picture = file;
    return text;
}

QString ModTexts::pictures() {
    const QString folder = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/mods"));
    return QDir(folder).exists() ? folder : QString();
}
