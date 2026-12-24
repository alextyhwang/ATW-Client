// Standalone test of src/core/packs. Build with the repository's QtGui/zlib toolchain
// and the .cpp files in that folder except packservice.cpp.
//   packs_test SCRATCH            checks in a new folder under SCRATCH
//   packs_test --scan GAME CACHE  times a scan of this computer; prints counts only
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

static void testLook(const QString& dir) {
    const QByteArray textures = "assets/minecraft/textures/";
    const QList<Item> files{{"pack.mcmeta", meta("1")}, {"pack.png", png(512), true}, {textures + "items/diamond_sword.png", strip(32, 32), true},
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
    CHECK(spans[0].color == -1 && spans[1].text == "b" && spans[1].color == 0x55FFFF && !spans[1].bold);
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

    PackSelection::Choice& choice = book.choice;
    PackBook::use(choice, "New.zip", false);
    CHECK(choice.packs.last() == "New.zip" && choice.incompatible == QStringList("New.zip"));
    PackBook::move(choice, "New.zip", 1);       // already on top
    PackBook::move(choice, "New.zip", -1);
    CHECK(choice.packs == QStringList({"Gone.zip", "New.zip", "Mine.zip"}));
    PackBook::remove(choice, "New.zip");
    CHECK(choice.packs == QStringList({"Gone.zip", "Mine.zip"}) && choice.incompatible.isEmpty());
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
    if (args.size() != 2) return 2;
    QTemporaryDir scratch(QDir(args[1]).filePath("packs-test-XXXXXX"));
    if (!scratch.isValid()) return 3;
    testVersions();
    testReader(scratch.path());
    testLook(scratch.path());
    testSelection(scratch.path());
    testCatalog();
    testBook();
    QTextStream(stdout) << (failures ? "FAILED" : "OK") << Qt::endl;
    return failures ? 1 : 0;
}
