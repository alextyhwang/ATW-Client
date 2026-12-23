#include "tarball.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QPair>
#include <QVector>

#include <zlib.h>

namespace {
constexpr int kBlock = 512;

// The archive without its packing, read from front to back.
class Reader {
public:
    explicit Reader(const QString& path) : file(path) {
        good = file.open(QIODevice::ReadOnly) && inflateInit2(&stream, 15 + 16) == Z_OK;
        ready = good;
    }
    ~Reader() {
        if (ready)
            inflateEnd(&stream);
    }

    // Exactly this much, or fewer bytes when the archive ends or is damaged.
    QByteArray read(qint64 wanted) {
        QByteArray out(int(wanted), Qt::Uninitialized);
        stream.next_out = reinterpret_cast<Bytef*>(out.data());
        stream.avail_out = uInt(wanted);
        while (good && !ended && stream.avail_out > 0) {
            if (stream.avail_in == 0) {
                packed = file.read(1 << 18);
                if (packed.isEmpty()) {
                    good = false;
                    break;
                }
                stream.next_in = reinterpret_cast<Bytef*>(packed.data());
                stream.avail_in = uInt(packed.size());
            }
            const int result = inflate(&stream, Z_NO_FLUSH);
            ended = result == Z_STREAM_END;
            good = ended || result == Z_OK;
        }
        out.truncate(int(wanted - stream.avail_out));
        return out;
    }

private:
    QFile file;
    QByteArray packed;
    z_stream stream{};
    bool good = false, ready = false, ended = false;
};

QByteArray text(const QByteArray& block, int at, int length) {
    const QByteArray field = block.mid(at, length);
    const int end = int(field.indexOf('\0'));
    return end < 0 ? field : field.left(end);
}

qint64 number(const QByteArray& block, int at, int length) {
    return text(block, at, length).trimmed().toLongLong(nullptr, 8);
}

// "27 path=some/long/name\n", as often as needed.
QByteArray extended(const QByteArray& records, const QByteArray& key) {
    for (int at = 0; at < records.size();) {
        const int space = int(records.indexOf(' ', at)), length = records.mid(at, space - at).toInt();
        if (space < 0 || length <= 0)
            break;
        const QByteArray record = records.mid(space + 1, length - (space + 1 - at) - 1);
        if (record.startsWith(key + '='))
            return record.mid(key.size() + 1);
        at += length;
    }
    return {};
}

// Where a name leads, or an empty string for one that leaves the folder.
QString inside(const QString& name) {
    const QString clean = QDir::cleanPath(name);
    return name.isEmpty() || QDir::isAbsolutePath(clean) || clean == QLatin1String("..") || clean.startsWith(QLatin1String("../")) || clean.contains(QLatin1Char('\\'))
            || clean.contains(QLatin1Char(':')) ? QString() : clean;
}
}

bool Tarball::is(const QString& archive) {
    QFile file(archive);
    return file.open(QIODevice::ReadOnly) && file.read(2) == QByteArray("\x1f\x8b", 2);
}

QString Tarball::unpack(const QString& archive, const QString& folder, int strip) {
    const QString damaged = QStringLiteral("An archive is damaged.");
    const QString written = QStringLiteral("A file could not be written: ");
    Reader reader(archive);
    QVector<QPair<QString, QString>> links;     // after the files, so that no file is written through one
    QByteArray longName, longLink;
    for (;;) {
        const QByteArray head = reader.read(kBlock);
        if (head.size() != kBlock)
            return damaged;
        if (head.count('\0') == kBlock)
            break;
        // The sum of all bytes, with its own eight counted as spaces.
        qint64 sum = 8 * ' ';
        for (int i = 0; i < kBlock; ++i)
            sum += i >= 148 && i < 156 ? 0 : uchar(head[i]);
        const char kind = head[156];
        const qint64 size = number(head, 124, 12);
        if (sum != number(head, 148, 8) || size < 0 || size > (1 << 30))
            return damaged;
        const QByteArray content = reader.read(size);
        const qint64 rest = (kBlock - size % kBlock) % kBlock;
        if (content.size() != size || reader.read(rest).size() != rest)
            return damaged;
        if (kind == 'x' || kind == 'L' || kind == 'K') {
            if (kind == 'x') {
                longName = extended(content, "path");
                longLink = extended(content, "linkpath");
            } else {
                (kind == 'L' ? longName : longLink) = text(content, 0, int(content.size()));
            }
            continue;
        }
        const QByteArray before = head.mid(257, 5) == "ustar" ? text(head, 345, 155) : QByteArray();
        const QByteArray shortName = text(head, 0, 100);
        const QString name = QString::fromUtf8(!longName.isEmpty() ? longName : before.isEmpty() ? shortName : before + '/' + shortName);
        const QString link = QString::fromUtf8(!longLink.isEmpty() ? longLink : text(head, 157, 100));
        longName.clear();
        longLink.clear();
        const QString wanted = name.section(QLatin1Char('/'), strip);
        if (kind == 'g' || kind == '5' || wanted.isEmpty())
            continue;
        const QString to = inside(wanted);
        if (to.isEmpty())
            return QStringLiteral("A file name leaves its folder: ") + name;
        if (kind == '2') {
            if (inside(QFileInfo(to).path() + QLatin1Char('/') + link).isEmpty() || QDir::isAbsolutePath(link))
                return QStringLiteral("A link leaves its folder: ") + name;
            links.append({to, link});
            continue;
        }
        if (kind != '0' && kind != '\0')
            return damaged;
        const QString path = folder + QLatin1Char('/') + to;
        QFile file(path);
        if (!QDir().mkpath(QFileInfo(path).path()) || !file.open(QIODevice::WriteOnly) || file.write(content) != content.size() || !file.flush())
            return written + to;
        if (number(head, 100, 8) & 0111)
            file.setPermissions(file.permissions() | QFile::ExeOwner | QFile::ExeUser | QFile::ExeGroup | QFile::ExeOther);
    }
    for (const auto& link : links) {
        const QString path = folder + QLatin1Char('/') + link.first;
        if (!QDir().mkpath(QFileInfo(path).path()) || !QFile::link(link.second, path))
            return written + link.first;
    }
    return {};
}
