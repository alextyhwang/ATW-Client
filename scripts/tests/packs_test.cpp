// Standalone test of src/core/packs. Build with the repository's QtGui/zlib toolchain
// and the .cpp files in that folder except packservice.cpp.
//   packs_test SCRATCH            checks in a new folder under SCRATCH
//   packs_test --scan GAME CACHE  times a scan of this computer; prints counts only
//   packs_test --kinds GAME OUT   what each pack of this computer is taken for, with times and pictures; no names
#include "../../src/core/packs/packbook.h"
#include "../../src/core/packs/packscanner.h"
#include "../../src/core/packs/packselection.h"
#include "../../src/core/packs/packversion.h"

#include <QBuffer>
#include <QDateTime>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QGuiApplication>
#include <QImage>
#include <QMap>
#include <QPainter>
#include <QRegularExpression>
#include <QTemporaryDir>
#include <QTextStream>
#include <QtEndian>
#include <zlib.h>

#ifdef Q_OS_WIN
#include <windows.h>
#include <psapi.h>
#endif

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static QByteArray le(quint32 value, int bytes) {
    QByteArray result;
    for (int i = 0; i < bytes; ++i) result += char(value >> (8 * i));
    return result;
}

struct Item { QByteArray name, data; bool deflated = false; quint32 claimed = 0; };

static QByteArray zip(const QList<Item>& items, const QByteArray& comment = {}) {
    QByteArray body, directory;
    for (const Item& item : items) {
        QByteArray stored = item.data;
        if (item.deflated) {
            stored.resize(int(compressBound(uLong(item.data.size()))) + 16);
            z_stream s{};
            deflateInit2(&s, 9, Z_DEFLATED, -MAX_WBITS, 8, Z_DEFAULT_STRATEGY);
            s.next_in = (Bytef*)item.data.data(); s.avail_in = uInt(item.data.size());
            s.next_out = (Bytef*)stored.data(); s.avail_out = uInt(stored.size());
            deflate(&s, Z_FINISH);
            stored.truncate(int(s.total_out));
            deflateEnd(&s);
        }
        const quint32 crc = quint32(crc32(0, (const Bytef*)item.data.constData(), uInt(item.data.size())));
        const quint32 full = item.claimed ? item.claimed : quint32(item.data.size());
        const QByteArray common = le(20, 2) + le(0, 2) + le(item.deflated ? 8 : 0, 2) + le(0, 4) + le(crc, 4)
            + le(quint32(stored.size()), 4) + le(full, 4) + le(quint32(item.name.size()), 2) + le(0, 2);
        directory += le(0x02014b50, 4) + le(20, 2) + common + le(0, 2) + le(0, 2) + le(0, 2) + le(0, 4)
            + le(quint32(body.size()), 4) + item.name;
        body += le(0x04034b50, 4) + common + item.name + stored;
    }
    return body + directory + le(0x06054b50, 4) + le(0, 4) + le(quint32(items.size()), 2) + le(quint32(items.size()), 2)
        + le(quint32(directory.size()), 4) + le(quint32(body.size()), 4) + le(quint32(comment.size()), 2) + comment;
}

static void save(const QString& path, const QByteArray& bytes) {
    QDir().mkpath(QFileInfo(path).path());
    QFile file(path);
    if (!file.open(QIODevice::WriteOnly) || file.write(bytes) != bytes.size()) qFatal("cannot write test file");
}

static QByteArray load(const QString& path) {
    QFile file(path);
    return file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray("<missing>");
}

static QByteArray png(int size) {
    QImage image(size, size, QImage::Format_ARGB32);
    image.fill(Qt::red);
    QByteArray bytes;
    QBuffer buffer(&bytes);
    image.save(&buffer, "png");
    return bytes;
}

static QByteArray meta(const QByteArray& format, const QByteArray& more = {}) {
    return "{\"pack\":{\"pack_format\":" + format + ",\"description\":\"Hi\"" + more + "}}";
}

static PackInfo reading(const QString& path) {
    PackInfo pack;
    pack.path = path;
    if (PackReader::stat(pack)) PackReader::read(pack, 36);
    return pack;
}

static void testVersions() {
    CHECK(PackVersion::describe(1, 1) == "1.6 - 1.8.9");
    CHECK(PackVersion::describe(12, 12) == "1.19.3");
    CHECK(PackVersion::describe(1, 34) == "1.6 - 1.21.1");
    CHECK(PackVersion::describe(16, 99999) == "1.20.2 or newer");
    CHECK(PackVersion::describe(0, 0).isEmpty());
    CHECK(PackText::plain(PackText::displayName(QStringLiteral("!   \u00a7b\u00a7lBlue \u00a76[16x].zip"))) == "Blue [16x]");
    CHECK(PackText::displayName(QStringLiteral("!!!.zip")) == "!!!.zip");
}

// The upper square is green, what is below it blue.
static QByteArray strip(int width, int height) {
    QImage image(width, height, QImage::Format_ARGB32);
    image.fill(Qt::blue);
    for (int x = 0; x < width; ++x)
        for (int y = 0; y < qMin(width, height); ++y)
            image.setPixelColor(x, y, Qt::green);
    QByteArray bytes;
    QBuffer buffer(&bytes);
    image.save(&buffer, "png");
    return bytes;
}

// A picture of its own for every name.
static QByteArray tile(int width, int height, int seed) {
    QImage image(width, height, QImage::Format_ARGB32);
    for (int y = 0; y < height; ++y)
        for (int x = 0; x < width; ++x)
            image.setPixelColor(x, y, QColor(x * 8 % 256, seed % 256, (seed / 256 * 16 + y / 8) % 256));
    QByteArray bytes;
    QBuffer buffer(&bytes);
    image.save(&buffer, "png");
    return bytes;
}

static void testLook(const QString& dir) {
    const QByteArray textures = "assets/minecraft/textures/";
    const QList<Item> files{{"pack.mcmeta", meta("1")}, {"pack.png", png(512), true}, {textures + "items/diamond_sword.png", tile(32, 32, 7), true},
                            {textures + "items/ender_pearl.png", "not a picture"}, {textures + "blocks/diamond_ore.png", strip(16, 64), true},
                            {textures + "blocks/obsidian.png", strip(512, 512)}, {textures + "block/oak_planks.png", strip(16, 16)}};
    save(dir + "/look/a.zip", zip(files));
    for (const Item& file : files)
        save(dir + "/look/folder/" + QString::fromLatin1(file.name), file.data);
    for (const char* name : {"/look/a.zip", "/look/folder"}) {
        const PackInfo pack = reading(dir + name);
        const PackLook look = PackReader::look(pack, true);
        CHECK(QImage::fromData(look.icon).size() == QSize(256, 256));
        CHECK(look.items.size() == 1 && QImage::fromData(look.items.value(0)).size() == QSize(32, 32));
        // An animation shows its first picture, a large one is made smaller.
        CHECK(look.blocks.size() == 2 && QImage::fromData(look.blocks.value(0)).size() == QSize(16, 16));
        CHECK(QImage::fromData(look.blocks.value(0)).pixelColor(8, 15) == QColor(Qt::green));
        CHECK(QImage::fromData(look.blocks.value(1)).size() == QSize(128, 128));
        CHECK(PackReader::size(pack) > 1000);
        // Newer versions look for their own names first, and take the old ones where there are no others.
        const PackLook newer = PackReader::look(pack, false);
        CHECK(newer.blocks.size() == 1 && newer.items.size() == 1);
    }
    PackInfo missing;
    missing.path = dir + "/look/missing.zip";
    CHECK(PackReader::look(missing, true).items.isEmpty());
}

// Each kind of pack, made up from names and small pictures, as a zip and as a folder.
static void testKinds(const QString& dir) {
    int count = 0;
    const auto check = [&](const QList<Item>& files, const char* format = "1") {
        QList<Item> all{{"pack.mcmeta", meta(format)}};
        all += files;
        const QString path = dir + QStringLiteral("/kinds/%1").arg(++count);
        save(path + ".zip", zip(all));
        for (const Item& file : all)
            save(path + "/" + QString::fromLatin1(file.name), file.data);
        const PackInfo pack = reading(path + ".zip"), folder = reading(path);
        CHECK(pack.kind.words == folder.kind.words && pack.kind.overlay == folder.kind.overlay);
        CHECK(PackReader::look(pack, true).items == PackReader::look(folder, true).items);
        return pack;
    };
    const auto many = [](const QByteArray& folder, int number, int from = 0) {
        QList<Item> result;
        for (int i = 0; i < number; ++i)
            result.append({folder + "thing" + QByteArray::number(from + i) + ".png", tile(16, 16, from + i)});
        return result;
    };
    const QByteArray textures = "assets/minecraft/textures/", cit = "assets/minecraft/mcpatcher/cit/";

    // A reskin of everything, and one of blocks and items.
    QList<Item> files = many(textures + "blocks/", 200) + many(textures + "items/", 130, 500);
    files.append({textures + "items/diamond_sword.png", tile(16, 16, 900)});
    files.append({textures + "blocks/planks_oak.png", tile(16, 16, 901)});
    PackInfo pack = check(files);
    CHECK(pack.kind.words == "Blocks and items" && !pack.kind.overlay);
    PackLook look = PackReader::look(pack, true);
    CHECK(look.items.size() == 5 && look.blocks.size() == 5 && look.items.first() == tile(16, 16, 900) && look.blocks.first() == tile(16, 16, 901));
    const QList<Item> base = files + many(textures + "gui/", 10, 1000) + many(textures + "entity/", 10, 1100);
    CHECK(check(base).kind.words == "All textures");

    // SkyBlock's items by their ids. Thousands of others may lie in one folder: every folder gets its place.
    QList<Item> skyblock;
    for (const char* folder : {"armor/", "pets/", "swords/"})
        for (int i = 0; i < 30; ++i) {
            const QByteArray name = cit + folder + "thing" + QByteArray::number(i);
            skyblock.append({name + ".properties", "type=item\nitems=diamond_sword\nnbt.ExtraAttributes.id=THING_" + QByteArray::number(i) + "\n", true});
            skyblock.append({name + ".png", tile(16, 16 * (1 + i % 2), 2000 + i + 40 * folder[1])});
        }
    skyblock.append({cit + "none/empty.png", png(16)});
    skyblock.append({cit + "none/broken.png", "no picture"});
    pack = check(skyblock);
    CHECK(pack.kind.words == "Skyblock items" && pack.kind.overlay);
    look = PackReader::look(pack, true);
    CHECK(look.items.size() == PackLook::kSpecial && look.blocks.isEmpty() && look.wide.isEmpty());
    for (const QByteArray& picture : look.items)
        CHECK(QImage::fromData(picture).size() == QSize(16, 16));
    QMap<QByteArray, int> folders;
    for (const PackPicture& picture : pack.kind.pictures)
        ++folders[picture.file.name.split('/')[4]];
    CHECK(folders.value("armor") >= 10 && folders.value("pets") >= 10 && folders.value("swords") >= 10);
    // With all blocks and items too it needs no other pack.
    pack = check(base + skyblock);
    CHECK(!pack.kind.overlay);
    pack = check(many(textures + "blocks/", 200) + many(textures + "items/", 130, 500) + skyblock + many(cit + "more/", 400, 3000));
    CHECK(pack.kind.words == "Skyblock items and blocks" && !pack.kind.overlay);
    look = PackReader::look(pack, true);
    CHECK(look.blocks.size() == 5 && look.items.size() == PackLook::kSpecial);

    // A head shows its face, and many frames of one item show it once.
    QImage skin(64, 64, QImage::Format_ARGB32);
    skin.fill(Qt::transparent);
    for (int i = 0; i < 128; ++i) {
        skin.setPixelColor(8 + i % 16, i / 16, Qt::gray);
        skin.setPixelColor(8 + i % 8, 8 + i / 8 % 8, i % 2 ? Qt::yellow : Qt::red);
    }
    QByteArray skinned;
    QBuffer skinFile(&skinned);
    skin.save(&skinFile, "png");
    pack = check(skyblock + QList<Item>{{cit + "heads/a_head.png", skinned}});
    bool shown = false;
    for (const QByteArray& picture : PackReader::look(pack, true).items)
        shown |= QImage::fromData(picture).size() == QSize(8, 8);
    CHECK(shown);
    QList<Item> frames = many(cit + "all/", 30);
    for (int i = 0; i < 200; ++i)
        frames.append({cit + "all/moving/frame" + QByteArray::number(i) + ".png", tile(16, 16, 5000 + i)});
    for (int i = 0; i < 30; ++i)
        frames.append({cit + "all/item" + char('a' + i % 26) + char('a' + i / 26) + ".png", tile(16, 16, 6000 + i)});
    pack = check(frames);
    int moving = 0;
    for (const PackPicture& picture : pack.kind.pictures)
        moving += picture.file.name.contains("/moving/");
    CHECK(moving == 1);

    // The same for newer versions: folders of other mods, and item models with conditions.
    pack = check(many("assets/firmskyblock/textures/item/", 20), "46");
    CHECK(pack.kind.words == "Skyblock items" && pack.kind.overlay);
    pack = check(many("assets/skyblockhud/textures/bars/", 20));
    CHECK(pack.kind.words == "Skyblock interface" && pack.kind.overlay);
    pack = check(many("assets/server/textures/item/", 20) + QList<Item>{{"assets/minecraft/items/stick.json", "{\"model\":{\"property\":\"minecraft:custom_model_data\"}}"}}, "46");
    CHECK(pack.kind.words == "Custom items" && pack.kind.overlay);
    // Names given in an anvil belong to no game mode.
    QList<Item> named = many(cit, 20);
    named.append({cit + "a.properties", "items=iron_sword\nnbt.display.Name=ipattern:*excalibur*\n"});
    CHECK(check(named).kind.words == "Custom items");

    // The pictures of a clock are one item.
    QList<Item> clock;
    for (int i = 0; i < 64; ++i)
        clock.append({textures + "item/clock_" + QByteArray::number(i) + ".png", tile(16, 16, 7000 + i)});
    for (const char* name : {"apple", "bone", "book", "bowl", "brick", "coal", "egg"})
        clock.append({textures + "item/" + name + ".png", tile(16, 16, 7100 + name[0] * 2 + name[1])});
    pack = check(clock, "46");
    int clocks = 0;
    for (const PackPicture& picture : pack.kind.pictures)
        clocks += picture.file.name.contains("clock");
    CHECK(clocks == 1);

    // Parts of the game.
    pack = check({{textures + "items/diamond_sword.png", tile(16, 16, 1)}, {textures + "items/iron_sword.png", tile(16, 16, 2)}, {textures + "items/diamond_helmet.png", tile(16, 16, 3)},
                  {textures + "models/armor/diamond_layer_1.png", tile(64, 32, 4)}});
    CHECK(pack.kind.words == "PvP: swords and armor" && !pack.kind.overlay && PackReader::look(pack, true).items.size() == 3);
    pack = check({{"assets/minecraft/mcpatcher/sky/world0/sky1.properties", "startFadeIn=6:00\n"}, {"assets/minecraft/mcpatcher/sky/world0/a.png", tile(96, 64, 1)}});
    CHECK(pack.kind.words == "Sky");
    look = PackReader::look(pack, true);
    CHECK(!look.wide.isEmpty() && look.items.isEmpty() && QImage::fromData(look.wide).size() == QSize(56, 32));
    pack = check({{textures + "gui/container/inventory.png", tile(256, 256, 1)}, {textures + "gui/widgets.png", tile(256, 256, 2)}});
    CHECK(pack.kind.words == "Interface" && QImage::fromData(PackReader::look(pack, true).wide).size() == QSize(176, 166));
    CHECK(check({{textures + "font/ascii.png", tile(128, 128, 1)}}).kind.words == "Font");
    pack = check({{"assets/minecraft/sounds/random/bow.ogg", "x"}, {"assets/minecraft/sounds.json", "{}"}});
    look = PackReader::look(pack, true);
    CHECK(pack.kind.words == "Sounds" && look.items.isEmpty() && look.blocks.isEmpty() && look.wide.isEmpty());
    CHECK(check({{textures + "item/totem_of_undying.png", tile(16, 16, 1)}}, "46").kind.words == "Totem of undying");
    CHECK(check({{textures + "entity/zombie/zombie.png", tile(64, 64, 1)}}).kind.words == "Mobs");
    CHECK(check({{"assets/minecraft/optifine/ctm/glass/0.png", tile(16, 16, 1)}}, "46").kind.words == "Connected textures");

    // Nothing in it, and pictures that show nothing.
    CHECK(check({{"assets/a", "x"}}).kind.words.isEmpty());
    QImage squares(16, 16, QImage::Format_ARGB32);
    for (int i = 0; i < 256; ++i)
        squares.setPixelColor(i % 16, i / 16, (i % 16 < 8) == (i / 16 < 8) ? QColor(Qt::black) : QColor(248, 0, 248));
    QByteArray missing;
    QBuffer buffer(&missing);
    squares.save(&buffer, "png");
    pack = check({{textures + "items/diamond_sword.png", missing}, {textures + "items/bow_standby.png", tile(1, 1, 0)}, {textures + "items/apple.png", "cut off"}});
    CHECK(PackReader::look(pack, true).items.isEmpty());

    // The file was replaced after it was read: nothing wrong is shown.
    pack = check(skyblock);
    save(pack.path, zip({{"pack.mcmeta", meta("1")}, {"assets/minecraft/other", QByteArray(60000, 'x')}}));
    CHECK(PackReader::look(pack, true).items.isEmpty());
}

static void testReader(const QString& dir) {
    const Item asset{"assets/minecraft/a.png", "x"};
    auto check = [&](const char* name, const QByteArray& bytes) {
        const QString path = dir + "/read/" + name + ".zip";
        save(path, bytes);
        return reading(path);
    };
    PackInfo pack = check("good", zip({asset, {"pack.mcmeta", meta("1"), true}, {"pack.png", png(256), true}}, "a comment"));
    CHECK(pack.state == PackInfo::State::Ready && pack.listed && pack.fits(1) && pack.description == "Hi");
    CHECK(QImage::fromData(pack.icon).size() == QSize(36, 36));
    const QByteArray identity = pack.identity;
    pack = check("copy", zip({asset, {"pack.mcmeta", meta("1"), true}, {"pack.png", png(256), true}}, "a comment"));
    CHECK(!identity.isEmpty() && pack.identity == identity);
    pack = check("small icon", zip({asset, {"pack.mcmeta", meta("1")}, {"pack.png", png(16)}}));
    CHECK(QImage::fromData(pack.icon).size() == QSize(16, 16) && pack.identity != identity);
    pack = check("front", "junk before the zip" + zip({asset, {"pack.mcmeta", meta("1")}}));
    CHECK(pack.state == PackInfo::State::Damaged || pack.state == PackInfo::State::Ready);
    pack = check("range", zip({asset, {"pack.mcmeta", meta("15", ",\"supported_formats\":{\"min_inclusive\":1,\"max_inclusive\":34}")}}));
    CHECK(pack.minFormat == 1 && pack.maxFormat == 34 && pack.fits(1) && pack.format == 15);
    pack = check("new", zip({asset, {"pack.mcmeta", "{\"pack\":{\"min_format\":[69,0],\"max_format\":75,\"description\":{\"text\":\"A\",\"extra\":[\"B\"]}}}"}}));
    CHECK(pack.state == PackInfo::State::Ready && pack.minFormat == 69 && pack.maxFormat == 75 && !pack.listed && pack.description == "AB");
    pack = check("lenient", zip({asset, {"pack.mcmeta", "\xEF\xBB\xBF{\"pack\":{\"pack_format\":1, \"description\":\"two\nlines \\u00a7a\",}}"}}));
    CHECK(pack.state == PackInfo::State::Ready && pack.format == 1 && pack.description == QStringLiteral("two lines \u00a7a"));
    pack = check("broken meta", zip({asset, {"pack.mcmeta", "nope"}}));
    CHECK(pack.state == PackInfo::State::Damaged && !pack.listed);
    CHECK(check("data pack", zip({{"data/x", "x"}, {"pack.mcmeta", meta("15")}})).state == PackInfo::State::NotAPack);
    CHECK(check("other zip", zip({{"readme.txt", "x"}})).state == PackInfo::State::NotAPack);
    CHECK(check("empty", {}).state == PackInfo::State::NotAPack);
    CHECK(check("text", QByteArray(200000, 'P')).state == PackInfo::State::NotAPack);
    const QByteArray good = zip({asset, {"pack.mcmeta", meta("1"), true}, {"pack.png", png(256), true}});
    CHECK(check("cut", good.left(good.size() / 2)).state == PackInfo::State::NotAPack);
    // A meta file that claims 3 GB, one that unpacks to more than it claims, and an icon bomb.
    CHECK(check("liar", zip({asset, {"pack.mcmeta", meta("1"), true, 3000000000u}})).state == PackInfo::State::Damaged);
    CHECK(check("overflow", zip({asset, {"pack.mcmeta", QByteArray(500000, ' ') + meta("1"), true, 40}})).state == PackInfo::State::Damaged);
    QByteArray huge = png(64);
    qToBigEndian<quint32>(60000, huge.data() + 16);
    qToBigEndian<quint32>(60000, huge.data() + 20);
    pack = check("icon bomb", zip({asset, {"pack.mcmeta", meta("1")}, {"pack.png", huge}}));
    CHECK(pack.state == PackInfo::State::Ready && pack.icon.isEmpty());
    // Every byte flipped in turn: any answer is fine, a crash or a hang is not.
    for (int i = 0; i < good.size(); ++i) {
        QByteArray bad = good;
        bad[i] = char(bad[i] ^ 0xFF);
        check("flip", bad);
    }
    save(dir + "/read/Folder/pack.mcmeta", meta("2"));
    save(dir + "/read/Folder/assets/a", "x");
    pack = reading(dir + "/read/Folder");
    CHECK(pack.folder && pack.state == PackInfo::State::Ready && pack.format == 2);
}

static void testSelection(const QString& dir) {
    const QString game = dir + "/game";
    const QByteArray before = "invertYMouse:false\r\nresourcePacks:[\"a.zip\"]\r\nincompatibleResourcePacks:[]\r\nlastServer:play.example\r\nx:\xA7y\r\n";
    const QByteArray lunar = "{\"ao\":\"2\",\"incompatibleResourcePacks\":\"[]\",\"lastServer\":\"play.example\",\"n\":{\"resourcePacks\":\"no\"},"
                             "\"resourcePacks\":\"[\\\"\xA7" "bold\\\"]\",\"maxFPS\":1000,\"odd\":\"\xA7\"}";
    save(game + "/options.txt", before);
    save(game + "/optionsLC.txt", lunar);
    PackSelection::Choice choice = PackSelection::read(game);
    CHECK(choice.made && choice.packs == QStringList{"a.zip"});
    CHECK(PackSelection::write(game, choice));
    CHECK(load(game + "/options.txt") == before);
    choice.packs = QStringList{"low.zip", QStringLiteral("\u00a7bTop's \"\\ \u2605.zip")};
    choice.incompatible = QStringList{"low.zip"};
    CHECK(PackSelection::write(game, choice));
    const QByteArray list = "[\"low.zip\",\"\\u00a7bTop's \\\"\\\\ \\u2605.zip\"]";
    CHECK(load(game + "/options.txt") == "invertYMouse:false\r\nresourcePacks:" + list
          + "\r\nincompatibleResourcePacks:[\"low.zip\"]\r\nlastServer:play.example\r\nx:\xA7y\r\n");
    CHECK(load(game + "/optionsLC.txt") == "{\"ao\":\"2\",\"incompatibleResourcePacks\":\"[\\\"low.zip\\\"]\",\"lastServer\":\"play.example\","
          "\"n\":{\"resourcePacks\":\"no\"},\"resourcePacks\":\"[\\\"low.zip\\\",\\\"\\\\u00a7bTop's \\\\\\\"\\\\\\\\ \\\\u2605.zip\\\"]\","
          "\"maxFPS\":1000,\"odd\":\"\xA7\"}");
    CHECK(PackSelection::read(game).packs == choice.packs);
    save(game + "/options.txt", "a:1\nresourcePacks:[\"\xA7" "b.zip\"]\n");
#ifdef Q_OS_WIN
    if (GetACP() == 1252) CHECK(PackSelection::read(game).packs == QStringList{QStringLiteral("\u00a7b.zip")});
#endif

    // Adding a pack from elsewhere leaves the original alone and never overwrites.
    const QByteArray bytes = zip({{"assets/a", "x"}, {"pack.mcmeta", meta("1")}});
    save(dir + "/other/Mine.ZIP", bytes);
    CHECK(PackSelection::install(reading(dir + "/other/Mine.ZIP"), game) == "Mine.zip");
    CHECK(PackSelection::install(reading(dir + "/other/Mine.ZIP"), game) == "Mine (2).zip");
    CHECK(load(game + "/resourcepacks/Mine.zip") == bytes && load(dir + "/other/Mine.ZIP") == bytes);
    CHECK(PackSelection::install(reading(game + "/resourcepacks/Mine.zip"), game) == "Mine.zip");
    QFile::remove(game + "/resourcepacks/Mine.zip");
    CHECK(load(dir + "/other/Mine.ZIP") == bytes);
    save(dir + "/other/Dir/pack.mcmeta", meta("1"));
    save(dir + "/other/Dir/assets/minecraft/b", "y");
    CHECK(PackSelection::install(reading(dir + "/other/Dir"), game) == "Dir");
    CHECK(load(game + "/resourcepacks/Dir/assets/minecraft/b") == "y" && QFile::exists(dir + "/other/Dir/assets/minecraft/b"));
    CHECK(QDir(game + "/resourcepacks").entryList(QDir::AllEntries | QDir::Hidden | QDir::NoDotAndDotDot).size() == 2);
    PackInfo missing;
    missing.path = dir + "/other/gone.zip";
    CHECK(PackSelection::install(missing, game).isEmpty());

    // First start.
    const QString fresh = dir + "/fresh", own = QStringLiteral("!  \u00a7bATW's Pack [16x].zip");
    PackSelection::applyDefault(fresh);
    CHECK(!QFile::exists(fresh + "/options.txt"));
    save(fresh + "/resourcepacks/" + own, bytes);
    save(fresh + "/resourcepacks/Another.zip", bytes);
    PackSelection::applyDefault(fresh);
    CHECK(PackSelection::read(fresh).packs == QStringList{own});
    save(fresh + "/options.txt", "a:1\nresourcePacks:[]\n");
    PackSelection::applyDefault(fresh);
    CHECK(load(fresh + "/options.txt") == "a:1\nresourcePacks:[]\n");
    CHECK(!PackSelection::gameRunning(dir));
}

// macOS asks about these folders, so nothing looks into them by itself there. ATW_TEST_GUARDED makes the other systems do the same.
static void testGuarded(const QString& dir) {
    const QString home = dir + "/player", game = dir + "/player/Downloads/ATW/game";
    qputenv("ATW_TEST_HOME", home.toUtf8());
    const PackPlaces::Home at = PackPlaces::home();
    const QByteArray bytes = zip({{"pack.mcmeta", meta("1")}});
    save(at.minecraft + "/resourcepacks/Mine.zip", bytes);
    save(home + "/Downloads/Loaded.zip", bytes);
    save(home + "/Desktop/MultiMC/instances/One/resourcepacks/A.zip", bytes);
    save(home + "/Documents/curseforge/minecraft/Instances/Two/resourcepacks/B.zip", bytes);
    save(home + "/Downloads/PrismLauncher/instances/Three/resourcepacks/C.zip", bytes);
    save(home + "/Downloadsother/resourcepacks/D.zip", bytes);
    save(game + "/resourcepacks/Ours.zip", bytes);
    save(at.minecraft + "/launcher_profiles.json", "{\"profiles\":{\"a\":{\"gameDir\":\"" + home.toUtf8() + "/Documents\"},\"b\":{\"gameDir\":\"" + home.toUtf8() + "/Downloadsother\"}}}");
    QDir().mkpath(home + "/Documents/resourcepacks");
    const auto inside = [&]() {
        QStringList found;
        for (const PackPlace& place : PackPlaces::all(game))
            if (!place.folder.startsWith(game) && (place.folder + '/').contains(QRegularExpression("/player/(Downloads|Documents|Desktop)/")))
                found << place.folder;
        return found.size();
    };
#ifndef Q_OS_MACOS
    CHECK(inside() == 5 && !PackPlaces::guarded(home + "/Downloads", at));
#endif
    qputenv("ATW_TEST_GUARDED", "1");
    CHECK(inside() == 0);
    CHECK(PackPlaces::guarded(home + "/Downloads", at) && PackPlaces::guarded(home + "/downloads/x/y", at) && PackPlaces::guarded("/Volumes/USB/packs", at));
    CHECK(!PackPlaces::guarded(home + "/Downloadsother", at) && !PackPlaces::guarded(at.minecraft, at) && !PackPlaces::guarded(home + "/.lunarclient", at));
    QStringList all;
    for (const PackPlace& place : PackPlaces::all(game)) all << place.folder;
    // Our own folder counts wherever the player put it.
    CHECK(all.size() == 3 && all.first() == game + "/resourcepacks" && all.contains(home + "/Downloadsother/resourcepacks"));
#ifndef Q_OS_WIN
    CHECK(QFile::link(home + "/Documents", home + "/link") && PackPlaces::guarded(home + "/link/resourcepacks", at));
#endif
    qunsetenv("ATW_TEST_GUARDED");
    qunsetenv("ATW_TEST_HOME");

    // What the player chose or dropped may lie anywhere.
    PackInfo pack;
    QString error;
    const QString mine = dir + "/chosen";
    CHECK(PackSelection::installFile(home + "/Downloads/Loaded.zip", mine, 36, pack, &error) == "Loaded.zip" && pack.listed && load(mine + "/resourcepacks/Loaded.zip") == bytes);
    save(dir + "/Holiday.zip", zip({{"photo.png", "x"}}));
    CHECK(PackSelection::installFile(dir + "/Holiday.zip", mine, 36, pack, &error).isEmpty() && error == "Holiday.zip is not a resource pack.");
    CHECK(PackSelection::installFile(dir + "/gone.zip", mine, 36, pack, &error).isEmpty() && QDir(mine + "/resourcepacks").entryList(QDir::Files).size() == 1);
}

static void testCatalog() {
    PackCatalog catalog;
    FoundPack a, b;
    a.info.path = "x/a.zip"; a.info.identity = "1"; a.rank = 5;
    b = a; b.info.path = "game/a.zip"; b.rank = 0;
    catalog.add(a);
    catalog.add(b);
    CHECK(catalog.entries().size() == 1 && catalog.entries()[0].pack.info.path == "game/a.zip");
    CHECK(catalog.entries()[0].otherPaths == QStringList{"x/a.zip"});
    PackCatalog again;
    again.add(a);
    CHECK(!again.sameAs(catalog));
    again.add(b);
    CHECK(again.sameAs(catalog));
}

// What was found in a pack comes back from the cache as it was.
static void testCache(QGuiApplication& app, const QString& dir) {
    qputenv("ATW_TEST_HOME", QFile::encodeName(dir + "/home"));
    save(dir + "/cached/resourcepacks/sky.zip", zip({{"pack.mcmeta", meta("1")}, {"assets/minecraft/mcpatcher/sky/world0/a.png", tile(96, 64, 1)}}));
    QVector<PackInfo> seen;
    for (int round = 0; round < 2; ++round) {
        PackScanner scanner;
        scanner.start(dir + "/cached", dir + "/packs.bin", 36, &app, [&](const QVector<FoundPack>& packs) {
            for (const FoundPack& pack : packs)
                if (pack.info.path.contains("/cached/"))
                    seen << pack.info;
        }, [&]() { app.quit(); });
        app.exec();
    }
    CHECK(seen.size() == 2);
    if (seen.size() != 2) return;
    CHECK(seen[1].kind.words == "Sky" && seen[1].kind.pictures.size() == seen[0].kind.pictures.size());
    CHECK(PackReader::look(seen[1], true).wide == PackReader::look(seen[0], true).wide && !PackReader::look(seen[1], true).wide.isEmpty());
}

static double peakMb() {
#ifdef Q_OS_WIN
    PROCESS_MEMORY_COUNTERS counters{};
    GetProcessMemoryInfo(GetCurrentProcess(), &counters, sizeof(counters));
    return counters.PeakWorkingSetSize / 1048576.0;
#else
    return 0;
#endif
}

static int scan(QGuiApplication& app, const QString& game, const QString& cache) {
    QTextStream out(stdout);
    const double start = peakMb();
    PackScanner scanner;
    PackCatalog catalog;
    QElapsedTimer timer;
    qint64 first = -1;
    int found = 0;
    QMap<QString, int> places, versions;
    timer.start();
    scanner.start(game, cache, 36, &app, [&](const QVector<FoundPack>& packs) {
        if (first < 0) first = timer.elapsed();
        found += packs.size();
        for (const FoundPack& pack : packs) catalog.add(pack);
    }, [&]() { app.quit(); });
    const qint64 returned = timer.elapsed();
    app.exec();
    const qint64 total = timer.elapsed();
    int damaged = 0, noIcon = 0;
    for (const PackCatalog::Entry& entry : catalog.entries()) {
        ++places[entry.pack.place];
        ++versions[PackVersion::describe(entry.pack.info.minFormat, entry.pack.info.maxFormat)];
        damaged += entry.pack.info.state == PackInfo::State::Damaged;
        noIcon += entry.pack.info.icon.isEmpty();
    }
    out << "start() " << returned << " ms, first rows " << first << " ms, all " << total << " ms; packs " << found
        << ", rows " << catalog.entries().size() << ", damaged " << damaged << ", without icon " << noIcon
        << "; peak memory " << start << " -> " << peakMb() << " MB; cache " << QFileInfo(cache).size() / 1024 << " KB" << Qt::endl;
    for (const auto* map : {&places, &versions}) {
        for (auto it = map->begin(); it != map->end(); ++it) out << "  " << (it.key().isEmpty() ? "unknown" : it.key()) << ": " << it.value();
        out << Qt::endl;
    }
    return 0;
}

// Every pack of this computer on one picture, in the order of its lines. Names stay out of both.
static int kinds(QGuiApplication& app, const QString& game, const QString& target) {
    QTextStream out(stdout);
    PackScanner scanner;
    PackCatalog catalog;
    scanner.start(game, target + "/packs.bin", 72, &app, [&](const QVector<FoundPack>& packs) {
        for (const FoundPack& pack : packs) catalog.add(pack);
    }, [&]() { app.quit(); });
    app.exec();
    int number = 0;
    for (const PackCatalog::Entry& entry : catalog.entries()) {
        PackInfo pack = entry.pack.info;
        QElapsedTimer timer;
        timer.start();
        PackReader::read(pack, 72);
        const double read = timer.nsecsElapsed() / 1e6;
        timer.restart();
        const PackLook look = PackReader::look(pack, false);
        const double shown = timer.nsecsElapsed() / 1e6;
        QImage picture(1020, 573, QImage::Format_ARGB32);
        picture.fill(0xFF303036);
        QPainter painter(&picture);
        int at = 0;
        if (!look.wide.isEmpty()) {
            const QImage wide = QImage::fromData(look.wide);
            painter.drawImage(QPoint(0, 0), wide.scaled(picture.size(), Qt::KeepAspectRatio));
        }
        for (const QVector<QByteArray>* list : {&look.items, &look.blocks})
            for (const QByteArray& png : *list) {
                painter.drawImage(QRect(at % 6 * 170 + 20, at / 6 * 140 + 6, 128, 128), QImage::fromData(png));
                ++at;
            }
        painter.end();
        picture.save(target + QStringLiteral("/%1.png").arg(number, 3, 10, QLatin1Char('0')));
        out << number++ << ": " << (pack.folder ? "folder " : "") << pack.size / 1024 << " KB, read " << QString::number(read, 'f', 1) << " ms, look " << QString::number(shown, 'f', 1) << " ms; "
            << look.items.size() << " items, " << look.blocks.size() << " blocks" << (look.wide.isEmpty() ? "" : ", wide") << "; \"" << pack.kind.words << "\"" << (pack.kind.overlay ? " overlay" : "") << Qt::endl;
    }
    return 0;
}

static FoundPack found(const QString& path, int format, const QByteArray& identity, const QString& place, int rank) {
    FoundPack pack;
    pack.info.path = path;
    pack.info.state = PackInfo::State::Ready;
    pack.info.format = pack.info.minFormat = pack.info.maxFormat = format;
    pack.info.listed = true;
    pack.info.identity = identity;
    pack.place = place;
    pack.rank = rank;
    return pack;
}

// The rows the launcher and the game both show.
static void testBook() {
    const QChar code(0xA7);
    const QVector<PackSpan> spans = PackText::spans(QString("a?l?bb?rc?0d").replace(QChar('?'), code));
    CHECK(spans.size() == 4);
    if (spans.size() != 4) return;
    CHECK(spans[0].color == -1 && spans[1].text == "b" && spans[1].color == 0x55FFFF);
    CHECK(spans[2].color == -1 && spans[3].color > 0x404040);      // black is lifted to stay readable
    CHECK(PackText::spans(QString("%1lx%1").arg(code)).size() == 1);

    PackBook book;
    book.gameDir = "C:/game";
    book.scanned = true;
    book.catalog.add(found("D:/downloads/Pack 10.zip", 1, "a", "Downloads", 1));
    book.catalog.add(found("D:/downloads/pack 2.zip", 1, "b", "Downloads", 1));
    book.catalog.add(found("C:/game/resourcepacks/Mine.zip", 1, "c", "ATW Client", 0));
    book.catalog.add(found("D:/downloads/New.zip", 46, "d", "Downloads", 1));
    book.choice.packs = QStringList{"Gone.zip", "Mine.zip"};
    QStringList seen;
    for (const PackRow& row : book.rows({})) seen << (row.kind == PackRow::Kind::Header ? "#" : "") + row.text;
    CHECK(seen == QStringList({"#In use, top pack wins", "Mine", "Gone", "#For 1.8.9", "pack 2", "Pack 10", "#For other versions", "New"}));
    const QVector<PackRow> rows = book.rows({});
    CHECK(rows[1].first && !rows[1].last && rows[1].active && rows[1].key() == "Mine.zip");
    CHECK(rows[2].last && rows[2].version == "File is missing");
    CHECK(book.rows("PACK 2").size() == 5 && book.searchHint() == "Search 4 packs");
    CHECK(book.rows("nothing like it").last().kind == PackRow::Kind::Hint);
    PackBook few;
    few.scanned = true;
    CHECK(few.searchHint() == "Search");
    few.catalog.add(found("C:/game/resourcepacks/Mine.zip", 1, "c", "ATW Client", 0));
    CHECK(few.searchHint() == "Search 1 pack");

    PackSelection::Choice& choice = book.choice;
    PackBook::use(choice, "New.zip", false);
    CHECK(choice.packs.last() == "New.zip" && choice.incompatible == QStringList("New.zip"));
    PackBook::move(choice, "New.zip", 1);       // already on top
    PackBook::move(choice, "New.zip", -1);
    CHECK(choice.packs == QStringList({"Gone.zip", "New.zip", "Mine.zip"}));
    PackBook::remove(choice, "New.zip");
    CHECK(choice.packs == QStringList({"Gone.zip", "Mine.zip"}) && choice.incompatible.isEmpty());
    // An overlay stays on top of what is chosen after it, and says so where it can do nothing.
    FoundPack overlay = found("C:/game/resourcepacks/Over.zip", 1, "e", "ATW Client", 0);
    overlay.info.kind.overlay = true;
    overlay.info.kind.words = "Skyblock items";
    book.catalog.add(overlay);
    const auto note = [&]() { for (const PackRow& row : book.rows({})) if (row.text == "Over") return row.note; return QString("no row"); };
    choice.packs.clear();
    book.use(overlay.info, "Over.zip", choice);
    CHECK(note() == "Works on top of another pack" && book.rows({})[1].what == "Skyblock items");
    book.use(found("", 1, "c", "", 0).info, "Mine.zip", choice);
    CHECK(choice.packs == QStringList({"Mine.zip", "Over.zip"}) && note() == "ATW Client");
    PackBook::move(choice, "Over.zip", -1);
    CHECK(note() == "Works on top of another pack");
    book.use(overlay.info, "Over.zip", choice);
    CHECK(choice.packs == QStringList({"Mine.zip", "Over.zip"}));
    PackBook::use(choice, "Gone.zip", true);
    CHECK(choice.packs.last() == "Gone.zip");
    choice.packs = QStringList{"Gone.zip", "Mine.zip"};
    book.addInstalled(found("D:/downloads/pack 2.zip", 1, "b", "", 1).info, "pack 2.zip");
    int copies = 0;
    for (const PackRow& row : book.rows({})) if (row.text == "pack 2") { ++copies; CHECK(row.installedName == "pack 2.zip"); }
    CHECK(copies == 1);
}

int main(int argc, char** argv) {
    qputenv("QT_QPA_PLATFORM", "minimal");
    QGuiApplication app(argc, argv);
    const QStringList args = app.arguments();
    if (args.size() == 4 && args[1] == "--scan")
        return scan(app, args[2], args[3]);
    if (args.size() == 4 && args[1] == "--kinds")
        return kinds(app, args[2], args[3]);
    if (args.size() != 2) return 2;
    QTemporaryDir scratch(QDir(args[1]).filePath("packs-test-XXXXXX"));
    if (!scratch.isValid()) return 3;
    testVersions();
    testReader(scratch.path());
    testLook(scratch.path());
    testKinds(scratch.path());
    testCache(app, scratch.path());
    testSelection(scratch.path());
    testGuarded(scratch.path());
    testCatalog();
    testBook();
    QTextStream(stdout) << (failures ? "FAILED" : "OK") << Qt::endl;
    return failures ? 1 : 0;
}
