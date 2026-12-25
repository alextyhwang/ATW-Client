// Standalone test of the mods folder of the newer versions: src/core/mods/gamemods.cpp and the
// download in src/launch/speedmods.cpp, against a server of its own on this computer. Build with
// both, src/util/jarentry.cpp, moc's output for speedmods.h and the QtNetwork/zlib toolchain:
//   moc src/launch/speedmods.h -o moc_speedmods.cpp
//   g++ -std=c++17 -Isrc scripts/tests/gamemods_test.cpp moc_speedmods.cpp src/launch/speedmods.cpp
//       src/core/mods/gamemods.cpp src/util/jarentry.cpp -lQt6Network -lQt6Core -lz
#include "core/mods/gamemods.h"
#include "launch/speedmods.h"
#include "util/fs.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDir>
#include <QEventLoop>
#include <QFile>
#include <QMap>
#include <QTcpServer>
#include <QTcpSocket>
#include <QTemporaryDir>
#include <QTextStream>
#include <zlib.h>

using namespace Atw::Core;
using GameVersions::SpeedMod;
using GameVersions::Version;

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static QByteArray le(quint32 value, int bytes) {
    QByteArray result;
    for (int i = 0; i < bytes; ++i) result += char(value >> (8 * i));
    return result;
}

static QByteArray jar(const QByteArray& id, const QByteArray& extra = {}) {
    const QByteArray name = "fabric.mod.json", text = "{\"id\": \"" + id + "\", \"name\": \"Mod " + id + "\", \"description\": \"" + extra + "\"}";
    const QByteArray common = le(20, 2) + le(0, 2) + le(0, 2) + le(0, 4) + le(quint32(crc32(0, (const Bytef*)text.constData(), uInt(text.size()))), 4)
        + le(quint32(text.size()), 4) + le(quint32(text.size()), 4) + le(quint32(name.size()), 2) + le(0, 2);
    const QByteArray body = le(0x04034b50, 4) + common + name + text;
    const QByteArray directory = le(0x02014b50, 4) + le(20, 2) + common + le(0, 2) + le(0, 2) + le(0, 2) + le(0, 4) + le(0, 4) + name;
    return body + directory + le(0x06054b50, 4) + le(0, 4) + le(1, 2) + le(1, 2) + le(quint32(directory.size()), 4) + le(quint32(body.size()), 4) + le(0, 2);
}

static SpeedMod speed(const QByteArray& id, const QString& file, const QByteArray& data, const QStringList& needs = {}, const QString& site = {}) {
    return {QString::fromLatin1(id), QStringLiteral("Speed ") + QString::fromLatin1(id), file, site + QLatin1Char('/') + file,
            QCryptographicHash::hash(data, QCryptographicHash::Sha512).toHex(), data.size(), needs};
}

struct Folder {
    QTemporaryDir place;
    QString path = place.path() + QStringLiteral("/mods");
    Folder() { QDir().mkpath(path); }
    void put(const QString& name, const QByteArray& data) const { QFile f(path + '/' + name); f.open(QIODevice::WriteOnly); f.write(data); }
    QByteArray get(const QString& name) const { QFile f(path + '/' + name); return f.open(QIODevice::ReadOnly) ? f.readAll() : QByteArray(); }
    QString jars() const { return QDir(path).entryList({"*.jar", "*.disabled", "*.old*"}, QDir::Files, QDir::Name).join(' '); }
};

static QString missing(const GameMods::Plan& plan) {
    QStringList files;
    for (const SpeedMod& mod : plan.missing) files << mod.file;
    return files.join(' ');
}

static QString told(const QVector<GameMods::Entry>& all) {
    QStringList rows;
    for (const GameMods::Entry& e : all) rows << e.file + (e.on ? '+' : '-') + (e.speed ? "s" : "") + (e.present ? "" : "?");
    return rows.join(' ');
}

// Serves files by name.
class Server : public QTcpServer {
public:
    QMap<QString, QByteArray> files;
    Server() {
        listen(QHostAddress::LocalHost);
        connect(this, &QTcpServer::newConnection, this, [this]() {
            QTcpSocket* socket = nextPendingConnection();
            connect(socket, &QTcpSocket::disconnected, socket, &QObject::deleteLater);
            connect(socket, &QTcpSocket::readyRead, this, [this, socket]() {
                const QString name = QString::fromLatin1(socket->readAll().split(' ').value(1).mid(1));
                const QByteArray data = files.value(name);
                socket->write(data.isNull() ? QByteArray("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                                            : "HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: " + QByteArray::number(data.size()) + "\r\n\r\n" + data);
                socket->disconnectFromHost();
            });
        });
    }
    QString site() const { return QStringLiteral("http://127.0.0.1:%1").arg(serverPort()); }
};

static QStringList run(const Version& version, const Folder& folder, QStringList* notes = nullptr) {
    SpeedMods mods(version, folder.path);
    QStringList words;
    QEventLoop loop;
    int ends = 0;
    QObject::connect(&mods, &SpeedMods::doing, [&words](const QString& w) { words << w; });
    QObject::connect(&mods, &SpeedMods::finished, &loop, [&]() { ++ends; loop.quit(); });
    mods.start();
    loop.exec();
    QCoreApplication::processEvents();
    CHECK(ends == 1);
    if (notes) *notes = mods.notes;
    return words;
}

int main(int argc, char** argv) {
    QCoreApplication app(argc, argv);
    const QByteArray one = jar("sodium", "one"), two = jar("sodium", "two"), extra = jar("extra"), own = jar("mine");
    Version version;
    version.id = QStringLiteral("1.21.11");
    version.mods = QStringList{"fabric-api-1.jar", "ATW-look.jar", "ATW-1.21.11.jar"};
    version.speed = {speed("sodium", "sodium-1.jar", one)};
    QString error;

    {   // Switching: names on the list go off, others come back, ATW's own stay.
        Folder f;
        f.put("my-mod.jar", own);
        f.put("back.jar.disabled", jar("back"));
        f.put("ATW-1.21.11.jar", "atw");
        f.put("atw-off.txt", "my-mod.jar\r\nATW-1.21.11.jar\r\nsodium-1.jar\r\ngone.jar\r\n");
        CHECK(missing(GameMods::prepare(version, f.path)).isEmpty());   // off, so never downloaded
        CHECK(f.jars() == "ATW-1.21.11.jar back.jar my-mod.jar.disabled");
        CHECK(told(GameMods::list(version, f.path)) == "sodium-1.jar-s? back.jar+ my-mod.jar-");
        CHECK(GameMods::setEnabled(version, f.path, "my-mod.jar", true));
        CHECK(f.jars() == "ATW-1.21.11.jar back.jar my-mod.jar.disabled");  // only a start renames
        CHECK(GameMods::setEnabled(version, f.path, "sodium-1.jar", true));
        CHECK(missing(GameMods::prepare(version, f.path)) == "sodium-1.jar");
        CHECK(f.jars() == "ATW-1.21.11.jar back.jar my-mod.jar" && f.get("my-mod.jar") == own);
        // The player put the jar in again while the old one was off: neither is lost.
        f.put("my-mod.jar.disabled", "older");
        CHECK(GameMods::setEnabled(version, f.path, "my-mod.jar", false));
        GameMods::prepare(version, f.path);
        CHECK(f.get("my-mod.jar.disabled") == own && f.get("my-mod.jar.disabled.old") == "older");
    }
    {   // Our own file: checked, replaced by a newer one, kept off, taken out when no longer picked.
        Folder f;
        CHECK(!GameMods::install(version.speed[0], two, f.path, &error) && f.jars().isEmpty());
        CHECK(GameMods::install(version.speed[0], one, f.path, &error) && f.get("sodium-1.jar") == one);
        CHECK(missing(GameMods::prepare(version, f.path)).isEmpty());
        Version next = version;
        next.speed = {speed("sodium", "sodium-2.jar", two)};
        CHECK(missing(GameMods::prepare(next, f.path)) == "sodium-2.jar" && f.jars() == "sodium-1.jar");    // works until the new one is there
        GameMods::setEnabled(next, f.path, "sodium-1.jar", false);
        CHECK(missing(GameMods::prepare(next, f.path)).isEmpty() && f.jars() == "sodium-1.jar.disabled");
        CHECK(told(GameMods::list(next, f.path)) == "sodium-1.jar-s");
        GameMods::setEnabled(next, f.path, "sodium-1.jar", true);
        CHECK(missing(GameMods::prepare(next, f.path)) == "sodium-2.jar");
        CHECK(GameMods::install(next.speed[0], two, f.path, &error) && f.jars() == "sodium-2.jar");
        next.speed.clear();
        GameMods::prepare(next, f.path);
        CHECK(f.jars().isEmpty());
    }
    {   // Off before it was ever there, and still off under its next name.
        Folder f;
        GameMods::setEnabled(version, f.path, "sodium-1.jar", false);
        Version next = version;
        next.speed = {speed("sodium", "sodium-2.jar", two)};
        CHECK(missing(GameMods::prepare(next, f.path)).isEmpty());
        CHECK(told(GameMods::list(next, f.path)) == "sodium-1.jar-s?");
    }
    {   // A copy the player added wins, whatever its name, and is never touched.
        Folder f;
        CHECK(GameMods::install(version.speed[0], one, f.path, &error));
        f.put("Sodium (new).jar", two);
        CHECK(missing(GameMods::prepare(version, f.path)).isEmpty() && f.jars() == "Sodium (new).jar");
        CHECK(told(GameMods::list(version, f.path)) == "Sodium (new).jar+");
        Version none = version;
        none.speed.clear();
        GameMods::prepare(none, f.path);
        CHECK(f.get("Sodium (new).jar") == two);
        Folder g;   // the same name as ours, but the player's bytes
        CHECK(GameMods::install(version.speed[0], one, g.path, &error));
        g.put("sodium-1.jar", two);
        GameMods::prepare(none, g.path);
        CHECK(g.get("sodium-1.jar") == two);
        Folder h;
        h.put("sodium-1.jar", "not a jar");
        CHECK(!GameMods::install(version.speed[0], one, h.path, &error) && h.get("sodium-1.jar") == "not a jar");
    }
    {   // Ours, damaged on disk: fetched again.
        Folder f;
        CHECK(GameMods::install(version.speed[0], one, f.path, &error));
        f.put("sodium-1.jar", one.left(40));
        CHECK(missing(GameMods::prepare(version, f.path)) == "sodium-1.jar");
        CHECK(GameMods::install(version.speed[0], one, f.path, &error) && f.get("sodium-1.jar") == one);
    }
    Server server;
    Version two_ = version;
    two_.speed = {speed("sodium", "sodium-1.jar", one, {}, server.site()), speed("extra", "extra.jar", extra, {"sodium"}, server.site())};
    {   // Both arrive, one line of progress, nothing left to say.
        server.files = {{"sodium-1.jar", one}, {"extra.jar", extra}};
        Folder f;
        const QStringList words = run(two_, f);
        CHECK(f.jars() == "extra.jar sodium-1.jar");
        CHECK(words.first().startsWith("Downloading speed mods, ") && words.last().isEmpty());
        CHECK(run(two_, f).isEmpty());
        // Without the mod it needs it waits, and returns with it.
        GameMods::setEnabled(two_, f.path, "sodium-1.jar", false);
        run(two_, f);
        CHECK(f.jars() == "extra.jar.disabled sodium-1.jar.disabled" && told(GameMods::list(two_, f.path)) == "sodium-1.jar-s extra.jar+s");
        GameMods::setEnabled(two_, f.path, "sodium-1.jar", true);
        run(two_, f);
        CHECK(f.jars() == "extra.jar sodium-1.jar");
    }
    {   // A mod that draws the game itself and one that cannot stand it: the start's renderer says which waits.
        const QByteArray metal = jar("metal"), iris = jar("iris");
        Version mac = version;
        mac.speed = {speed("iris", "iris.jar", iris), speed("metal", "metal.jar", metal)};
        mac.speed[1].without = QStringList{"iris"};
        Folder f;
        CHECK(GameMods::install(mac.speed[0], iris, f.path, &error) && GameMods::install(mac.speed[1], metal, f.path, &error));
        CHECK(GameMods::holdBack(mac, f.path, true).size() == 1 && f.jars() == "iris.jar.disabled metal.jar");
        GameMods::prepare(mac, f.path);
        CHECK(f.jars() == "iris.jar metal.jar" && GameMods::holdBack(mac, f.path).size() == 1 && f.jars() == "iris.jar metal.jar.disabled");
        // It draws only while it is not switched off.
        GameMods::prepare(mac, f.path);
        CHECK(GameMods::rendererOf(mac, f.path, true) && !GameMods::rendererOf(version, f.path));
        GameMods::setEnabled(mac, f.path, "metal.jar", false);
        CHECK(!GameMods::rendererOf(mac, f.path));
        GameMods::prepare(mac, f.path);
        CHECK(f.jars() == "iris.jar metal.jar.disabled" && GameMods::holdBack(mac, f.path).isEmpty());
        // The player's own Iris is never touched, so ours gives way.
        Folder g;
        g.put("their-iris.jar", iris);
        CHECK(GameMods::install(mac.speed[1], metal, g.path, &error) && GameMods::holdBack(mac, g.path, true).size() == 1 && g.jars() == "metal.jar.disabled their-iris.jar");
        CHECK(!GameMods::rendererOf(mac, g.path));
        // Not downloaded yet: it is what the next start wants, but this one has to do without.
        Folder h;
        CHECK(GameMods::rendererOf(mac, h.path) && !GameMods::rendererOf(mac, h.path, true));
        // A build that says about itself that it runs beside Iris: neither waits, whoever put them there, and it draws.
        const QByteArray both = jar("metal", "\", \"custom\": {\"atw:beside\": [\"iris\"]}, \"more\": \"");
        mac.speed[1] = speed("metal", "both.jar", both);
        mac.speed[1].without = QStringList{"iris"};
        for (const bool added : {false, true}) {
            Folder i;
            if (added) {
                i.put("their-iris.jar", iris);
                i.put("their-metal.jar", both);
            } else {
                CHECK(GameMods::install(mac.speed[0], iris, i.path, &error) && GameMods::install(mac.speed[1], both, i.path, &error));
            }
            const QString before = i.jars();
            CHECK(GameMods::besideInstead(i.path, "metal", "iris") && GameMods::rendererOf(mac, i.path, true));
            CHECK(GameMods::holdBack(mac, i.path, true).isEmpty() && GameMods::holdBack(mac, i.path).isEmpty() && i.jars() == before);
        }
        CHECK(!GameMods::besideInstead(f.path, "metal", "iris") && !GameMods::besideInstead(h.path, "metal", "iris"));
    }
    {   // A build of our own came with the version, so nothing is asked for on the network.
        const QByteArray own = jar("metal");
        const QString place = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("versions/mods"));
        QDir().mkpath(place);
        Version mac = version;
        mac.speed = {speed("metal", "own-build.jar", own)};
        mac.speed[0].url = QStringLiteral("versions/mods/own-build.jar");
        Folder f;
        CHECK(mac.speed[0].here() && !version.speed[0].here());
        run(mac, f);
        CHECK(f.jars().isEmpty());
        QFile file(place + "/own-build.jar");
        CHECK(file.open(QIODevice::WriteOnly) && file.write(own) == own.size());
        file.close();
        run(mac, f);
        CHECK(f.jars() == "own-build.jar");
        file.remove();
    }
    {   // One is gone from the site, one was changed: neither gets in.
        server.files = {{"extra.jar", extra}};
        Folder f;
        CHECK(run(two_, f).last() == "Some speed mods could not be downloaded." && f.jars() == "extra.jar.disabled");
        server.files = {{"sodium-1.jar", QByteArray(one.size(), 'x')}};
        Folder g;
        CHECK(run(two_, g).last() == "Speed mods could not be downloaded." && g.jars().isEmpty());
    }
    server.close();
    {   // No internet: one sentence; with an older file of ours still there, none.
        Folder f;
        QStringList notes;
        CHECK(run(two_, f, &notes).last() == "No internet. Starting without speed mods." && f.jars().isEmpty() && notes.size() == 2);
        CHECK(GameMods::install(version.speed[0], one, f.path, &error));
        Version next = version;
        next.speed = {speed("sodium", "sodium-2.jar", two, {}, server.site().replace(QStringLiteral(":0"), QStringLiteral(":9")))};
        CHECK(run(next, f).last().isEmpty() && f.jars() == "sodium-1.jar");
    }
    QTextStream(stdout) << (failures ? "FAILED" : "PASS") << Qt::endl;
    return failures ? 1 : 0;
}
