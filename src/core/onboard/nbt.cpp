#include "nbt.h"

#include <QtEndian>

#include <zlib.h>

#include <functional>

namespace {
constexpr int kDeepest = 64;

// Walks over a file. Every read checks the end, so a damaged file ends the walk and nothing else.
struct Reader {
    const QByteArray& data;
    int at = 0;
    bool ok = true;

    bool has(qint64 bytes) {
        if (bytes < 0 || at + bytes > data.size())
            ok = false;
        return ok;
    }
    int byte() { return has(1) ? uchar(data[at++]) : 0; }
    int number(int bytes) {
        if (!has(bytes))
            return 0;
        const uchar* from = reinterpret_cast<const uchar*>(data.constData()) + at;
        at += bytes;
        return bytes == 2 ? qFromBigEndian<quint16>(from) : qFromBigEndian<qint32>(from);
    }
    QByteArray text() {
        const int length = number(2);
        if (!has(length))
            return {};
        const QByteArray result = data.mid(at, length);
        at += length;
        return result;
    }
    void skip(qint64 bytes) {
        if (has(bytes))
            at += int(bytes);
    }

    // Goes over the value of a tag.
    void pass(int type, int depth = 0) {
        static const int sizes[] = {0, 1, 2, 4, 8, 4, 8};
        if (depth > kDeepest)
            ok = false;
        if (!ok)
            return;
        if (type >= 1 && type <= 6)
            return skip(sizes[type]);
        switch (type) {
        case 7: return skip(number(4));
        case 8: text(); return;
        case 9: {
            const int kind = byte(), count = number(4);
            for (int i = 0; i < count && ok; ++i)
                pass(kind, depth + 1);
            return;
        }
        case 10: return fields([this, depth](int kind, const QByteArray&) { pass(kind, depth + 1); });
        case 11: return skip(qint64(number(4)) * 4);
        case 12: return skip(qint64(number(4)) * 8);
        default: ok = false;
        }
    }

    // Each field of a compound; the callback has to read or pass its value.
    void fields(const std::function<void(int, const QByteArray&)>& each) {
        while (ok) {
            const int type = byte();
            if (type == 0)
                return;
            const QByteArray name = text();
            if (ok)
                each(type, name);
        }
    }

    bool root() {
        const bool compound = byte() == 10;
        text();
        return ok && compound;
    }
};
}

QByteArray Nbt::gunzip(const QByteArray& packed, int most) {
    z_stream stream{};
    if (inflateInit2(&stream, 15 + 32) != Z_OK)
        return {};
    stream.next_in = reinterpret_cast<Bytef*>(const_cast<char*>(packed.constData()));
    stream.avail_in = uInt(packed.size());
    QByteArray result;
    char part[16384];
    int state = Z_OK;
    while (state == Z_OK && result.size() < most) {
        stream.next_out = reinterpret_cast<Bytef*>(part);
        stream.avail_out = sizeof part;
        state = inflate(&stream, Z_NO_FLUSH);
        if (state == Z_OK || state == Z_STREAM_END)
            result.append(part, int(sizeof part - stream.avail_out));
    }
    inflateEnd(&stream);
    return state == Z_STREAM_END ? result : QByteArray();
}

QVector<Nbt::Server> Nbt::servers(const QByteArray& file) {
    QVector<Server> result;
    Reader in{file};
    if (!in.root())
        return result;
    in.fields([&](int type, const QByteArray& name) {
        if (type != 9 || name != "servers")
            return in.pass(type);
        const int kind = in.byte(), count = in.number(4);
        for (int i = 0; i < count && in.ok; ++i) {
            if (kind != 10)
                return in.pass(kind);
            const int start = in.at;
            Server server;
            in.fields([&](int fieldType, const QByteArray& field) {
                if (fieldType == 8 && field == "ip")
                    server.address = QString::fromUtf8(in.text()).trimmed().toLower();
                else
                    in.pass(fieldType, 1);
            });
            server.bytes = file.mid(start, in.at - start);
            if (in.ok && !server.address.isEmpty())
                result << server;
        }
    });
    return in.ok ? result : QVector<Server>();
}

QByteArray Nbt::serverList(const QVector<Server>& servers) {
    QByteArray result("\x0a\x00\x00\x09\x00\x07servers\x0a", 14);
    const quint32 count = qToBigEndian(quint32(servers.size()));
    result.append(reinterpret_cast<const char*>(&count), 4);
    for (const Server& server : servers)
        result += server.bytes;
    return result + '\0';
}

int Nbt::worldVersion(const QByteArray& levelDat) {
    const QByteArray data = gunzip(levelDat, 64 * 1024 * 1024);
    Reader in{data};
    if (!in.root())
        return -1;
    int version = 0;
    bool found = false;
    in.fields([&](int type, const QByteArray& name) {
        if (type != 10 || name != "Data")
            return in.pass(type);
        found = true;
        in.fields([&](int kind, const QByteArray& field) {
            if (kind == 3 && field == "DataVersion")
                version = in.number(4);
            else
                in.pass(kind, 1);
        });
    });
    return in.ok && found ? version : -1;
}
