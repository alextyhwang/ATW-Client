#include "shaderservice.h"

#include <QJsonArray>
#include <QJsonObject>

#include <memory>

#include "shaderdesk.h"
#include "util/lineservice.h"

namespace {
QJsonObject json(const ShaderRow& row) {
    static const char* const kinds[] = {"header", "hint", "off", "look", "pack"};
    return {{"kind", QString::fromLatin1(kinds[int(row.kind)])}, {"key", row.key}, {"name", row.name}, {"line", row.line}, {"note", row.note},
            {"picture", row.picture}, {"active", row.active}, {"progress", row.progress}};
}

void tell(const ShaderDesk& desk) {
    QJsonArray rows;
    for (const ShaderRow& row : desk.rows())
        rows << json(row);
    const ShaderOffer offer = desk.offer();
    LineService::send({{"is", "state"}, {"rows", rows}, {"status", desk.status()}, {"levels", desk.hasLevels()}, {"level", desk.level()}, {"folder", desk.place().folder()},
                       {"offer", QJsonObject{{"text", offer.text}, {"button", offer.button}, {"action", int(offer.action)}, {"level", offer.level}}}});
}

void obey(ShaderDesk& desk, const QJsonObject& order) {
    const QString what = order["do"].toString();
    if (what == QLatin1String("open"))
        desk.open(order["version"].toString(), order["game"].toString(), order["renderer"].toString(), order["pack"].toString(), true);
    else if (!desk.isOpen())
        return;
    else if (what == QLatin1String("use"))
        desk.use(order["key"].toString());
    else if (what == QLatin1String("level"))
        desk.setLevel(order["level"].toInt());
    else if (what == QLatin1String("take"))
        desk.take(ShaderOffer::Action(qBound(0, order["action"].toInt(), int(ShaderOffer::Action::Off))), order["level"].toInt());
    else if (what == QLatin1String("failed"))
        desk.failed(order["pack"].toString());
    else if (what == QLatin1String("fps"))
        desk.measured(order["fps"].toInt());
}
}

int ShaderService::run(int argc, char* argv[]) {
    return LineService::run(argc, argv, []() {
        const auto desk = std::make_shared<ShaderDesk>();
        QObject::connect(desk.get(), &ShaderDesk::changed, desk.get(), [raw = desk.get()]() { tell(*raw); });
        QObject::connect(desk.get(), &ShaderDesk::load, desk.get(), [raw = desk.get()](const QString& pack, bool later) {
            LineService::send({{"is", "load"}, {"pack", pack}, {"later", later}});
        });
        QObject::connect(desk.get(), &ShaderDesk::rendererWanted, desk.get(), [](const QString& name) { LineService::send({{"is", "renderer"}, {"name", name}}); });
        return [desk](const QJsonObject& order) { obey(*desk, order); };
    });
}
