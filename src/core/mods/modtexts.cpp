#include "modtexts.h"

#include <QDir>
#include <QFile>
#include <QJsonDocument>
#include <QJsonObject>

#include <algorithm>

#include "util/fs.h"

namespace {
const QJsonObject& words() {
    static const QJsonObject all = [] {
        QFile file(QStringLiteral(":/res/mod-texts.json"));
        return file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()).object() : QJsonObject();
    }();
    return all;
}

QString name(ModTexts::Group group) {
    return group == ModTexts::Group::Atw ? QStringLiteral("atw") : group == ModTexts::Group::Fabric ? QStringLiteral("fabric") : QStringLiteral("agents");
}
}

ModTexts::Shelf ModTexts::shelf(Group group, const QString& id) {
    const QString name = words()[::name(group)].toObject()[id].toObject()[QStringLiteral("group")].toString();
    return name == QLatin1String("atw") ? Shelf::Atw : name == QLatin1String("extra") ? Shelf::Extra : name == QLatin1String("speed") ? Shelf::Speed : Shelf::None;
}

QStringList ModTexts::ours(bool classic) {
    const QJsonObject all = words()[QStringLiteral("atw")].toObject();
    QStringList ids;
    for (const QString& id : all.keys()) {
        const QString only = all[id].toObject()[QStringLiteral("only")].toString();
        if (only.isEmpty() || only == (classic ? QLatin1String("1.8.9") : QLatin1String("newer")))
            ids << id;
    }
    std::sort(ids.begin(), ids.end(), [classic](const QString& a, const QString& b) { return find(Group::Atw, a, classic).name < find(Group::Atw, b, classic).name; });
    return ids;
}

ModTexts::Text ModTexts::find(Group group, const QString& id, bool classic) {
    const QJsonObject mod = words()[name(group)].toObject()[id].toObject();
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

QString ModTexts::agentIcon(const QString& id) { return words()[name(Group::Agents)].toObject()[id].toObject()[QStringLiteral("icon")].toString(); }

QString ModTexts::pictures() {
    const QString folder = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/mods"));
    return QDir(folder).exists() ? folder : QString();
}
