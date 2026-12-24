// What the first start finds on a computer, turns into options for every version, and copies. Everything is made up and in a
// folder of its own; nothing here asks the internet.
//   onboard_test SCRATCH options|find|import|worlds|shop
#include "buildconfig.h"
#include "core/onboard/foundgames.h"
#include "core/onboard/gameoptions.h"
#include "core/onboard/sharedprofiles.h"
#include "core/onboard/importer.h"
#include "core/onboard/nbt.h"
#include "core/onboard/packshop.h"

#include <QCryptographicHash>
#include <QDateTime>
#include <QDir>
#include <QDirIterator>
#include <QElapsedTimer>
#include <QFile>
#include <QFileInfo>
#include <QGuiApplication>
#include <QHostAddress>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QMap>
#include <QTcpServer>
#include <QTcpSocket>
#include <QTemporaryDir>
#include <QTextStream>
#include <QtEndian>
#include <zlib.h>

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static void put(const QString& path, const QByteArray& bytes) {
    QDir().mkpath(QFileInfo(path).path());
    QFile file(path);
    if (!file.open(QIODevice::WriteOnly) || file.write(bytes) != bytes.size())
        qFatal("cannot write the test's files");
}

static QByteArray get(const QString& path) {
    QFile file(path);
    return file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray();
}

static void age(const QString& path, int days) {
    QFile file(path);
    if (file.open(QIODevice::ReadWrite))
        file.setFileTime(QDateTime::currentDateTime().addDays(-days), QFileDevice::FileModificationTime);
}

static QByteArray value(const QByteArray& options, const char* name) { return GameOptions::value(GameOptions::read(options), name); }

static QByteArray be(quint32 number, int bytes) {
    QByteArray result;
    for (int i = bytes - 1; i >= 0; --i)
        result += char(number >> (8 * i));
    return result;
}
static QByteArray text(const QByteArray& words) { return be(quint32(words.size()), 2) + words; }

static QByteArray serverFile(const QList<QPair<QByteArray, QByteArray>>& servers) {
    QByteArray file = QByteArray("\x0a\0\0\x09", 4) + text("servers") + '\x0a' + be(quint32(servers.size()), 4);
    for (const auto& server : servers)
        file += '\x08' + text("name") + text(server.first) + '\x01' + text("acceptTextures") + '\x01' + '\x08' + text("ip") + text(server.second) + '\0';
    return file + '\0';
}

static QByteArray world(int dataVersion) {
    QByteArray data = QByteArray("\x0a\0\0\x0a", 4) + text("Data");
    if (dataVersion)
        data += '\x03' + text("DataVersion") + be(quint32(dataVersion), 4);
    data += '\x09' + text("Pos") + '\x06' + be(2, 4) + QByteArray(16, 'x') + '\x08' + text("LevelName") + text("Made up") + QByteArray(2, '\0');
    QByteArray packed(int(compressBound(uLong(data.size()))) + 64, '\0');
    z_stream stream{};
    deflateInit2(&stream, 6, Z_DEFLATED, 15 + 16, 8, Z_DEFAULT_STRATEGY);
    stream.next_in = reinterpret_cast<Bytef*>(data.data());
    stream.avail_in = uInt(data.size());
    stream.next_out = reinterpret_cast<Bytef*>(packed.data());
    stream.avail_out = uInt(packed.size());
    deflate(&stream, Z_FINISH);
    packed.truncate(int(stream.total_out));
    deflateEnd(&stream);
    return packed;
}

// A folder pack, which needs no zip writer.
static void pack(const QString& folder, int format) {
    put(folder + "/pack.mcmeta", "{\"pack\":{\"pack_format\":" + QByteArray::number(format) + ",\"description\":\"made up\"}}");
    put(folder + "/assets/minecraft/textures/x.txt", folder.toUtf8());
}

static const QByteArray kOld = "mouseSensitivity:0.31\nfov:0.5\nrenderDistance:30\nao:0\nlang:de_DE\nmaxFps:144\nenableVsync:true\nfullscreen:true\n"
                               "resourcePacks:[\"Emerald\"]\nkey_key.attack:-100\nkey_key.forward:17\nkey_key.sprint:46\nkey_key.sneak:42\nkey_key.togglePerspective:-97\nsoundCategory_master:0.4\n";
static const QByteArray kNew = "version:4189\nao:true\nmouseSensitivity:0.42\nfov:0.25\nguiScale:5\nrenderClouds:\"false\"\nmainHand:\"left\"\ngraphicsMode:0\nlang:de_de\nmaxFps:120\n"
                               "enableVsync:true\nresourcePacks:[\"vanilla\",\"file/Sky\"]\nkey_key.attack:key.mouse.left\nkey_key.forward:key.keyboard.w\n"
                               "key_key.sprint:key.keyboard.r\nkey_key.sneak:key.keyboard.left.shift\nkey_key.togglePerspective:key.mouse.4\nkey_key.swapOffhand:key.keyboard.f\n"
                               "key_key.command:key.keyboard.world.1\nsoundCategory_master:0.6\n";
static const QByteArray kOurs = "mouseSensitivity:0.5\nfov:0.0\nrenderDistance:12\nguiScale:2\nao:2\nfancyGraphics:true\nlang:en_US\nmaxFps:480\nenableVsync:false\nfullscreen:false\nresourcePacks:[\"ATW\"]\n"
                                "somethingNew:kept\nkey_key.attack:-100\nkey_key.forward:17\nkey_key.sprint:29\nkey_key.sneak:42\nkey_key.command:53\nkey_key.togglePerspective:63\nkey_Freelook:56\nsoundCategory_master:1.0\n";

static void options() {
    // Every key there and back.
    int keys = 0;
    for (int code = -100; code < 256; ++code) {
        const QByteArray name = GameOptions::keyName(code);
        int back = 1000;
        if (name.isEmpty())
            continue;
        ++keys;
        CHECK(GameOptions::keyCode(name, back) && back == code);
    }
    CHECK(keys > 110);
    CHECK(GameOptions::keyName(17) == "key.keyboard.w" && GameOptions::keyName(-100) == "key.mouse.left" && GameOptions::keyName(-98) == "key.mouse.middle"
          && GameOptions::keyName(-97) == "key.mouse.4" && GameOptions::keyName(42) == "key.keyboard.left.shift");

    // From a newer game to 1.8.9.
    QByteArray to = GameOptions::convert(kNew, {}, "1.8.9", kOurs);
    CHECK(value(to, "key_key.sprint") == "19" && value(to, "key_key.togglePerspective") == "-97" && value(to, "key_key.sneak") == "42" && value(to, "key_key.attack") == "-100");
    CHECK(value(to, "key_key.command") == "53");        // 1.8.9 has no such key, so its own stays
    CHECK(value(to, "lang") == "de_DE" && value(to, "ao") == "2" && value(to, "guiScale") == "3" && value(to, "fov") == "0.25" && value(to, "soundCategory_master") == "0.6");
    CHECK(value(to, "fancyGraphics") == "false");
    CHECK(value(to, "maxFps") == "480" && value(to, "enableVsync") == "false" && value(to, "fullscreen") == "false" && value(to, "resourcePacks") == "[\"ATW\"]");
    CHECK(value(to, "somethingNew") == "kept" && value(to, "key_Freelook") == "56" && value(to, "version").isEmpty() && value(to, "key_key.swapOffhand").isEmpty() && value(to, "mainHand").isEmpty());

    // 1.8.9 to itself.
    to = GameOptions::convert(kOld, {}, "1.8.9", kOurs);
    CHECK(value(to, "key_key.sprint") == "46" && value(to, "mouseSensitivity") == "0.31" && value(to, "lang") == "de_DE" && value(to, "renderDistance") == "30" && value(to, "maxFps") == "480");

    // 1.8.9 to a newer one: the game brings it up to date itself, so the lines stay and there is no version.
    to = GameOptions::convert(kOld, {}, "1.21.11", "maxFps:260\nenableVsync:false\nonboardAccessibility:false\n");
    CHECK(value(to, "version").isEmpty() && value(to, "key_key.sprint") == "46" && value(to, "key_key.attack") == "-100" && value(to, "lang") == "de_DE");
    CHECK(value(to, "maxFps") == "260" && value(to, "enableVsync") == "false" && value(to, "renderDistance").isEmpty() && value(to, "resourcePacks").isEmpty());
    CHECK(value(to, "autoJump") == "false" && value(to, "tutorialStep") == "none");
    // Not into the lines of a newer game: names and numbers in one file would confuse it.
    to = GameOptions::convert(kOld, {}, "1.21.11", "version:4671\nmaxFps:100\nkey_key.jump:key.keyboard.space\n");
    CHECK(value(to, "version").isEmpty() && value(to, "key_key.jump").isEmpty() && value(to, "maxFps") == "100" && value(to, "key_key.sprint") == "46");

    // Up between newer ones: with the version it was made by.
    to = GameOptions::convert(kNew, {}, "26.4.1", {});
    CHECK(to.startsWith("version:4189\n") && value(to, "graphicsMode") == "0" && value(to, "key_key.sprint") == "key.keyboard.r" && value(to, "mainHand") == "\"left\"");
    // Down: nobody else does that.
    to = GameOptions::convert(kNew, {}, "1.16.5", {});
    CHECK(to.startsWith("version:2586\n") && value(to, "ao") == "2" && value(to, "renderClouds") == "false" && value(to, "mainHand") == "left" && value(to, "key_key.sprint") == "key.keyboard.r");
    to = GameOptions::convert("version:5141\ngraphicsPreset:\"fast\"\nao:false\n", {}, "1.21.1", {});
    CHECK(to.startsWith("version:3955\n") && value(to, "graphicsMode") == "0" && value(to, "graphicsPreset").isEmpty() && value(to, "ao") == "false");
    // A version newer than this table takes everything as it is.
    CHECK(GameOptions::convert(kNew, {}, "27.1", {}).startsWith("version:4189\n"));

    // Lunar's copy is the newer one, but has words of its own and settings of other versions.
    to = GameOptions::convert(kOld, "{\"key_key.sprint\":\"33\",\"fov\":\"90\",\"mouseSensitivity\":\"0.2\",\"key_key.forward\":\"key.keyboard.w\",\"ao\":\"true\",\"graphicsMode\":\"fancy\",\"maxFps\":\"30\"}", "1.8.9", kOurs);
    CHECK(value(to, "key_key.sprint") == "33" && value(to, "fov") == "0.5" && value(to, "mouseSensitivity") == "0.2" && value(to, "key_key.forward") == "17" && value(to, "ao") == "0"
          && value(to, "graphicsMode").isEmpty() && value(to, "maxFps") == "480");
    const QJsonObject lunar = QJsonDocument::fromJson(GameOptions::intoLunar("{\"fov\":\"0.0\",\"key_Zoom\":\"46\",\"lang\":\"en_US\"}", to)).object();
    CHECK(lunar["fov"].toString() == "0.5" && lunar["key_Zoom"].toString() == "46" && lunar["lang"].toString() == "de_DE" && lunar.size() == 3);

    // Packs.
    CHECK(GameOptions::packs(kOld) == QStringList{"Emerald"} && GameOptions::packs(kNew) == QStringList{"Sky"});
    CHECK(value(GameOptions::withPacks(kOurs, "1.8.9", {QString::fromUtf8("\u00a7bBl\u00fc \"x\"")}), "resourcePacks") == "[\"\\u00a7bBl\\u00fc \\\"x\\\"\"]");
    CHECK(value(GameOptions::withPacks({}, "1.21.11", {"A.zip", "B.zip"}), "resourcePacks") == "[\"vanilla\",\"file/A.zip\",\"file/B.zip\"]");

    // Damaged input gives something harmless.
    CHECK(GameOptions::convert("", "{", "1.8.9", kOurs) == GameOptions::convert("", {}, "1.8.9", kOurs) && value(GameOptions::convert("\0\xff:::\n:", {}, "1.8.9", kOurs), "lang") == "en_US");

    // Server lists and worlds.
    const QByteArray file = serverFile({{"One", "One.Example.org"}, {"Two", "two.example.org"}});
    const QVector<Nbt::Server> servers = Nbt::servers(file);
    CHECK(servers.size() == 2 && servers[0].address == "one.example.org" && Nbt::serverList(servers) == file);
    for (int length = 0; length < file.size() - 1; ++length)
        CHECK(Nbt::servers(file.left(length)).isEmpty());
    CHECK(Nbt::worldVersion(world(4189)) == 4189 && Nbt::worldVersion(world(0)) == 0 && Nbt::worldVersion("no world") == -1 && Nbt::worldVersion(world(4189).left(40)) == -1);

    CHECK(FoundGames::versionOf(0) == "1.8.9" && FoundGames::versionOf(4189) == "1.21.4" && FoundGames::versionOf(4200) == "1.21.4" && FoundGames::versionOf(99999).isEmpty());
    CHECK(FoundGames::dataVersionOf("26.4.1") == 5141 && FoundGames::dataVersionOf("1.8.9") == 0 && !FoundGames::knownVersion("27.1"));
}

#if defined(Q_OS_WIN)
static const QString kMinecraft = "/AppData/Roaming/.minecraft", kPrism = "/AppData/Roaming/PrismLauncher", kBadlion = "/AppData/Roaming/Badlion Client";
#elif defined(Q_OS_MACOS)
static const QString kMinecraft = "/Library/Application Support/minecraft", kPrism = "/Library/Application Support/PrismLauncher", kBadlion = "/Library/Application Support/Badlion Client";
#else
static const QString kMinecraft = "/.minecraft", kPrism = "/.local/share/PrismLauncher", kBadlion = "/.local/share/Badlion Client";
#endif

static void minecraft(const QString& home) {
    put(home + kMinecraft + "/options.txt", kNew);
    put(home + kMinecraft + "/servers.dat", serverFile({{"Friends", "play.example.org"}, {"Build", "build.example.org"}}));
    put(home + kMinecraft + "/launcher_profiles.json", "{\"profiles\":{\"a\":{\"lastUsed\":\"2026-01-01T00:00:00.000Z\",\"lastVersionId\":\"fabric-loader-0.16.9-1.21.4\"},"
                                                       "\"b\":{\"lastUsed\":\"2025-01-01T00:00:00.000Z\",\"lastVersionId\":\"1.12.2\"}}}");
    put(home + kMinecraft + "/launcher_accounts.json", "never read");
    put(home + kMinecraft + "/saves/Home/level.dat", world(4189));
    put(home + kMinecraft + "/saves/Home/region/r.0.0.mca", QByteArray(5000, 'r'));
    put(home + kMinecraft + "/saves/Home/session.lock", "x");
    put(home + kMinecraft + "/saves/Old one/level.dat", world(0));
    put(home + kMinecraft + "/saves/Not a world/readme.txt", "x");
    pack(home + kMinecraft + "/resourcepacks/Sky", 46);
}

static void lunar(const QString& home, bool bothFiles = true) {
    const QString root = home + "/.lunarclient", settings = root + "/settings/game";
    put(root + "/profiles/1.8/options.txt", kOld);
    if (bothFiles)
        put(root + "/profiles/1.8/optionsLC.txt", "{\"key_key.sprint\":\"33\"}");
    put(root + "/profiles/1.8/servers.dat", serverFile({{"Friends", "PLAY.example.org"}, {"Practice", "practice.example.org"}}));
    pack(root + "/profiles/1.8/resourcepacks/Emerald", 1);
    for (const QString& name : {"Default", "Bed games"}) {
        put(settings + '/' + name + "/mods.json", "{\"theirs\":\"" + name.toUtf8() + "\"}");
        put(settings + '/' + name + "/performance.json", "{\"hudCaching\":true,\"entities\":\"x\"}");
        put(settings + '/' + name + "/general.json", "{\"borderlessFullscreen\":false}");
        put(settings + '/' + name + "/holiday.zip", "not a setting");
    }
    put(settings + "/Empty folder/readme.txt", "x");
    put(settings + "/profile_manager.json", "[{\"name\":\"Default\",\"displayName\":\"Default\",\"default\":true,\"active\":false},{\"name\":\"Bed games\",\"displayName\":\"Bed\",\"default\":false,\"active\":true,\"iconName\":\"bed\"}]");
    put(settings + "/waypoints.json", "{\"waypoints\":1}");
    put(settings + "/version", "7");
    put(settings + "/accounts.json", "never read");
}

// Every file below a folder with its content and time: nothing may change there.
static QMap<QString, QByteArray> picture(const QString& folder) {
    QMap<QString, QByteArray> files;
    QDirIterator it(folder, QDir::Files | QDir::Hidden, QDirIterator::Subdirectories);
    while (it.hasNext()) {
        const QString path = it.next();
        files[path] = get(path) + QByteArray::number(it.fileInfo().lastModified().toMSecsSinceEpoch());
    }
    return files;
}

static void find(const QString& scratch) {
    using FoundGames::Kind;
    auto look = [&](const QString& name) {
        qputenv("ATW_TEST_HOME", (scratch + '/' + name).toUtf8());
        return FoundGames::search();
    };
    QDir().mkpath(scratch + "/fresh");
    FoundGames::Found found = look("fresh");
    CHECK(!found.anything() && found.kinds.isEmpty() && found.lastVersion.isEmpty() && found.packs == 0);

    minecraft(scratch + "/minecraft");
    found = look("minecraft");
    CHECK(found.anything() && found.kinds == QVector<Kind>{Kind::Minecraft} && found.games.size() == 1 && found.games[0].version == "1.21.4" && found.lastVersion == "1.21.4");
    CHECK(found.servers == 2 && found.packs == 1 && found.worlds.size() == 2 && found.lunarProfiles.isEmpty() && found.worldBytes == 0);
    FoundGames::measure(found);
    CHECK(found.worldBytes > 5000);

    lunar(scratch + "/lunar");
    found = look("lunar");
    CHECK(found.kinds == QVector<Kind>{Kind::Lunar} && found.games.size() == 1 && found.games[0].version == "1.8" + QString(found.games[0].version == "1.8.9" ? ".9" : ""));
    CHECK(found.lunarProfiles == QStringList({"Bed games", "Default"}) && found.servers == 2 && found.packs == 1);

    // Everything, with a modpack that was played last and a Lunar that keeps its game somewhere else.
    const QString all = scratch + "/everything";
    minecraft(all);
    lunar(all);
    put(all + kPrism + "/instances/Pack/.minecraft/options.txt", kNew);
    pack(all + kPrism + "/instances/Pack/.minecraft/resourcepacks/Other", 46);
    put(all + "/games/lunar/options.txt", kOld);
    put(all + "/.lunarclient/settings/launcher.json", QJsonDocument(QJsonObject{{"settings", QJsonObject{{"gameDirectory", all + "/games/lunar"}}}}).toJson());
    QDir().mkpath(all + kBadlion);
    age(all + kMinecraft + "/options.txt", 10);
    age(all + "/.lunarclient/profiles/1.8/options.txt", 3);
    age(all + "/.lunarclient/profiles/1.8/optionsLC.txt", 2);
    age(all + "/games/lunar/options.txt", 40);
    found = look("everything");
    CHECK(found.kinds == QVector<Kind>({Kind::Minecraft, Kind::Lunar, Kind::Badlion, Kind::Other}) && found.games.size() == 4);
    CHECK(found.games[0].kind == Kind::Lunar && found.games[0].folder.endsWith("/profiles/1.8") && found.games[1].kind == Kind::Minecraft && found.games[3].kind == Kind::Other);
    CHECK(found.servers == 3 && found.packs == 3 && found.lastVersion.startsWith("1.8"));
}

static void take(const QString& scratch) {
    const QString home = scratch + "/home", ours = scratch + "/package";
    minecraft(home);
    lunar(home);
    age(home + kMinecraft + "/options.txt", 5);
    qputenv("ATW_TEST_HOME", home.toUtf8());
    Import::Places places;
    places.targets = {{"26.4.1", ours + "/games/26.4.1", 104}, {"1.21.11", ours + "/games/1.21.11", 75}, {"1.21.4", ours + "/games/1.21.4", 46}, {"1.8.9", ours + "/games/1.8.9", 1}};
    places.classicLunar = ours + "/classic/settings/game";
    places.newerLunar = ours + "/newer/settings/game";
    places.replaced = ours + "/replaced";
    put(ours + "/games/1.8.9/options.txt", kOurs);
    put(ours + "/games/1.8.9/optionsLC.txt", "{\"key_key.sprint\":\"29\",\"key_Freelook\":\"56\"}");
    put(ours + "/games/1.8.9/servers.dat", serverFile({{"ATW", "atw.example.org"}, {"Friends", "play.example.org"}}));
    put(ours + "/classic/settings/game/Default/mods.json", "{\"ours\":1}");
    put(ours + "/classic/settings/game/profile_manager.json", "[{\"name\":\"Default\",\"displayName\":\"Default\",\"default\":true,\"active\":true}]");
    Import::remember(places);
    CHECK(!Import::changed(places));

    const QMap<QString, QByteArray> before = picture(home);
    const FoundGames::Found found = FoundGames::search();
    CHECK(found.games.first().kind == FoundGames::Kind::Lunar);
    const Import::Result result = Import::take(found, Import::Choice(), places);
    CHECK(result.problems.isEmpty() && result.profiles == 2 && result.servers == 3 && result.packs == 1 && result.worlds == 0);
    // Hard links share the time and the content, so even those leave no trace.
    CHECK(picture(home) == before);

    const QByteArray classic = get(ours + "/games/1.8.9/options.txt"), newest = get(ours + "/games/26.4.1/options.txt"), near = get(ours + "/games/1.21.4/options.txt");
    CHECK(value(classic, "key_key.sprint") == "33" && value(classic, "maxFps") == "480" && value(classic, "somethingNew") == "kept" && GameOptions::packs(classic) == QStringList{"Emerald"});
    CHECK(QFileInfo::exists(ours + "/games/1.8.9/resourcepacks/Emerald/pack.mcmeta"));
    const QJsonObject copy = QJsonDocument::fromJson(get(ours + "/games/1.8.9/optionsLC.txt")).object();
    CHECK(copy["key_key.sprint"].toString() == "33" && copy["key_Freelook"].toString() == "56");
    // Lunar was played last, but for 1.21 there are options of 1.21.4 that are five days old.
    CHECK(value(newest, "key_key.sprint") == "33" && value(newest, "enableVsync") == "false" && value(near, "key_key.sprint") == "key.keyboard.r" && value(near, "version") == "4189");
    CHECK(GameOptions::packs(near) == QStringList{"Sky"} && QFileInfo::exists(ours + "/games/1.21.4/resourcepacks/Sky/pack.mcmeta") && !QFileInfo::exists(ours + "/games/26.4.1/resourcepacks"));

    QStringList addresses;
    for (const Nbt::Server& server : Nbt::servers(get(ours + "/games/1.8.9/servers.dat")))
        addresses << server.address;
    CHECK(addresses == QStringList({"play.example.org", "practice.example.org", "build.example.org", "atw.example.org"}));
    CHECK(Nbt::servers(get(ours + "/games/26.4.1/servers.dat")).size() == 3);

    const QString one = places.classicLunar, two = places.newerLunar;
    CHECK(get(one + "/Default/mods.json").contains("theirs") && get(one + "/ATW/mods.json") == "{\"ours\":1}" && get(two + "/Bed games/mods.json").contains("Bed games") && !QFileInfo::exists(two + "/ATW"));
    CHECK(get(two + "/Default/performance.json") == "{\"entities\":\"x\"}" && get(two + "/waypoints.json") == "{\"waypoints\":1}");
    QStringList names;
    int active = 0;
    for (const QJsonValue& each : QJsonDocument::fromJson(get(one + "/profile_manager.json")).array()) {
        names << each.toObject()["name"].toString();
        active += each.toObject()["active"].toBool() ? names.size() : 0;
    }
    CHECK(names == QStringList({"Bed games", "Default", "ATW"}) && active == 1);
    // Sign-ins and other things in Lunar's folder stay there.
    for (const QString& path : picture(ours).keys())
        CHECK(!path.contains("account", Qt::CaseInsensitive) && !path.contains("holiday") && !path.contains("Empty folder") && !get(path).contains("never read"));
    // What was there is kept.
    int kept = 0;
    for (const QString& path : picture(places.replaced).keys())
        kept += get(path) == kOurs || get(path) == "{\"ours\":1}";
    CHECK(kept == 2);

    // How the window of 1.8.9 opens is ATW's.
    CHECK(get(one + "/Bed games/general.json") == "{\"borderlessFullscreen\":true}" && get(two + "/Bed games/general.json") == "{\"borderlessFullscreen\":false}");
    CHECK(get(two + "/version") == "7" && !QFileInfo::exists(one + "/version"));

    // A current Lunar writes another format: 1.8.9 gets it as its older build does, the others get it as it is.
    const QString settings = home + "/.lunarclient/settings/game";
    put(settings + "/version", "44");
    put(settings + "/migrator-hash", "123");
    put(settings + "/Default/mods.json", "{\"version\":44,\"coreVersion\":4,\"FPS\":{\"x\":3.5,\"enabled\":true,\"options\":{\"scale\":1.25,\"textColor\":{\"value\":-5}}}}");
    put(settings + "/Default/mods/FPS.json", "{\"version\":44}");
    put(two + "/Default/mods/OLD.json", "{}");
    Import::take(FoundGames::search(), Import::Choice(), places);
    CHECK(get(one + "/Default/mods.json") == "{\"FPS\":{\"enabled\":true,\"options\":{\"scale\":\"1.25\",\"textColor\":{\"value\":-5}},\"x\":3.5},\"version\":7}" && !QFileInfo::exists(one + "/Default/mods"));
    CHECK(get(two + "/Default/mods/FPS.json") == "{\"version\":44}" && !QFileInfo::exists(two + "/Default/mods/OLD.json") && get(two + "/version") == "44" && get(two + "/migrator-hash") == "123");
    CHECK(get(one + "/ATW/mods.json") == "{\"ours\":1}");

    // After playing without Lunar its own copy of the options is an old one.
    put(home + "/.lunarclient/profiles/1.8/options.txt", kOld);
    age(home + "/.lunarclient/profiles/1.8/optionsLC.txt", 20);
    Import::take(FoundGames::search(), Import::Choice(), places);
    CHECK(value(get(ours + "/games/1.8.9/options.txt"), "key_key.sprint") == "46");

    // Later: a change of the player's is noticed.
    CHECK(!Import::changed(places));
    put(ours + "/games/1.21.11/options.txt", newest + "fov:0.1\n");
    CHECK(Import::changed(places));
    // Only what was asked for.
    Import::Choice servers;
    servers.options = servers.packs = servers.lunar = false;
    const QByteArray changed = get(ours + "/games/1.21.11/options.txt");
    Import::take(found, servers, places);
    CHECK(get(ours + "/games/1.21.11/options.txt") == changed);
}

static void worlds(const QString& scratch) {
    const QString home = scratch + "/home", ours = scratch + "/package";
    minecraft(home);
    qputenv("ATW_TEST_HOME", home.toUtf8());
    Import::Places places;
    places.targets = {{"26.4.1", ours + "/26.4.1", 104}, {"1.21.4", ours + "/1.21.4", 46}, {"1.20.1", ours + "/1.20.1", 15}, {"1.8.9", ours + "/1.8.9", 1}};
    places.replaced = ours + "/replaced";
    CHECK(places.versionOf(0) == "1.8.9" && places.versionOf(4189) == "1.21.4" && places.versionOf(4325) == "26.4.1" && places.versionOf(99999).isEmpty());
    put(ours + "/1.21.4/saves/Home/level.dat", "another world of that name");
    const QMap<QString, QByteArray> before = picture(home);
    Import::Choice choice;
    choice.options = choice.packs = choice.servers = choice.lunar = false;
    choice.worlds = true;
    for (int round = 0; round < 2; ++round) {       // the second time everything is there already
        Importer importer;
        bool settled = false, finished = false;
        QObject::connect(&importer, &Importer::settled, [&]() { settled = true; });
        QObject::connect(&importer, &Importer::finished, [&](const Import::Result& result) {
            finished = true;
            CHECK(settled && result.worlds == 2 && result.problems.isEmpty());
        });
        importer.start(FoundGames::search(), choice, places);
        CHECK(importer.settling() && importer.copying());
        QElapsedTimer time;
        time.start();
        while (!finished && time.elapsed() < 20000)
            QCoreApplication::processEvents(QEventLoop::WaitForMoreEvents, 100);
        CHECK(finished && !importer.settling() && !importer.copying());
    }
    CHECK(picture(home) == before);
    CHECK(QDir(ours + "/1.21.4/saves").entryList(QDir::Dirs | QDir::NoDotAndDotDot) == QStringList({"Home", "Home (2)"}));
    CHECK(get(ours + "/1.21.4/saves/Home/level.dat") == "another world of that name" && get(ours + "/1.21.4/saves/Home (2)/region/r.0.0.mca") == QByteArray(5000, 'r'));
    CHECK(!QFileInfo::exists(ours + "/1.21.4/saves/Home (2)/session.lock") && !QFileInfo::exists(ours + "/1.21.4/.atw-world-part") && QFileInfo::exists(ours + "/1.8.9/saves/Old one/level.dat"));
}

// A little Modrinth on this computer.
class Shop : public QTcpServer {
public:
    QMap<QByteArray, QByteArray> answers;       // by the start of the path
    QByteArrayList asked, agents;

    QString address() const { return QStringLiteral("http://127.0.0.1:%1").arg(serverPort()); }

protected:
    void incomingConnection(qintptr handle) override {
        QTcpSocket* socket = new QTcpSocket(this);
        socket->setSocketDescriptor(handle);
        connect(socket, &QTcpSocket::readyRead, this, [this, socket]() {
            const QByteArray request = socket->property("request").toByteArray() + socket->readAll();
            socket->setProperty("request", request);
            if (!request.contains("\r\n\r\n"))
                return;
            const QByteArray path = request.split(' ').value(1);
            asked << path;
            for (const QByteArray& line : request.split('\n'))
                if (line.toLower().startsWith("user-agent:"))
                    agents << line.mid(11).trimmed();
            QByteArray body;
            bool known = false;
            for (auto each = answers.cbegin(); each != answers.cend(); ++each)
                if (path.startsWith(each.key())) {
                    body = each.value();
                    known = true;
                }
            socket->write("HTTP/1.1 " + QByteArray(known ? "200 OK" : "404 Not Found") + "\r\nConnection: close\r\nContent-Length: " + QByteArray::number(body.size()) + "\r\n\r\n" + body);
            socket->disconnectFromHost();
        });
    }
};

static bool until(const std::function<bool()>& done) {
    QElapsedTimer time;
    time.start();
    while (!done() && time.elapsed() < 15000)
        QCoreApplication::processEvents(QEventLoop::WaitForMoreEvents, 50);
    return done();
}

static void shop(const QString& scratch) {
    Shop server;
    CHECK(server.listen(QHostAddress::LocalHost));
    qputenv("ATW_PACKS_TEST", server.address().toUtf8());
    const QByteArray good(300000, 'p'), hash = QCryptographicHash::hash(good, QCryptographicHash::Sha512).toHex();
    auto files = [&](const QByteArray& name, const QByteArray& url, const QByteArray& sum, const QByteArray& version) {
        return "[{\"version_type\":\"beta\",\"game_versions\":[\"" + version + "\"],\"files\":[]},{\"version_type\":\"release\",\"game_versions\":[\"" + version + "\"],\"files\":[{\"primary\":true,\"filename\":\""
            + name + "\",\"url\":\"" + url + "\",\"size\":300000,\"hashes\":{\"sha512\":\"" + sum + "\"}}]}]";
    };
    const QByteArray at = server.address().toUtf8();
    server.answers["/v2/search?"] = "{\"hits\":[{\"project_id\":\"goodPack\",\"title\":\"Good\",\"author\":\"somebody\",\"icon_url\":\"" + at + "/icon.webp\"},"
                                    "{\"project_id\":\"badHash1\",\"title\":\"Bad\",\"author\":\"x\"},{\"project_id\":\"elsewher\",\"title\":\"Elsewhere\",\"author\":\"x\"},"
                                    "{\"project_id\":\"evilName\",\"title\":\"Evil\",\"author\":\"x\"},{\"project_id\":\"50dA9Sha\",\"title\":\"Needs mods\",\"author\":\"x\"},"
                                    "{\"project_id\":\"../../x\",\"title\":\"No id\",\"author\":\"x\"}]}";
    server.answers["/v2/projects?"] = "[{\"id\":\"goodPack\",\"raw_icon_url\":\"" + at + "/icon.png\"}]";
    server.answers["/v2/project/goodPack/version"] = files("Good.zip", at + "/good.zip", hash, "1.21.11");
    server.answers["/v2/project/badHash1/version"] = files("Bad.zip", at + "/bad.zip", hash, "1.21.11");
    server.answers["/v2/project/elsewher/version"] = files("Else.zip", "https://example.org/else.zip", hash, "1.21.11");
    server.answers["/v2/project/evilName/version"] = files("../evil.zip", at + "/good.zip", hash, "1.21.11");
    server.answers["/good.zip"] = good;
    server.answers["/bad.zip"] = QByteArray(300000, 'q');
    server.answers["/icon.png"] = "a picture";

    const QString cache = scratch + "/cache", folder = scratch + "/resourcepacks";
    QVector<PackOffer> list;
    int answers = 0;
    QMap<QString, QString> came;
    QByteArray picture;
    auto listen = [&](PackShop& packs) {
        QObject::connect(&packs, &PackShop::offers, [&](const QString&, const QVector<PackOffer>& now) { list = now; ++answers; });
        QObject::connect(&packs, &PackShop::fetched, [&](const QString&, const QString& project, const QString& name) { came[project] = name; });
        QObject::connect(&packs, &PackShop::pictureCame, [&](const QString&, const QByteArray& image) { picture = image; });
    };
    {
        PackShop packs(cache);
        listen(packs);
        packs.look("1.21.11");
        CHECK(until([&]() { return answers == 1; }));
        CHECK(list.size() == 2 && list[0].title == "Good" && list[0].author == "somebody" && list[0].size == 300000 && list[0].icon.endsWith("/icon.png"));
        for (const PackOffer& offer : list)
            packs.fetch("1.21.11", offer, folder);
        packs.askPicture(list[0]);
        CHECK(until([&]() { return came.size() == 2 && !picture.isEmpty(); }));
        CHECK(came["goodPack"] == "Good.zip" && came["badHash1"].isEmpty() && get(folder + "/Good.zip") == good && picture == "a picture");
        // Nothing half and nothing wrong is left.
        CHECK(QDir(folder).entryList(QDir::Files | QDir::Hidden) == QStringList{"Good.zip"});
        // A pack of the player's own with the same name stays.
        put(folder + "/Good.zip", "the player's own");
        came.clear();
        packs.fetch("1.21.11", list[0], folder);
        CHECK(until([&]() { return came.size() == 1; }) && came["goodPack"] == "Good (2).zip" && get(folder + "/Good.zip") == "the player's own");
    }
    for (const QByteArray& agent : server.agents)
        CHECK(agent == QByteArray("ATW-Client/") + BuildConfig::VERSION.toUtf8());
    CHECK(!server.agents.isEmpty());
    // The next time the answers are here already, and without internet too.
    server.close();
    const int before = int(server.asked.size());
    {
        PackShop packs(cache);
        listen(packs);
        packs.look("1.21.11");
        CHECK(until([&]() { return answers == 2; }) && list.size() == 2 && server.asked.size() == before);
        packs.look("1.20.1");
        CHECK(until([&]() { return answers == 3; }) && list.isEmpty());
    }
    CHECK(PackShop::trusted("https://cdn.modrinth.com/data/x.zip") && !PackShop::trusted("https://cdn.modrinth.com.example.org/x.zip") && !PackShop::trusted("http://cdn.modrinth.com/x.zip"));
    CHECK(PackShop::classicPicks().size() >= 10);
}

// The profiles that come with the package.
static void profiles(const QString& folder) {
    const QString from = folder + "/profiles", settings = folder + "/game", manager = settings + "/profile_manager.json";
    put(from + "/Star/classic/mods.json", "{\"old\":1}");
    put(from + "/Star/newer/mods/fps.json", "{\"new\":1}");
    put(from + "/Star/keys.txt", "key_key.sprint:23\nkey_key.hotbar.8:-97\nkey_key.smoothCamera:0\nmouseSensitivity:0.12\n");
    const auto names = [&]() {
        QStringList all;
        for (const QJsonValue& each : QJsonDocument::fromJson(get(manager)).array())
            all << each.toObject()["name"].toString() + (each.toObject()["active"].toBool() ? "*" : "");
        return all.join(' ');
    };
    CHECK(SharedProfiles::offer(from, settings, true) == 1 && names() == "Default* Star");
    CHECK(get(settings + "/Star/mods.json") == "{\"old\":1}" && get(settings + "/Star/atw-keys.txt") == get(from + "/Star/keys.txt"));
    // Deleted means gone, and what was changed stays changed.
    put(manager, "[{\"name\":\"Mine\",\"active\":true}]");
    CHECK(SharedProfiles::offer(from, settings, true) == 0 && names() == "Mine*");

    CHECK(SharedProfiles::offer(from, folder + "/new", false) == 1 && get(folder + "/new/Star/mods/fps.json") == "{\"new\":1}" && !QFile::exists(folder + "/new/Star/mods.json"));
    CHECK(get(folder + "/new/Star/atw-keys.txt") == "key_key.sprint:key.keyboard.i\nkey_key.hotbar.8:key.mouse.4\nkey_key.smoothCamera:key.keyboard.unknown\nmouseSensitivity:0.12\nkey_key.swapOffhand:key.keyboard.unknown\n");
    // Somebody's own profile of that name is not touched.
    put(folder + "/own/profile_manager.json", "[{\"name\":\"Default\",\"active\":true},{\"name\":\"star\"}]");
    CHECK(SharedProfiles::offer(from, folder + "/own", true) == 0 && !QFile::exists(folder + "/own/Star/atw-keys.txt"));
}

int main(int argc, char* argv[]) {
    QGuiApplication app(argc, argv);
    const QString part = app.arguments().value(2);
    QTemporaryDir folder(app.arguments().value(1, QDir::tempPath()) + "/onboard-XXXXXX");
    if (!folder.isValid())
        return 2;
    if (part == "options")
        options();
    else if (part == "find")
        find(folder.path());
    else if (part == "import")
        take(folder.path());
    else if (part == "worlds")
        worlds(folder.path());
    else if (part == "shop")
        shop(folder.path());
    else if (part == "profiles")
        profiles(folder.path());
    else
        return 2;
    QTextStream(stdout) << (failures ? "FAILED " : "passed ") << part << Qt::endl;
    return failures ? 1 : 0;
}
