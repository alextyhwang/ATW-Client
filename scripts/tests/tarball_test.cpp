// Standalone test of src/core/versions/tarball.cpp, on archives made up here: names, links, programs, and what must not get out.
//   g++ -std=c++17 -Isrc scripts/tests/tarball_test.cpp src/core/versions/tarball.cpp -lQt6Core -lz
#include "core/versions/tarball.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QTemporaryDir>
#include <QTextStream>

#include <zlib.h>

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static QByteArray get(const QString& path) { QFile f(path); return f.open(QIODevice::ReadOnly) ? f.readAll() : QByteArray("(none)"); }

// One entry as tar writes it.
static QByteArray entry(const QByteArray& name, const QByteArray& data, char kind = '0', int mode = 0644, const QByteArray& link = {}, const QByteArray& before = {}) {
    QByteArray head(512, '\0');
    auto put = [&head](int at, const QByteArray& text) { head.replace(at, text.size(), text); };
    put(0, name.left(100));
    put(100, QByteArray::number(mode, 8).rightJustified(7, '0'));
    put(124, QByteArray::number(kind == '0' || kind == 'L' || kind == 'x' ? data.size() : 0, 8).rightJustified(11, '0'));
    put(148, "        ");
    head[156] = kind;
    put(157, link);
    put(257, QByteArray("ustar\00000", 8));
    put(345, before);
    int sum = 0;
    for (const char c : head)
        sum += uchar(c);
    put(148, QByteArray::number(sum, 8).rightJustified(6, '0') + QByteArray("\0 ", 2));
    return head + data + QByteArray((512 - data.size() % 512) % 512, '\0');
}

static QString pack(const QString& path, QByteArray tar, int cut = 0) {
    tar += QByteArray(1024, '\0');
    QByteArray out(int(compressBound(uLong(tar.size()))) + 64, '\0');
    z_stream z{};
    deflateInit2(&z, 6, Z_DEFLATED, 15 + 16, 8, Z_DEFAULT_STRATEGY);
    z.next_in = reinterpret_cast<Bytef*>(tar.data());
    z.avail_in = uInt(tar.size());
    z.next_out = reinterpret_cast<Bytef*>(out.data());
    z.avail_out = uInt(out.size());
    deflate(&z, Z_FINISH);
    out.truncate(int(out.size() - z.avail_out) - cut);
    deflateEnd(&z);
    QFile file(path);
    file.open(QIODevice::WriteOnly);
    file.write(out);
    return path;
}

int main() {
    QTemporaryDir place;
    const QString archive = place.path() + "/a.tar.gz", to = place.path() + "/to";
    const QByteArray large(3000000, 'x'), longName = "top/" + QByteArray(120, 'n') + "/file";
    QByteArray tar = entry("top/", {}, '5') + entry("top/bin/java", "program", '0', 0755) + entry("top/lib/large", large) + entry("top/empty", {})
        + entry("java/deep", "joined", '0', 0644, {}, "top/before") + entry("././@LongLink", longName + '\0', 'L') + entry(longName, "long")
        + entry("pax", "25 path=top/pax/\xc3\xa9\xc3\xa9.txt\n", 'x') + entry("short", "from pax");
#ifndef Q_OS_WIN
    tar += entry("top/legal/a", {}, '2', 0777, "../lib/large");
#endif
    pack(archive, tar);
    CHECK(Tarball::is(archive) && !Tarball::is(place.path() + "/none"));
    CHECK(Tarball::unpack(archive, to, 1) == QString());
    CHECK(get(to + "/bin/java") == "program" && get(to + "/lib/large") == large && get(to + "/empty").isEmpty() && QFile::exists(to + "/empty"));
    CHECK(get(to + "/before/java/deep") == "joined" && get(to + '/' + QString(120, 'n') + "/file") == "long");
    CHECK(get(to + QString::fromUtf8("/pax/\xc3\xa9\xc3\xa9.txt")) == "from pax");
#ifndef Q_OS_WIN
    CHECK(QFileInfo(to + "/bin/java").isExecutable() && !QFileInfo(to + "/lib/large").isExecutable());
    CHECK(QFileInfo(to + "/legal/a").isSymLink() && get(to + "/legal/a") == large);
#endif
    // The Mac's Java is three folders deep; what lies higher is left out or lands at the top.
    CHECK(Tarball::unpack(pack(archive, entry("zulu/Contents/Home/bin/java", "m", '0', 0755) + entry("zulu/Info", "i")), to + "3", 3) == QString());
    CHECK(get(to + "3/bin/java") == "m" && QDir(to + "3").entryList(QDir::AllEntries | QDir::NoDotAndDotDot).size() == 1);

    for (const char* name : {"top/../../out", "top//out/../../../out", "top/C:/out"})
        CHECK(Tarball::unpack(pack(archive, entry(name, "bad")), to + "bad", 1).contains("leaves its folder"));
    for (const char* link : {"../../out", "/etc/passwd"})
        CHECK(Tarball::unpack(pack(archive, entry("top/in/link", {}, '2', 0777, link)), to + "bad", 1).contains("leaves its folder"));
    CHECK(!QFile::exists(place.path() + "/out"));
    // Cut off, changed, or not an archive at all.
    CHECK(Tarball::unpack(pack(archive, tar, 5000), to + "cut", 1).contains("damaged"));
    QByteArray other = entry("top/a", "b");
    other[3] = 'Z';
    CHECK(Tarball::unpack(pack(archive, other), to + "sum", 1).contains("damaged"));
    CHECK(Tarball::unpack(place.path() + "/none", to + "none", 1).contains("damaged"));
    QTextStream(stdout) << (failures ? QString("%1 failures").arg(failures) : QString("All archive tests passed")) << Qt::endl;
    return failures ? 1 : 0;
}
