#include "jarentry.h"

#include <QBuffer>
#include <QFile>
#include <QtEndian>

#include <zlib.h>

namespace {
quint32 number(const QByteArray& bytes, qsizetype at, int size) {
    const auto* data = reinterpret_cast<const uchar*>(bytes.constData() + at);
    return size == 2 ? qFromLittleEndian<quint16>(data) : qFromLittleEndian<quint32>(data);
}
}

JarEntry::Jar::Jar(const QString& path) : file(new QFile(path)) {
    open();
}

JarEntry::Jar::Jar(const QByteArray& bytes) : file(new QBuffer) {
    static_cast<QBuffer*>(file.get())->setData(bytes);
    open();
}

QByteArray JarEntry::Jar::bytes(qint64 at, qint64 size) const {
    return file->seek(at) ? file->read(size) : QByteArray();
}

void JarEntry::Jar::open() {
    constexpr qint64 maxIndex = 16 * 1024 * 1024;
    if (!file->open(QIODevice::ReadOnly))
        return;
    const qint64 tailAt = qMax<qint64>(0, file->size() - 22 - 65535);
    const QByteArray tail = bytes(tailAt, file->size() - tailAt);
    const qsizetype end = tail.lastIndexOf(QByteArray("PK\5\6", 4));
    if (end < 0 || end + 22 > tail.size())
        return;
    const qint64 size = number(tail, end + 12, 4), at = number(tail, end + 16, 4);
    if (size > maxIndex || at + size > tailAt + end)
        return;
    index = bytes(at, size);
    if (index.size() != size)
        index.clear();
}

void JarEntry::Jar::each(const std::function<bool(const QByteArray&, qsizetype)>& visit) const {
    for (qsizetype at = 0; at + 46 <= index.size() && number(index, at, 4) == 0x02014b50;) {
        const int nameSize = number(index, at + 28, 2);
        if (!visit(index.mid(at + 46, nameSize), at))
            return;
        at += 46 + nameSize + number(index, at + 30, 2) + number(index, at + 32, 2);
    }
}

QList<QByteArray> JarEntry::Jar::names() const {
    QList<QByteArray> all;
    each([&all](const QByteArray& name, qsizetype) {
        all << name;
        return true;
    });
    return all;
}

QByteArray JarEntry::Jar::read(const QByteArray& name, quint32 most) const {
    qsizetype at = -1;
    each([&](const QByteArray& each, qsizetype here) {
        if (each == name)
            at = here;
        return at < 0;
    });
    if (at < 0)
        return {};
    const quint32 method = number(index, at + 10, 2), crc = number(index, at + 16, 4);
    const quint32 packed = number(index, at + 20, 4), size = number(index, at + 24, 4);
    const qint64 local = number(index, at + 42, 4);
    const QByteArray header = bytes(local, 30);
    if (packed > most || size > most || header.size() != 30 || number(header, 0, 4) != 0x04034b50)
        return {};
    QByteArray data = bytes(local + 30 + number(header, 26, 2) + number(header, 28, 2), packed);
    if (data.size() != qsizetype(packed))
        return {};
    if (method == 8) {
        QByteArray text(size + 1, Qt::Uninitialized);
        z_stream stream{};
        stream.next_in = reinterpret_cast<Bytef*>(data.data());
        stream.avail_in = packed;
        stream.next_out = reinterpret_cast<Bytef*>(text.data());
        stream.avail_out = size + 1;
        if (inflateInit2(&stream, -MAX_WBITS) != Z_OK)
            return {};
        const bool whole = inflate(&stream, Z_FINISH) == Z_STREAM_END && stream.total_out == size;
        inflateEnd(&stream);
        if (!whole)
            return {};
        text.resize(size);
        data = text;
    } else if (method != 0) {
        return {};
    }
    return crc32(0, reinterpret_cast<const Bytef*>(data.constData()), uInt(data.size())) == crc ? data : QByteArray();
}

QByteArray JarEntry::read(const QString& jar, const QByteArray& name) {
    return Jar(jar).read(name);
}
