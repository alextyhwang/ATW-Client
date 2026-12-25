// An empty package of its own around a test of the launcher's window: a made-up catalog, no account, no sounds, a made-up home.
#pragma once

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QProcess>
#include <zlib.h>

#include "core/packs/packscanner.h"
#include "util/fs.h"

namespace Package {

inline QString path(const QString& name) { return QCoreApplication::applicationDirPath() + '/' + name; }

inline void put(const QString& name, const QByteArray& text) {
    QDir().mkpath(QFileInfo(path(name)).path());
    QFile file(path(name));
    if (!file.open(QIODevice::WriteOnly) || file.write(text) != text.size())
        qFatal("cannot write the test's files");
}

inline QJsonObject version(const QString& id, int packFormat, const QStringList& speed) {
    QJsonArray mods;
    for (const QString& mod : speed)
        mods.append(QJsonObject{{"id", mod}, {"name", mod}, {"file", mod + ".jar"}, {"url", "https://cdn.modrinth.com/data/made/up/" + mod + ".jar"},
                                {"sha512", QString(128, 'a')}, {"size", 1000}});
    return {{"id", id}, {"java", "runtime/java-21"}, {"assetIndex", "1"}, {"natives", "natives"}, {"ui", "1"}, {"registry", ""}, {"mainClass", "Main"}, {"jvm", QJsonArray()},
            {"classPath", QJsonArray{"a.jar"}}, {"externalFiles", QJsonArray()}, {"mods", QJsonArray{"ATW-" + id + ".jar"}}, {"packFormat", packFormat}, {"pin", id}, {"speed", mods}};
}

// Runs the program again from a folder of its own, so that several parts of a test can run at once: a package is where its program is.
// Returns -1 there, else what the other one said. The stand-in for the game goes along as atw-launch, so never the real one is started.
inline int elsewhere(const QString& part) {
    if (QDir(QCoreApplication::applicationDirPath()).dirName() == part)
        return -1;
    const QString folder = path(part), program = folder + '/' + QFileInfo(QCoreApplication::applicationFilePath()).fileName();
    QDir(folder).removeRecursively();
    QDir().mkpath(folder);
    const QString stand = QFileInfo(FS::program("setup_game")).fileName();
    const QString starter = folder + FS::program("atw-launch").mid(FS::getPackageRoot().size());
    QDir().mkpath(QFileInfo(starter).path());
    if (!QFile::copy(QCoreApplication::applicationFilePath(), program) || !QFile::copy(path(stand), starter))
        qFatal("cannot make the test's folder");
    // A film only where somebody put one beside the program.
    for (const QString& kind : {QStringLiteral("/branding/scenes/"), QStringLiteral("/branding/film/")})
        for (const QString& each : QDir(path(kind.mid(1))).entryList(QDir::Files)) {
            QDir().mkpath(folder + kind);
            QFile::copy(path(kind.mid(1) + each), folder + kind + each);
        }
    QProcess process;
    process.setProcessChannelMode(QProcess::ForwardedChannels);
    process.start(program, QCoreApplication::arguments().mid(1));
    process.waitForFinished(110000);
    return process.exitStatus() == QProcess::NormalExit ? process.exitCode() : 3;
}

// As it is before the first start.
inline void clean() {
    for (const char* folder : {"config", "data", "home"})
        QDir(path(folder)).removeRecursively();
    put("config/theme.json", "{\"sounds\": false}");
    QDir().mkpath(path("home"));
}

// A jar with one small file in it.
inline QByteArray jar(const QByteArray& name, const QByteArray& text) {
    auto le = [](quint32 value, int bytes) {
        QByteArray result;
        for (int i = 0; i < bytes; ++i)
            result += char(value >> (8 * i));
        return result;
    };
    const quint32 sum = quint32(crc32(0, reinterpret_cast<const Bytef*>(text.constData()), uInt(text.size())));
    const QByteArray sizes = le(sum, 4) + le(quint32(text.size()), 4) + le(quint32(text.size()), 4) + le(quint32(name.size()), 2);
    const QByteArray local = QByteArray("PK\3\4", 4) + le(20, 2) + le(0, 2) + le(0, 2) + le(0, 4) + sizes + le(0, 2) + name + text;
    const QByteArray central = QByteArray("PK\1\2", 4) + le(20, 2) + le(20, 2) + le(0, 2) + le(0, 2) + le(0, 4) + sizes + le(0, 2) + le(0, 2) + le(0, 2) + le(0, 2) + le(0, 4) + le(0, 4) + name;
    return local + central + QByteArray("PK\5\6", 4) + le(0, 4) + le(1, 2) + le(1, 2) + le(quint32(central.size()), 4) + le(quint32(local.size()), 4) + le(0, 2);
}

// Somebody who played Minecraft before.
inline void minecraft() {
    const QString folder = PackPlaces::home().minecraft.mid(path(QString()).size());
    put(folder + "/options.txt", "version:4189\nfov:0.25\nresourcePacks:[\"vanilla\"]\nkey_key.forward:key.keyboard.w\n");
    put(folder + "/launcher_profiles.json", "{\"profiles\": {}}");
}

// Before the first look at the catalog. small: with a big version that has smaller ones.
inline void make(bool small = false) {
    const QStringList speed{"sodium", "lithium", "immediatelyfast", "entityculling", "ferritecore", "modernfix", "iris", "continuity", "entity_texture_features"};
    QJsonArray versions;
    QList<QPair<QString, int>> all{{"26.4.1", 90}, {"26.3", 85}, {"26.2", 84}, {"26.1.2", 80}, {"1.21.11", 75}, {"1.20.6", 32}, {"1.19.4", 13}, {"1.18.2", 8}, {"1.17.1", 7}, {"1.16.5", 6}};
    if (small)
        for (const auto& each : {QPair<QString, int>{"1.21", 34}, {"1.21.1", 34}, {"1.21.3", 42}, {"1.21.4", 46}, {"1.21.8", 64}, {"1.21.10", 69}})
            all.insert(5, each);
    for (const auto& each : all)
        versions.append(version(each.first, each.second, speed));
    put("versions/catalog.json", QJsonDocument(QJsonObject{{"classic", QJsonObject{{"pin", "made up"}}}, {"versions", versions}}).toJson());
    clean();
    qputenv("ATW_TEST_HOME", path("home").toLocal8Bit());
    // What still asks for the folders of the person themselves.
    for (const char* name : {"USERPROFILE", "HOME", "APPDATA", "LOCALAPPDATA"})
        qputenv(name, path("home").toLocal8Bit());
}

} // namespace Package
