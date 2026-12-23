#include "modjars.h"

#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>

#include <algorithm>

#include "core/mods/gamemods.h"
#include "util/jarentry.h"

using namespace Atw::Core;

namespace {
constexpr quint32 kInnerJar = 24 * 1024 * 1024;
constexpr int kDeepest = 2;

// Parts of the game, of Java, and code that many mods carry along: they never name the mod.
const char* const kShared[] = {
    "java/", "javax/", "jdk/", "sun/", "com/sun/", "net/minecraft/", "com/mojang/", "com/moonsworth/", "net/fabricmc/", "org/spongepowered/",
    "org/objectweb/", "org/lwjgl/", "org/joml/", "org/slf4j/", "org/apache/", "org/jetbrains/", "org/intellij/", "com/google/", "io/netty/",
    "it/unimi/", "kotlin/", "kotlinx/", "com/llamalad7/mixinextras/", "com/bawnorton/mixinsquared/", "com/electronwill/nightconfig/", "com/terraformersmc/modmenu/api/",
    "me/shedaniel/autoconfig/", "blue/endless/jankson/", "org/antlr/", "org/anarres/", "oshi/", "com/github/zafarkhaja/"};

// Libraries that do not say so themselves.
const char* const kLibraries[] = {"fabric-language-kotlin", "fabric-api", "fabric", "architectury", "geckolib", "geckolib3", "yet_another_config_lib_v3", "forgeconfigapiport",
                                  "mixinextras", "mixinsquared", "cloth-config", "cloth-config2", "malilib", "owo", "libipn", "placeholder-api", "puzzleslib", "balm", "balm-fabric", "collective"};

void put(QHash<QByteArray, int>& into, const QByteArray& key, int mod) {
    const auto found = into.constFind(key);
    if (found == into.constEnd())
        into.insert(key, mod);
    else if (*found != mod)
        into[key] = -2;
}

QJsonObject describe(const QByteArray& text) {
    QJsonParseError error{};
    QJsonDocument json = QJsonDocument::fromJson(text, &error);
    if (error.error != QJsonParseError::NoError) {
        // Some mods write line breaks into their description, which Fabric allows and Qt does not.
        QByteArray plain = text;
        for (char& c : plain)
            if (uchar(c) < 0x20)
                c = ' ';
        json = QJsonDocument::fromJson(plain);
    }
    return json.object();
}

QString plainName(const QString& id) {
    static const QJsonObject all = [] {
        QFile file(QStringLiteral(":/res/fabric-mods.json"));
        return file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()).object() : QJsonObject();
    }();
    return all[id].toArray().at(0).toString();
}

QByteArray path(QString name) {
    name.replace(QLatin1Char('.'), QLatin1Char('/'));
    // "a/B$$Lambda/0x01" and "a/B$$Lambda$12" are made while the game runs.
    const int lambda = int(name.indexOf(QLatin1String("$$")));
    return (lambda > 0 ? name.left(lambda) : name).toUtf8();
}

int known(const QHash<QByteArray, int>& in, const QByteArray& key) {
    return qMax(-1, in.value(key, -1));
}
}

ModJars::ModJars(const GameVersions::Version& version, const QString& folder) : folder(folder) {
    if (version.classic())
        return;
    QStringList speed;
    for (const GameMods::Entry& entry : GameMods::list(version, folder))
        if (entry.speed)
            speed << entry.file;
    for (const QFileInfo& info : QDir(folder).entryInfoList({QStringLiteral("*.jar")}, QDir::Files, QDir::Name)) {
        const JarEntry::Jar jar(info.absoluteFilePath());
        const QJsonObject about = describe(jar.read("fabric.mod.json"));
        Mod mod;
        mod.file = info.fileName();
        mod.id = about["id"].toString();
        mod.ours = version.mods.contains(mod.file, Qt::CaseInsensitive) || mod.file.startsWith(QLatin1String("ATW-"), Qt::CaseInsensitive)
            || mod.file.startsWith(QLatin1String("fabric-api-"), Qt::CaseInsensitive);
        mod.speed = speed.contains(mod.file, Qt::CaseInsensitive);
        mod.damaged = !jar.whole() || (jar.read("fabric.mod.json").isEmpty() && jar.names().contains("fabric.mod.json"));
        mod.name = plainName(mod.id);
        if (mod.name.isEmpty())
            mod.name = about["name"].toString();
        if (mod.name.isEmpty())
            mod.name = info.completeBaseName();
        mod.needs = about["depends"].toObject().keys();
        const QJsonObject custom = about["custom"].toObject();
        for (const QJsonValue& badge : custom["modmenu"].toObject()["badges"].toArray())
            mod.library = mod.library || badge.toString() == QLatin1String("library");
        mod.library = mod.library || custom["modmenu:api"].toBool()
            || std::any_of(std::begin(kLibraries), std::end(kLibraries), [&mod](const char* id) { return mod.id == QLatin1String(id); });
        const QJsonValue icon = about["icon"];
        mod.icon = icon.isObject() ? icon.toObject().constBegin().value().toString() : icon.toString();
        mods << mod;
        QFile file(info.absoluteFilePath());
        if (!mod.damaged && file.open(QIODevice::ReadOnly))
            read(int(mods.size()) - 1, file.readAll(), 0);
    }
}

void ModJars::read(int mod, const QByteArray& bytes, int depth) {
    const JarEntry::Jar jar(bytes);
    const QJsonObject about = describe(jar.read("fabric.mod.json"));
    const auto named = [&](const QString& id) {
        if (!id.isEmpty() && !ids.contains(id))
            ids.insert(id, mod);
    };
    named(about["id"].toString());
    for (const QJsonValue& other : about["provides"].toArray())
        named(other.toString());
    for (const QJsonValue& value : about["mixins"].toArray()) {
        const QString config = value.isObject() ? value.toObject()["config"].toString() : value.toString();
        if (!config.isEmpty() && !configs.contains(config))
            configs.insert(config, mod);
    }
    for (const QByteArray& name : jar.names()) {
        if (!name.endsWith(".class") || std::any_of(std::begin(kShared), std::end(kShared), [&name](const char* start) { return name.startsWith(start); }))
            continue;
        const QByteArray plain = name.chopped(6);
        put(depth ? inner : classes, plain, mod);
        const int slash = int(plain.lastIndexOf('/'));
        if (!depth && plain.left(slash).count('/') >= 1)
            put(packages, plain.left(slash), mod);
    }
    if (depth < kDeepest)
        for (const QJsonValue& value : about["jars"].toArray()) {
            const QByteArray inside = jar.read(value.toObject()["file"].toString().toUtf8(), kInnerJar);
            if (!inside.isEmpty())
                read(mod, inside, depth + 1);
        }
}

int ModJars::byFile(const QString& file) const {
    for (int i = 0; i < mods.size(); ++i)
        if (mods[i].file.compare(file, Qt::CaseInsensitive) == 0)
            return i;
    return -1;
}

int ModJars::byId(const QString& id) const {
    return ids.value(id, -1);
}

int ModJars::byMixins(const QString& config) const {
    return configs.value(config, -1);
}

int ModJars::byClass(const QString& name, bool inside) const {
    const QByteArray full = path(name);
    const int dollar = int(full.indexOf('$', full.lastIndexOf('/') + 1));
    for (const QByteArray& key : {full, dollar > 0 ? full.left(dollar) : full})
        for (const auto* in : {&classes, inside ? &inner : &classes})
            if (const int mod = known(*in, key); mod >= 0)
                return mod;
    // A class the mod made while it ran lies beside its own.
    return known(packages, full.left(full.lastIndexOf('/')));
}

int ModJars::byClassVersion(int version) const {
    constexpr int kLooks = 60;      // a jar is compiled at once, apart from what it carries along
    for (int i = 0; i < mods.size(); ++i) {
        const JarEntry::Jar jar(folder + QLatin1Char('/') + mods[i].file);
        int looks = mods[i].ours ? kLooks : 0;
        for (const QByteArray& name : jar.names()) {
            if (looks >= kLooks)
                break;
            if (!name.endsWith(".class"))
                continue;
            ++looks;
            const QByteArray data = jar.read(name);
            if (data.size() > 8 && (uchar(data[6]) << 8 | uchar(data[7])) == version)
                return i;
        }
    }
    return -1;
}

QVector<int> ModJars::needing(int mod) const {
    QVector<int> found{mod};
    for (int i = 0; i < found.size(); ++i)
        for (int other = 0; other < mods.size(); ++other)
            if (!found.contains(other) && !mods[other].ours && !mods[other].speed
                    && std::any_of(mods[other].needs.begin(), mods[other].needs.end(), [&](const QString& id) { return byId(id) == found[i]; }))
                found << other;
    found.removeFirst();
    return found;
}

bool ModJars::others() const {
    return std::any_of(mods.begin(), mods.end(), [](const Mod& mod) { return !mod.ours; });
}
