// Standalone test of downloading, sharing and removing Minecraft versions: src/core/versions, against a server of its own
// on this computer and made-up files. It plays Java itself (see playJava). On Windows and Linux.
// Build with moc's output for the four classes and the QtNetwork/zlib toolchain:
//   for f in versionstore versioninstaller downloads; do moc src/core/versions/$f.h -o moc_$f.cpp; done
//   g++ -std=c++17 -Isrc scripts/tests/versionstore_test.cpp moc_*.cpp src/core/versions/{versionstore,versioninstaller,versionfiles,downloads,gameversions}.cpp
//       src/core/mods/gamemods.cpp src/util/jarentry.cpp src/util/javahost.cpp -lQt6Network -lQt6Core -lz
//   versionstore_test res/minecraft.ico [install|line|resume|norange|hash|offline|crash|open|list|small]
#include "core/versions/gameversions.h"
#include "core/versions/versionfiles.h"
#include "core/versions/versionstore.h"
#include "util/fs.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDir>
#include <QDirIterator>
#include <QElapsedTimer>
#include <QEventLoop>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QPointer>
#include <QProcess>
#include <QTcpServer>
#include <QTcpSocket>
#include <QTemporaryDir>
#include <QTextStream>
#include <QTimer>

#include <functional>

#ifdef Q_OS_WIN
#include <windows.h>
static const char* const kJava = "java.exe";
static const char* const kGame = "javaw.exe";       // what the game's own program is made from
static const char* const kOurs = "ATW Client.exe";
#else
static const char* const kJava = "java";
static const char* const kGame = "java";
#ifdef Q_OS_MACOS
static const char* const kOurs = "../ATW Client.app/Contents/MacOS/java";
#else
static const char* const kOurs = "java";
#endif
#endif

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)
#define SAME(is, wanted) \
    do { const auto a = (is); const auto b = (wanted); if (!(a == b)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #is " is " << a << ", not " << b << Qt::endl; } } while (0)

static QString root;
// The package is a folder of the test's own.
QString FS::getPackageRoot() { return root; }
QString FS::combinePaths(const QString& a, const QString& b) { return QDir::cleanPath(a + '/' + b); }
QString FS::combinePaths(const QString& a, const QString& b, const QString& c) { return combinePaths(combinePaths(a, b), c); }
QString FS::combinePaths(const QString& a, const QString& b, const QString& c, const QString& d) { return combinePaths(combinePaths(a, b, c), d); }
QString FS::getMinecraftDirectory() { return root + "/data/home"; }

static QByteArray get(const QString& path) { QFile f(path); return f.open(QIODevice::ReadOnly) ? f.readAll() : QByteArray("(none)"); }
static void put(const QString& path, const QByteArray& data) { QDir().mkpath(QFileInfo(path).path()); QFile f(path); f.open(QIODevice::WriteOnly); f.write(data); }
static const QByteArray kSpeed = "a speed mod";
static QByteArray sha512(const QByteArray& data) { return QCryptographicHash::hash(data, QCryptographicHash::Sha512).toHex(); }
static QByteArray sha1(const QByteArray& data) { return QCryptographicHash::hash(data, QCryptographicHash::Sha1).toHex(); }

// What com.atw.start.Setup does, as far as a test can see it.
static int playJava(const QStringList& args) {
    for (const QByteArray& line : get(args.last()).trimmed().split('\n')) {
        const QStringList job = QString::fromUtf8(line).split('\t');
        if (job[0] == "unpack") {
            for (int i = 3; i < job.size(); ++i) {
                const QByteArray content = get(job[i]);
                put(job[1] + "/from" + QString::number(i - 3), content + " strip" + job[2].toUtf8());
                if (content.startsWith("java")) {
                    QDir().mkpath(job[1] + "/bin");
                    QFile::copy(args.first(), job[1] + "/bin/" + kGame);
                }
            }
        } else if (job[0] == "page") {
            put(job[1] + "/index.html", "ours first");
        } else if (job[0] == "brand" || job[0] == "copy") {
            put(job[2], get(job[1]) + (job[0] == "brand" ? "+brand" : ""));
        } else if (job[0] == "patch") {
            for (const QString& name : QDir(job[1]).entryList({"p*"}, QDir::Files))
                put(job[1] + '/' + name, get(job[1] + '/' + name) + "+patch");
        }
    }
    return 0;
}

// Files by their hash. Speaks just enough HTTP.
class Shop : public QTcpServer {
public:
    QHash<QByteArray, QByteArray> files;
    QHash<QByteArray, int> asked;
    QByteArray bad, gone;
    bool ranges = true, down = false;
    qint64 stopAfter = -1;      // of each answer
    qint64 sent = 0;
    int partly = 0;

    QByteArray add(const QByteArray& data) { const QByteArray hash = sha1(data); files[hash] = data; return hash; }

protected:
    void incomingConnection(qintptr handle) override {
        auto* socket = new QTcpSocket(this);
        socket->setSocketDescriptor(handle);
        if (down)
            return socket->abort();
        connect(socket, &QTcpSocket::readyRead, this, [this, socket]() {
            const QByteArray all = socket->property("in").toByteArray() + socket->readAll();
            socket->setProperty("in", all);
            if (!all.contains("\r\n\r\n"))
                return;
            const QByteArray name = all.mid(5, all.indexOf(' ', 5) - 5), lower = all.toLower();
            ++asked[name];
            QByteArray data = files.value(name), head = "HTTP/1.1 200 OK\r\n";
            if (!files.contains(name) || name == gone) {
                socket->write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
                return socket->disconnectFromHost();
            }
            if (name == bad)
                data[0] = data[0] ^ 1;
            const int range = int(lower.indexOf("range: bytes="));
            if (range > 0 && ranges) {
                const int start = lower.mid(range + 13, lower.indexOf('-', range) - range - 13).toInt();
                head = "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes " + QByteArray::number(start) + '-' + QByteArray::number(data.size() - 1) + '/' + QByteArray::number(data.size()) + "\r\n";
                data = data.mid(start);
                ++partly;
            }
            head += "Content-Length: " + QByteArray::number(data.size()) + "\r\nConnection: close\r\n\r\n";
            const bool cut = stopAfter >= 0 && data.size() > stopAfter;
            sent += cut ? stopAfter : data.size();
            socket->write(head + (cut ? data.left(int(stopAfter)) : data));
            // The rest never comes.
            if (!cut)
                socket->disconnectFromHost();
        });
        connect(socket, &QTcpSocket::disconnected, socket, &QObject::deleteLater);
    }
};

// Two versions: "2.0" and "3.0". They share the jars, the menu page, one file and one sound.
struct World {
    Shop shop;
    QByteArray big = QByteArray(5 * 1024 * 1024, 'b') + "own of 2.0", classic = "a sound 1.8.9 has too", shared = "a sound both have", jar = "patched jar", name = "named jar";
    QJsonArray files, folders;

    int file(const QString& to, const QByteArray& data, const QString& same = {}) {
        QJsonArray row{to, QString::fromLatin1(shop.add(data)), data.size(), "https://example.invalid/never"};
        if (!same.isEmpty())
            row << same;
        files << row;
        return int(files.size()) - 1;
    }

    static QString object(const QByteArray& data, int lists) {
        return QString::fromLatin1(sha1(data)) + ' ' + QString::number(data.size()) + ' ' + QString::number(lists, 16);
    }

    void write() {
        QFile::remove(root + "/versions/files.json");
        files = {};
        const int setup = file("data/lunar/atw-store/ATW-start.jar", "setup"), common = file("data/lunar/offline/multiver/common.jar", "common");
        const int two = file("data/lunar/offline/multiver/two.jar", big), three = file("data/lunar/offline/multiver/three.jar", "own of 3.0");
        const int kept = file("data/home/lib/kept.jar", "library of 1.8.9"), copied = file("data/lunar/textures/t.png", "same picture", "data/home/t.png");
        const int first = file("", jar), second = file("", name), archive = file("", "archive"), page = file("", "page"), script = file("", "atw.js"), java = file("", "java archive");
        const int pack = file("data/games/2.0/resourcepacks/A pack.zip", "pack"), empty = file("data/lunar/empty.txt", "");
        folders = {QJsonObject{{"to", "data/lunar/ui-atw/page"}, {"unpack", QJsonArray{page}}, {"strip", 0}, {"with", QJsonArray{QJsonArray{"in/atw.js", script}}}, {"page", true}, {"key", "k1"}},
                   QJsonObject{{"to", "runtime/java-9"}, {"unpack", QJsonArray{java}}, {"strip", 1}, {"with", QJsonArray()}, {"java", true}, {"key", "k2"}},
                   QJsonObject{{"to", "data/lunar/offline/multiver/natives/n"}, {"unpack", QJsonArray{archive}}, {"strip", 0}, {"with", QJsonArray()}, {"key", "k3"}}};
        const QByteArray madeJar = jar + "+brand+patch", madeName = name + "+brand";
        const QJsonArray jars{QJsonObject{{"to", "data/lunar/offline/multiver/p.jar"}, {"file", first}, {"brand", true}, {"patch", true}, {"made", QString::fromLatin1(sha1(madeJar))}, {"size", madeJar.size()}},
                              QJsonObject{{"to", "data/lunar/offline/multiver/named.jar"}, {"file", second}, {"brand", true}, {"patch", false}, {"made", QString::fromLatin1(sha1(madeName))}, {"size", madeName.size()}}};
        shop.add(classic);
        shop.add(shared);
        shop.files[sha512(kSpeed)] = kSpeed;
        shop.add("only 3.0 plays this");
        put(root + "/versions/files.json", QJsonDocument(QJsonObject{{"format", 1}, {"server", ""}, {"mirror", QString("http://127.0.0.1:%1/").arg(shop.serverPort())}, {"files", files}, {"folders", folders}, {"jars", jars},
            {"objects", QJsonArray{object(classic, 3), object(shared, 3), object("only 3.0 plays this", 2)}}, {"keep", QJsonArray{"data/home/lib/kept.jar"}},
            {"versions", QJsonArray{QJsonObject{{"id", "2.0"}, {"files", QJsonArray{setup, common, two, kept, copied, empty}}, {"folders", QJsonArray{0, 1, 2}}, {"jars", QJsonArray{0, 1}}, {"objects", 0}, {"pack", pack}},
                                    QJsonObject{{"id", "3.0"}, {"files", QJsonArray{setup, common, three, kept}}, {"folders", QJsonArray{0, 1}}, {"jars", QJsonArray{0, 1}}, {"objects", 1}}}}}).toJson());
    }

    // A package nobody has installed anything into.
    void fresh() {
        for (const char* folder : {"/data", "/runtime/java-9"})
            QDir(root + folder).removeRecursively();
        put(root + "/data/home/lib/kept.jar", "library of 1.8.9");
        put(root + "/data/home/t.png", "same picture");
        put(root + "/data/home/AppData/Roaming/.minecraft/lunarclient/assets/objects/" + sha1(classic).left(2) + '/' + sha1(classic), classic);
        shop.asked.clear();
        shop.bad.clear();
        shop.gone.clear();
        shop.ranges = true;
        shop.down = false;
        shop.stopAfter = -1;
        shop.sent = 0;
        shop.partly = 0;
        write();
    }
};

static QStringList tree(const QString& folder) {
    QStringList all;
    for (QDirIterator each(root + '/' + folder, QDir::Files, QDirIterator::Subdirectories); each.hasNext();)
        all << QDir(root).relativeFilePath(each.next());
    all.sort();
    return all;
}

// Runs until the versions are at rest. Returns what the store said to the player.
static QString settle(VersionStore& store, const QStringList& ids, const std::function<void()>& watch = {}) {
    QString why;
    QEventLoop loop;
    const auto quiet = [&]() {
        for (const QString& id : ids)
            if (store.state(id) == VersionStore::State::Loading || store.state(id) == VersionStore::State::Waiting)
                return false;
        return true;
    };
    const auto heard = QObject::connect(&store, &VersionStore::failed, &loop, [&](const QString&, const QString& words) { why = words; });
    QObject::connect(&store, &VersionStore::changed, &loop, [&]() {
        if (watch)
            watch();
        if (quiet())
            QTimer::singleShot(0, &loop, &QEventLoop::quit);
    });
    QTimer::singleShot(20000, &loop, [&]() { why = "took too long"; loop.quit(); });
    if (!quiet())
        loop.exec();
    QObject::disconnect(heard);
    return why;
}

static void pause(int ms) { QEventLoop loop; QTimer::singleShot(ms, &loop, &QEventLoop::quit); loop.exec(); }
static QString install(VersionStore& store, const QString& id) { store.install(id); return settle(store, {id}); }
static QString lunar(const char* name) { return root + "/data/lunar/" + name; }

using State = VersionStore::State;

static void installsAndShares(World& world) {
    world.fresh();
    VersionStore store;
    CHECK(store.state("1.8.9") == State::Ready && store.state("2.0") == State::Missing);
    pause(300);
    const qint64 alone = store.missingBytes("3.0");
    CHECK(store.missingBytes("2.0") > world.big.size() && alone > 0 && store.missingBytes("1.8.9") == 0);
    CHECK(!QFileInfo::exists(lunar("")));   // asking makes nothing

    SAME(install(store, "2.0"), QString());
    CHECK(store.state("2.0") == State::Ready && store.state("3.0") == State::Missing);
    CHECK(get(lunar("offline/multiver/two.jar")) == world.big && get(lunar("empty.txt")).isEmpty());
    SAME(get(lunar("offline/multiver/p.jar")), QByteArray("patched jar+brand+patch"));
    SAME(get(lunar("offline/multiver/named.jar")), QByteArray("named jar+brand"));
    SAME(get(lunar("ui-atw/page/index.html")) + get(lunar("ui-atw/page/in/atw.js")), QByteArray("ours firstatw.js"));
    SAME(get(root + "/runtime/java-9/from0"), QByteArray("java archive strip1"));
    CHECK(QFileInfo::exists(root + "/runtime/java-9/bin/" + kOurs) && !QFileInfo::exists(root + "/runtime/java-9/bin/.atw-game-host.tmp.exe"));
    SAME(get(root + "/data/games/2.0/resourcepacks/A pack.zip"), QByteArray("pack"));
    SAME(get(root + "/data/games/2.0/mods/speed.jar"), kSpeed);
    // What 1.8.9 has is not downloaded, and stays as it was.
    CHECK(!world.shop.asked.contains(sha1(world.classic)) && !world.shop.asked.contains(sha1("same picture")) && !world.shop.asked.contains(sha1("library of 1.8.9")));
    SAME(get(root + '/' + VersionFiles::Disk::object(sha1(world.classic))), world.classic);
    SAME(get(lunar("textures/t.png")) + get(root + "/data/home/t.png"), QByteArray("same picturesame picture"));
    SAME(tree("data/lunar/atw-store").join(' '), QString("data/lunar/atw-store/ATW-start.jar data/lunar/atw-store/have.txt data/lunar/atw-store/ready/2.0"));

    pause(300);
    SAME(store.missingBytes("2.0"), qint64(0));
    SAME(store.missingBytes("3.0"), qint64(QByteArray("own of 3.0").size() + QByteArray("only 3.0 plays this").size()));
    world.shop.asked.clear();
    SAME(install(store, "3.0"), QString());
    SAME(world.shop.asked.size(), 2);

    // Removing takes what only this one used.
    const QStringList home = tree("data/home");
    put(root + "/data/games/2.0/saves/world", "mine");
    store.remove("2.0");
    SAME(settle(store, {"2.0"}), QString());
    CHECK(store.state("2.0") == State::Missing && store.state("3.0") == State::Ready);
    CHECK(!QFileInfo::exists(lunar("offline/multiver/two.jar")) && !QFileInfo::exists(lunar("offline/multiver/natives/n")) && !QFileInfo::exists(lunar("textures")));
    CHECK(QFileInfo::exists(lunar("offline/multiver/three.jar")) && QFileInfo::exists(lunar("offline/multiver/p.jar")) && QFileInfo::exists(root + "/runtime/java-9"));
    CHECK(QFileInfo::exists(root + '/' + VersionFiles::Disk::object(sha1(world.shared))));
    SAME(get(root + "/data/games/2.0/saves/world") + get(root + "/data/games/2.0/resourcepacks/A pack.zip"), QByteArray("minepack"));
    store.remove("3.0");
    settle(store, {"3.0"});
    CHECK(!QFileInfo::exists(root + "/runtime/java-9") && !QFileInfo::exists(lunar("offline/multiver/p.jar")) && tree("data/lunar/shared").isEmpty());
    SAME(tree("data/home").join(' '), home.join(' '));
    // A pack the player took away after playing does not come back.
    QFile::remove(root + "/data/games/2.0/resourcepacks/A pack.zip");
    put(root + "/data/games/2.0/options.txt", "played");
    SAME(install(store, "2.0"), QString());
    CHECK(!QFileInfo::exists(root + "/data/games/2.0/resourcepacks/A pack.zip"));
}

static void waitsInLine(World& world) {
    world.fresh();
    VersionStore store;
    store.install("2.0");
    store.install("3.0");
    CHECK(store.state("2.0") == State::Loading && store.state("3.0") == State::Waiting);
    SAME(store.progress("3.0").words, QString("Waiting"));
    bool turned = true;
    QStringList words;
    QObject::connect(&store, &VersionStore::changed, &store, [&](const QString& id) {
        turned = turned && !(store.state("3.0") == State::Loading && store.state("2.0") != State::Ready);
        if (id == "2.0" && store.state(id) == State::Loading && !words.contains(store.progress(id).words))
            words << store.progress(id).words;
        const VersionStore::Progress now = store.progress(id);
        CHECK(now.done <= now.total && now.done >= 0);
    });
    SAME(settle(store, {"2.0", "3.0"}), QString());
    CHECK(turned && store.state("2.0") == State::Ready && store.state("3.0") == State::Ready);
    CHECK(words.contains("Checking"));
    // One that only waits can be taken back.
    store.remove("2.0");
    store.remove("3.0");
    settle(store, {"2.0", "3.0"});
    store.install("2.0");
    store.install("3.0");
    store.cancel("3.0");
    CHECK(store.state("3.0") == State::Missing);
    settle(store, {"2.0", "3.0"});
    CHECK(store.state("2.0") == State::Ready && store.state("3.0") == State::Missing);
}

static void goesOnAfterAStop(World& world, bool ranges) {
    world.fresh();
    world.shop.stopAfter = 3 * 1024 * 1024;
    world.shop.ranges = ranges;
    const QString part = lunar("atw-store/parts/") + QString::fromLatin1(sha1(world.big));
    {
        VersionStore store;
        store.install("2.0");
        for (int i = 0; i < 100 && (QFileInfo(part).size() < world.shop.stopAfter || !tree("data/lunar/atw-store/work").isEmpty() || !QFileInfo::exists(lunar("offline/multiver/common.jar"))); ++i)
            pause(50);
        store.cancel("2.0");
        CHECK(store.state("2.0") == State::Missing);
        // At once again, while the first is still on its way out.
        store.install("2.0");
        CHECK(store.state("2.0") == State::Waiting || store.state("2.0") == State::Loading);
        store.cancel("2.0");
        SAME(settle(store, {"2.0"}), QString());
        pause(300);
        CHECK(!GameVersions::installed(GameVersions::find("2.0")));
    }
    SAME(QFileInfo(part).size(), world.shop.stopAfter);
    world.shop.stopAfter = -1;
    world.shop.asked.clear();
    world.shop.sent = 0;
    VersionStore store;
    pause(300);
    CHECK(store.missingBytes("2.0") < world.big.size());
    SAME(install(store, "2.0"), QString());
    CHECK(get(lunar("offline/multiver/two.jar")) == world.big);
    SAME(world.shop.asked.value(sha1("common")), 0);
    SAME(world.shop.partly, ranges ? 1 : 0);
    CHECK(ranges == (world.shop.sent < world.big.size()));
    CHECK(tree("data/lunar/atw-store/parts").isEmpty());
}

static void doesNotTrustTheServer(World& world) {
    for (const QByteArray& data : {QByteArray("common"), world.big, world.jar}) {
        world.fresh();
        VersionStore store;
        world.shop.bad = sha1(data);
        const QString why = install(store, "2.0");
        CHECK(why.contains("damaged") && store.state("2.0") == State::Missing);
        CHECK(!tree("data/lunar/offline").contains("data/lunar/offline/multiver/common.jar") || data != "common");
    }
    CHECK(!QFileInfo::exists(lunar("offline/multiver/p.jar")));
    world.fresh();
    VersionStore store;
    world.shop.gone = sha1(world.name);
    CHECK(install(store, "2.0").contains("404"));
    // Without a speed mod the version is here all the same. The start asks for it again.
    world.fresh();
    world.shop.gone = sha512(kSpeed);
    VersionStore other;
    SAME(install(other, "2.0"), QString());
    CHECK(!QFileInfo::exists(root + "/data/games/2.0/mods/speed.jar"));
}

static void saysThatThereIsNoInternet(World& world) {
    world.fresh();
    VersionStore store;
    world.shop.down = true;
    CHECK(install(store, "2.0").contains("internet") && store.state("2.0") == State::Missing);
    world.shop.down = false;
    SAME(install(store, "2.0"), QString());
}

// The launcher was killed: files without a note, half a file under a wrong name, leftovers, and no mark.
static void survivesACrash(World& world) {
    world.fresh();
    {
        VersionStore store;
        SAME(install(store, "2.0"), QString());
    }
    QFile::remove(lunar("atw-store/ready/2.0"));
    QFile::remove(lunar("atw-store/have.txt"));
    put(lunar("offline/multiver/common.jar"), "commoX");
    put(lunar("atw-store/work/half"), "half");
    world.shop.asked.clear();
    VersionStore store;
    CHECK(store.state("2.0") == State::Missing);
    SAME(install(store, "2.0"), QString());
    SAME(get(lunar("offline/multiver/common.jar")), QByteArray("common"));
    CHECK(world.shop.asked.contains(sha1("common")) && !world.shop.asked.contains(sha1(world.big)) && !world.shop.asked.contains(sha1(world.jar)));
    CHECK(!QFileInfo::exists(lunar("atw-store/work")));
    // Another package with other files: the mark no longer fits.
    put(lunar("atw-store/ready/2.0"), "an older pin");
    CHECK(store.state("2.0") == State::Missing);
    // Somebody changed what 1.8.9 has: then ours is downloaded.
    QFile::remove(lunar("textures/t.png"));
    put(root + "/data/home/t.png", "same pictur3");
    SAME(install(store, "2.0"), QString());
    SAME(get(lunar("textures/t.png")) + get(root + "/data/home/t.png"), QByteArray("same picturesame pictur3"));
}

static void leavesAnOpenGameAlone(World& world) {
    world.fresh();
    VersionStore store;
    SAME(install(store, "2.0"), QString());
#ifdef Q_OS_WIN
    const HANDLE game = CreateFileW(reinterpret_cast<const wchar_t*>(lunar("offline/multiver/two.jar").utf16()), GENERIC_READ, FILE_SHARE_READ, nullptr, OPEN_EXISTING, 0, nullptr);
#else
    // Another program that has it open, as the game has.
    QProcess game;
    game.setStandardInputFile(lunar("offline/multiver/two.jar"));
    game.start("sleep", {"60"});
    CHECK(game.waitForStarted());
#endif
    store.remove("2.0");
    CHECK(settle(store, {"2.0"}).contains("is open") && store.state("2.0") == State::Ready);
#ifdef Q_OS_WIN
    CloseHandle(game);
#else
    game.kill();
    game.waitForFinished();
#endif
    store.remove("2.0");
    SAME(settle(store, {"2.0"}), QString());
    CHECK(store.state("2.0") == State::Missing);
}

static void refusesABadList(World& world) {
    world.fresh();
    const QByteArray good = get(root + "/versions/files.json");
    CHECK(!VersionFiles::List::load(root).versions.isEmpty());
    for (const char* place : {"../out.jar", "C:/out.jar", "data//out.jar", "data\\\\out.jar", "/out.jar"}) {
        put(root + "/versions/files.json", QByteArray(good).replace("data/lunar/offline/multiver/common.jar", place));
        CHECK(VersionFiles::List::load(root).versions.isEmpty());
    }
    put(root + "/versions/files.json", QByteArray(good).replace(sha1("common"), "no hash"));
    CHECK(VersionFiles::List::load(root).versions.isEmpty());
    VersionStore store;
    CHECK(install(store, "2.0").contains("Unpack ATW again"));
}

// The small download: no Java and no 1.8.9 yet. A large file of ours comes in pieces, and Minecraft's own ones are taken from another launcher.
static void startsFromNothing(World& world, const QString& self, const QString& other) {
    world.fresh();
    QDir(root + "/runtime").removeRecursively();
    // A real archive with this program as its Java.
    QDir().mkpath(root + "/pack/jre/bin");
    for (const char* name : {kJava, kGame})
        QFile::copy(self, root + "/pack/jre/bin/" + name);
    QProcess tar;
    tar.setWorkingDirectory(root);
    tar.start("tar", {"-czf", "java.tar.gz", "-C", "pack", "jre"});
    CHECK(tar.waitForFinished() && tar.exitCode() == 0);
    QByteArray whole(3 * 1024 * 1024, 'w');
    for (int i = 0; i < whole.size(); ++i)
        whole[i] = char((i * 7919) >> 5);
    const int cut = 2 * 1024 * 1024 + 500000;
    QJsonObject list = QJsonDocument::fromJson(get(root + "/versions/files.json")).object();
    QJsonArray files = list["files"].toArray(), folders = list["folders"].toArray(), versions = list["versions"].toArray(), pieces;
    for (const QByteArray& piece : {qCompress(whole.left(cut)), qCompress(whole.mid(cut))})
        pieces << QJsonArray{QString::fromLatin1(world.shop.add(piece)), piece.size()};
    const QString home = "data/home/AppData/Roaming/.minecraft";
    auto add = [&](const QString& to, const QByteArray& data, const QString& from) {
        files << QJsonArray{to, QString::fromLatin1(world.shop.add(data)), data.size(), from};
        return int(files.size()) - 1;
    };
    const int large = add("data/home/large.jar", whole, "");
    files[large] = QJsonArray{"data/home/large.jar", QString::fromLatin1(sha1(whole)), whole.size(), "", "", pieces};
    world.shop.files.remove(sha1(whole));       // only the pieces are there
    const int library = add(home + "/libraries/a/b.jar", "a library", "https://libraries.minecraft.net/a/b.jar");
    const int changed = add(home + "/libraries/a/c.jar", "another one", "https://libraries.minecraft.net/a/c.jar");
    const int game = add(home + "/versions/1.8.9/1.8.9.jar", "the game", "https://piston-data.mojang.com/v1/objects/x/client.jar");
    const int again = add("runtime/weave/vanilla-1.8.9.jar", "the game", "https://piston-data.mojang.com/v1/objects/x/client.jar");
    const int ours = add("data/home/ours.jar", "not Mojang's", "");
    const int sound = add(home + "/lunarclient/assets/objects/" + sha1("a cow").left(2) + '/' + sha1("a cow"), "a cow", "https://resources.download.minecraft.net/x");
    const int java = add("", get(root + "/java.tar.gz"), "https://cdn.azul.com/x");
    folders << QJsonObject{{"to", "runtime/java"}, {"unpack", QJsonArray{java}}, {"strip", 1}, {"with", QJsonArray{QJsonArray{"bin/large.dll", large}}}, {"java", true}, {"key", "k9"}};
    for (int i = 0; i < versions.size(); ++i) {
        QJsonObject version = versions[i].toObject();
        QJsonArray needs = version["folders"].toArray();
        needs << folders.size() - 1;
        version["folders"] = needs;
        versions[i] = version;
    }
    versions << QJsonObject{{"id", "1.8.9"}, {"files", QJsonArray{large, library, changed, game, again, ours, sound}}, {"folders", QJsonArray{folders.size() - 1}}, {"jars", QJsonArray()}, {"objects", 31}};
    list["files"] = files;
    list["folders"] = folders;
    list["versions"] = versions;
    put(root + "/versions/files.json", QJsonDocument(list).toJson());
    put(other + "/libraries/a/b.jar", "a library");
    QFile::setPermissions(other + "/libraries/a/b.jar", QFile::ReadOwner | QFile::ReadUser);
    put(other + "/libraries/a/c.jar", "another onX");
    put(other + "/versions/1.8.9/1.8.9.jar", "the game");
    put(other + "/assets/objects/" + sha1("a cow").left(2) + '/' + sha1("a cow"), "a cow");
    put(other + "/assets/objects/" + sha1(world.shared).left(2) + '/' + sha1(world.shared), world.shared);

    // A newer version first: it needs the same Java for its own work.
    VersionStore store;
    CHECK(store.state("1.8.9") == State::Missing);
    SAME(install(store, "2.0"), QString());
    SAME(get(lunar("offline/multiver/p.jar")), QByteArray("patched jar+brand+patch"));
    CHECK(get(root + "/runtime/java/bin/large.dll") == whole && QFileInfo::exists(root + "/runtime/java/bin/" + kOurs));
    SAME(get(root + '/' + VersionFiles::Disk::object(sha1(world.shared))), world.shared);
    CHECK(!world.shop.asked.contains(sha1(world.shared)) && store.state("1.8.9") == State::Missing);

    SAME(install(store, "1.8.9"), QString());
    CHECK(store.state("1.8.9") == State::Ready && get(root + "/data/home/large.jar") == whole);
    SAME(get(root + '/' + home + "/libraries/a/b.jar") + get(root + '/' + home + "/libraries/a/c.jar"), QByteArray("a libraryanother one"));
    SAME(get(root + '/' + home + "/versions/1.8.9/1.8.9.jar") + get(root + "/runtime/weave/vanilla-1.8.9.jar"), QByteArray("the gamethe game"));
    CHECK(!world.shop.asked.contains(sha1("a library")) && !world.shop.asked.contains(sha1("the game")) && !world.shop.asked.contains(sha1("a cow")));
    CHECK(world.shop.asked.contains(sha1("another one")) && world.shop.asked.contains(sha1("not Mojang's")));
    CHECK(QFileInfo(root + '/' + home + "/libraries/a/b.jar").isWritable());
    SAME(get(other + "/libraries/a/c.jar"), QByteArray("another onX"));
    CHECK(tree("data/lunar/atw-store/parts").isEmpty());
    // The other version goes, and what 1.8.9 needs stays.
    store.remove("2.0");
    SAME(settle(store, {"2.0"}), QString());
    CHECK(store.state("1.8.9") == State::Ready && QFileInfo::exists(root + "/runtime/java/bin/large.dll") && !QFileInfo::exists(root + "/runtime/java-9"));
}

int main(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
    if (app.arguments().contains("com.atw.start.Setup"))
        return playJava(QStringList{app.applicationFilePath()} + app.arguments());
    QTemporaryDir place;
    root = place.path() + QString::fromUtf8("/ATW \xc3\xa9\xd0\xb6");     // a folder with letters no code page has together
    qputenv("ATW_PATIENCE", "1500");
    qputenv("ATW_NEARBY", QFile::encodeName(place.path() + "/other launcher"));     // never the launchers of whoever runs this
    const bool small = app.arguments().value(2) == "small";
    put(root + "/minecraft.ico", get(app.arguments().value(1)));
    put(root + "/branding/atw.icns", "a picture");     // the Mac's
    QDir().mkpath(root + "/runtime/java/bin");
    QFile::copy(app.applicationFilePath(), root + "/runtime/java/bin/" + kJava);
    QJsonArray versions;
    for (const char* id : {"2.0", "3.0"})
        versions << QJsonObject{{"id", id}, {"java", "runtime/java-9"}, {"natives", "n"}, {"ui", "page"}, {"mainClass", "Main"}, {"packFormat", 1}, {"pin", QString("pin of ") + id},
                                {"classPath", QJsonArray{"common.jar"}}, {"mods", QJsonArray{"ATW.jar"}},
                                {"speed", id == QByteArray("2.0") ? QJsonArray{QJsonObject{{"id", "speed"}, {"name", "Speed"}, {"file", "speed.jar"}, {"url", "https://cdn.modrinth.com/x"},
                                                                                           {"sha512", QString::fromLatin1(sha512(kSpeed))}, {"size", kSpeed.size()}}} : QJsonArray()}};
    put(root + "/versions/catalog.json", QJsonDocument(QJsonObject{{"format", 2}, {"classic", small ? QJsonObject{{"pin", "pin of 1.8.9"}} : QJsonObject()}, {"versions", versions}}).toJson());
    World world;
    CHECK(world.shop.listen(QHostAddress::LocalHost));
    // Without a name all of them. With one they can run side by side, each in a folder of its own.
    const QString only = app.arguments().value(2);
    const QVector<QPair<QString, std::function<void()>>> tests{{"install", [&]() { installsAndShares(world); }}, {"line", [&]() { waitsInLine(world); }}, {"resume", [&]() { goesOnAfterAStop(world, true); }},
        {"norange", [&]() { goesOnAfterAStop(world, false); }}, {"hash", [&]() { doesNotTrustTheServer(world); }}, {"offline", [&]() { saysThatThereIsNoInternet(world); }},
        {"crash", [&]() { survivesACrash(world); }}, {"open", [&]() { leavesAnOpenGameAlone(world); }}, {"list", [&]() { refusesABadList(world); }}};
    // Whether 1.8.9 came with the package is read once, so this one needs a run of its own.
    if (small)
        startsFromNothing(world, app.applicationFilePath(), place.path() + "/other launcher");
    for (const auto& test : tests)
        if (only.isEmpty() || only == test.first)
            test.second();
    QTextStream(stdout) << (failures ? QString("%1 failures").arg(failures) : QString("All version store tests passed")) << Qt::endl;
    return failures ? 1 : 0;
}
