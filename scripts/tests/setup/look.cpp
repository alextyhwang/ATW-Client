// Stands in for ATW Rebrand's LookService in setup_test: says what that would say, each part as late as look.txt beside the package wants.
// Its words, in this order: milliseconds until the skins are there, then the account's own skin, then each cape; how many skins and capes;
// and "fail" for an answer that never comes. "again" from the launcher starts over, and then it works.
#include <QBuffer>
#include <QFile>
#include <QGuiApplication>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QThread>

#include <iostream>
#include <string>

#include "person.h"

static void say(const QJsonObject& message) {
    std::cout << QJsonDocument(message).toJson(QJsonDocument::Compact).toStdString() << std::endl;
}

static QString png(const QImage& image) {
    QByteArray bytes;
    QBuffer buffer(&bytes);
    image.save(&buffer, "PNG");
    return QString::fromLatin1(bytes.toBase64());
}

static QJsonArray numbers(const QVector<LookSide>& sides) {
    QJsonArray out;
    for (const LookSide& side : sides) {
        for (const float value : side.normal)
            out << value;
        for (const auto& corner : side.corner)
            for (const float value : corner)
                out << value;
    }
    return out;
}

int main(int argc, char* argv[]) {
    QGuiApplication app(argc, argv);
    QFile script(QCoreApplication::applicationDirPath() + QStringLiteral("/../../../look.txt"));
    QStringList words;
    if (script.open(QIODevice::ReadOnly))
        words = QString::fromLatin1(script.readAll()).split(QLatin1Char(' '));
    const auto number = [&](int at) { return words.value(at).toInt(); };
    const int skins = number(3), capes = number(4);
    bool fails = words.contains(QStringLiteral("fail"));

    const LookModel model = Person::model();
    say({{"is", "model"}, {"tall", 32}, {"classic", numbers(model.classic)}, {"classicOuter", numbers(model.classicOuter)}, {"slim", numbers(model.slim)},
         {"slimOuter", numbers(model.slimOuter)}, {"cape", numbers(model.cape)}});
    const auto picture = [](const QString& name, const QImage& skin) {
        say({{"is", "picture"}, {"picture", name}, {"whole", png(skin)}, {"front", png(Person::front(skin, false))}, {"slim", png(Person::front(skin, true))}});
    };
    const auto skin = [](int i) { return QJsonObject{{"skin", QStringLiteral("skin %1").arg(i)}, {"picture", QStringLiteral("skin %1").arg(i)}, {"slim", i % 2 == 1}}; };
    picture(QStringLiteral("stock"), Person::skin(QColor(0x2B, 0xA8, 0xA8), QColor(0x3B, 0x36, 0x8C)));
    QJsonObject state{{"is", "state"}, {"id", ""}, {"text", ""}, {"stock", QJsonObject{{"skin", "stock"}, {"picture", "stock"}, {"slim", false}}}, {"skins", QJsonArray()}, {"capes", QJsonArray()}};
    say(state);

    std::string line;
    while (std::getline(std::cin, line)) {
        const QString wanted = QJsonDocument::fromJson(QByteArray::fromStdString(line)).object()["do"].toString();
        if (wanted != QLatin1String("open") && wanted != QLatin1String("again"))
            continue;
        state["id"] = "0123456789abcdef0123456789abcdef";
        state["busy"] = true;
        state["problem"] = state["again"] = false;
        state["text"] = "Loading your skin and capes...";
        say(state);
        QThread::msleep(number(0));
        QJsonArray list;
        for (int i = 0; i < skins; ++i) {
            picture(QStringLiteral("skin %1").arg(i), Person::skin(QColor::fromHsv(i * 47 % 360, 150, 190), QColor::fromHsv((i * 47 + 120) % 360, 90, 90)));
            QJsonObject each = skin(i);
            each["worn"] = i == 0;
            list << each;
        }
        state["skins"] = list;
        say(state);
        QThread::msleep(number(1));
        if (fails) {
            fails = false;
            state["busy"] = false;
            state["problem"] = state["again"] = true;
            state["text"] = "Minecraft's servers can't be reached.";
            say(state);
            continue;
        }
        QJsonArray cloaks;
        for (int i = 0; i < capes; ++i)
            cloaks << QJsonObject{{"id", QStringLiteral("cape %1").arg(i)}, {"name", QStringLiteral("Cape %1").arg(i + 1)}, {"worn", i == 1}};
        state["loaded"] = true;
        state["name"] = "Tester";
        state["text"] = "";
        state["worn"] = skin(0);
        state["capes"] = cloaks;
        say(state);
        for (int i = 0; i < capes; ++i) {
            QThread::msleep(number(2));
            const QString name = QStringLiteral("cape %1").arg(i);
            const QImage cape = Person::cape(QColor::fromHsv(i * 67 % 360, 170, 170));
            say({{"is", "picture"}, {"picture", name}, {"whole", png(cape)}, {"front", png(cape.copy(1, 1, 10, 16))}});
            QJsonObject each = cloaks[i].toObject();
            each["picture"] = name;
            cloaks[i] = each;
            state["capes"] = cloaks;
            say(state);
        }
        state["busy"] = false;
        state["ready"] = true;
        say(state);
    }
    return 0;
}
