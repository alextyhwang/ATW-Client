#include "packreader.h"

#include <QBuffer>
#include <QCryptographicHash>
#include <QDateTime>
#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QImage>
#include <QImageReader>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QPainter>
#include <QRegularExpression>
#include <QSet>
#include <QSize>
#include <QtEndian>

#include <climits>
#include <zlib.h>

namespace {
constexpr qint64 kMaxDirectory = 64 * 1024 * 1024;   // about half a million files
constexpr qint64 kMaxMeta = 1024 * 1024;
constexpr qint64 kMaxIcon = 8 * 1024 * 1024;
constexpr int kMaxDescription = 400;
constexpr qint64 kMaxTexture = 4 * 1024 * 1024;
constexpr qint64 kMaxRule = 256 * 1024;
constexpr qint64 kMaxSky = 48 * 1024 * 1024;
constexpr int kLookIcon = 256, kLookPixels = 128, kWidePixels = 1024;
constexpr int kMaxFiles = 100000;        // of one pack; what comes after them is not looked at

quint16 u16(const char* p) { return qFromLittleEndian<quint16>(p); }
quint32 u32(const char* p) { return qFromLittleEndian<quint32>(p); }
quint64 u64(const char* p) { return qFromLittleEndian<quint64>(p); }

QByteArray readAt(QFile& file, qint64 position, qint64 length) {
    if (position < 0 || length < 0 || position > file.size() || !file.seek(position))
        return {};
    return file.read(qMin(length, file.size() - position));
}

struct ZipDirectory {
    qint64 start = 0;
    qint64 size = 0;
    qint64 shift = 0;   // bytes in front of the zip, as in a self-extracting file
};

bool findDirectory(QFile& file, ZipDirectory& directory) {
    // The end record is the last 22 bytes unless the zip has a comment (up to 64 KB).
    for (const qint64 tailSize : {qint64(1024), qint64(22 + 65535)}) {
        const qint64 tailStart = qMax<qint64>(0, file.size() - tailSize);
        const QByteArray tail = readAt(file, tailStart, tailSize);
        for (int i = tail.size() - 22; i >= 0; --i) {
            const char* p = tail.constData() + i;
            if (u32(p) != 0x06054b50 || i + 22 + u16(p + 20) > tail.size())
                continue;
            quint64 size = u32(p + 12), offset = u32(p + 16);
            qint64 end = tailStart + i;
            if (u16(p + 10) == 0xFFFF || size == 0xFFFFFFFF || offset == 0xFFFFFFFF) {
                const QByteArray locator = readAt(file, end - 20, 20);
                if (locator.size() == 20 && u32(locator.constData()) == 0x07064b50) {
                    const quint64 at = u64(locator.constData() + 8);
                    const QByteArray record = at < quint64(file.size()) ? readAt(file, qint64(at), 56) : QByteArray();
                    if (record.size() < 56 || u32(record.constData()) != 0x06064b50)
                        return false;
                    size = u64(record.constData() + 40);
                    offset = u64(record.constData() + 48);
                    end = qint64(at);
                }
            }
            if (size > quint64(end) || offset > quint64(end))
                return false;
            directory.size = qint64(size);
            directory.start = end - directory.size;
            directory.shift = directory.start - qint64(offset);
            return directory.shift >= 0;
        }
        if (tailStart == 0)
            break;
    }
    return false;
}

struct ZipContents {
    PackFile meta;
    PackFile icon;
    bool assets = false;
    bool data = false;
    QByteArray identity;
    QVector<PackFile> files;            // everything below assets/
};

// Walks the directory in small pieces. The digest covers every name, size and checksum
// in it, so equal digests mean equal contents without reading them.
bool readDirectory(QFile& file, const ZipDirectory& directory, ZipContents& contents) {
    if (directory.size > kMaxDirectory || !file.seek(directory.start))
        return false;
    QCryptographicHash digest(QCryptographicHash::Md5);
    QByteArray buffer;
    qint64 left = directory.size;
    int at = 0;
    auto need = [&](int bytes) {
        if (buffer.size() - at >= bytes)
            return true;
        buffer.remove(0, at);
        at = 0;
        const QByteArray more = file.read(qMin<qint64>(left, qMax(128 * 1024, bytes)));
        left -= more.size();
        digest.addData(more);
        buffer += more;
        return buffer.size() >= bytes;
    };
    while (need(46)) {
        const char* p = buffer.constData() + at;
        if (u32(p) != 0x02014b50)
            return false;
        const int nameLength = u16(p + 28);
        const int extraLength = u16(p + 30);
        const int total = 46 + nameLength + extraLength + u16(p + 32);
        if (!need(total))
            return false;
        p = buffer.constData() + at;
        const QByteArray name = QByteArray::fromRawData(p + 46, nameLength);
        PackFile* wanted = name == "pack.mcmeta" ? &contents.meta : name == "pack.png" ? &contents.icon : nullptr;
        if (!wanted && name.startsWith("assets/")) {
            contents.assets = true;
            if (!name.endsWith('/') && contents.files.size() < kMaxFiles) {
                contents.files.append(PackFile());
                wanted = &contents.files.last();
            }
        } else if (!contents.data && name.startsWith("data/")) {
            contents.data = true;
        }
        if (wanted) {
            wanted->name = QByteArray(p + 46, nameLength);
            wanted->flags = u16(p + 8);
            wanted->method = u16(p + 10);
            wanted->crc = u32(p + 16);
            wanted->packed = u32(p + 20);
            wanted->full = u32(p + 24);
            wanted->offset = qint64(u32(p + 42)) + directory.shift;
        }
        at += total;
    }
    if (left > 0)
        return false;
    contents.identity = digest.result();
    return true;
}

QByteArray unpack(QFile& file, const PackFile& entry, qint64 limit) {
    if (entry.offset < 0 || (entry.flags & 1) || entry.full > quint64(limit) || entry.packed > quint64(limit) + 65536)
        return {};
    const QByteArray header = readAt(file, entry.offset, 30);
    if (header.size() < 30 || u32(header.constData()) != 0x04034b50)
        return {};
    // The place can be one remembered from a file that has been replaced since.
    if (readAt(file, entry.offset + 30, u16(header.constData() + 26)) != entry.name)
        return {};
    QByteArray packed = readAt(file, entry.offset + 30 + u16(header.constData() + 26) + u16(header.constData() + 28),
                               qint64(entry.packed));
    if (entry.method == 0)
        return packed;
    if (entry.method != 8 || entry.full == 0)
        return {};
    // The output is as large as the directory says and never grows.
    QByteArray full(int(entry.full), Qt::Uninitialized);
    z_stream stream{};
    if (inflateInit2(&stream, -MAX_WBITS) != Z_OK)
        return {};
    stream.next_in = reinterpret_cast<Bytef*>(packed.data());
    stream.avail_in = uInt(packed.size());
    stream.next_out = reinterpret_cast<Bytef*>(full.data());
    stream.avail_out = uInt(full.size());
    const int result = inflate(&stream, Z_FINISH);
    full.truncate(int(stream.total_out));
    inflateEnd(&stream);
    return result == Z_STREAM_END ? full : QByteArray();
}

QByteArray readSmall(const QString& path, qint64 limit) {
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly) || file.size() > limit)
        return {};
    return file.readAll();
}

// Newer descriptions can be text components: an object, or a list of them.
QString componentText(const QJsonValue& value, int depth = 0) {
    if (value.isString())
        return value.toString();
    QString text;
    if (depth > 8)
        return text;
    if (value.isArray()) {
        for (const QJsonValue& part : value.toArray())
            text += componentText(part, depth + 1);
    } else if (value.isObject()) {
        const QJsonObject object = value.toObject();
        text = object.value(QStringLiteral("text")).toString();
        text += componentText(object.value(QStringLiteral("extra")), depth + 1);
    }
    return text;
}

// A format is a number, or [major, minor] since 1.21.9.
int formatNumber(const QJsonValue& value, int fallback) {
    const QJsonValue number = value.isArray() ? value.toArray().first() : value;
    if (!number.isDouble())
        return fallback;
    const double format = number.toDouble();
    return format >= 1 && format < INT_MAX ? int(format) : fallback;
}

void parseMeta(const QByteArray& bytes, PackInfo& pack) {
    pack.state = PackInfo::State::Damaged;
    // Bad UTF-8 becomes a placeholder character here, as it does in the game.
    QString text = QString::fromUtf8(bytes);
    if (text.startsWith(QChar(0xFEFF)))
        text.remove(0, 1);
    const QJsonObject section = QJsonDocument::fromJson(text.toUtf8()).object().value(QStringLiteral("pack")).toObject();
    bool described = false;
    if (!section.isEmpty()) {
        pack.format = formatNumber(section.value(QStringLiteral("pack_format")), 0);
        const QJsonValue description = section.value(QStringLiteral("description"));
        described = !description.isUndefined() && !description.isNull();
        pack.description = componentText(description);
        pack.minFormat = pack.maxFormat = pack.format;
        const QJsonValue range = section.value(QStringLiteral("supported_formats"));
        if (range.isArray() && range.toArray().size() == 2) {
            pack.minFormat = formatNumber(range.toArray().at(0), pack.minFormat);
            pack.maxFormat = formatNumber(range.toArray().at(1), pack.maxFormat);
        } else if (range.isObject()) {
            pack.minFormat = formatNumber(range.toObject().value(QStringLiteral("min_inclusive")), pack.minFormat);
            pack.maxFormat = formatNumber(range.toObject().value(QStringLiteral("max_inclusive")), pack.maxFormat);
        }
        pack.minFormat = formatNumber(section.value(QStringLiteral("min_format")), pack.minFormat);
        pack.maxFormat = qMax(pack.minFormat, formatNumber(section.value(QStringLiteral("max_format")), pack.maxFormat));
    } else {
        // Minecraft forgives comments, line breaks in strings and trailing commas; Qt does not.
        static const QRegularExpression format(QStringLiteral("\"pack_format\"\\s*:\\s*(\\d{1,6})"));
        static const QRegularExpression description(QStringLiteral("\"description\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\""));
        pack.format = pack.minFormat = pack.maxFormat = format.match(text).captured(1).toInt();
        const QRegularExpressionMatch match = description.match(text);
        described = match.hasMatch();
        QString raw = match.captured(1);
        raw.replace(QLatin1Char('\n'), QLatin1String("\\n")).remove(QLatin1Char('\r')).replace(QLatin1Char('\t'), QLatin1Char(' '));
        pack.description = QJsonDocument::fromJson("[\"" + raw.toUtf8() + "\"]").array().first().toString();
    }
    pack.description = pack.description.left(kMaxDescription).simplified();
    if (pack.minFormat > 0)
        pack.state = PackInfo::State::Ready;
    pack.listed = pack.format > 0 && described;
}

QByteArray smallIcon(QByteArray png, int pixels) {
    if (png.size() < 33 || !png.startsWith("\x89PNG\r\n\x1a\n"))
        return {};
    const quint32 width = qFromBigEndian<quint32>(png.constData() + 16);
    const quint32 height = qFromBigEndian<quint32>(png.constData() + 20);
    // Interlaced images are decoded whole before they are scaled, others line by line.
    const quint32 limit = png.at(28) ? 1024 : 4096;
    if (!width || !height || width > limit || height > limit)
        return {};
    QBuffer input(&png);
    QImageReader reader(&input, "png");
    if (width > quint32(pixels) || height > quint32(pixels))
        reader.setScaledSize(QSize(pixels, pixels));
    const QImage image = reader.read();
    if (image.isNull())
        return {};
    QByteArray result;
    QBuffer output(&result);
    image.convertToFormat(QImage::Format_ARGB32).save(&output, "png");
    return result;
}

void readZip(PackInfo& pack, int iconPixels) {
    QFile file(pack.path);
    ZipDirectory directory;
    ZipContents contents;
    if (!file.open(QIODevice::ReadOnly) || !findDirectory(file, directory)
            || !readDirectory(file, directory, contents) || contents.meta.offset < 0 || (contents.data && !contents.assets))
        return;
    pack.identity = contents.identity;
    parseMeta(unpack(file, contents.meta, kMaxMeta), pack);
    pack.iconFile = contents.icon;
    pack.icon = smallIcon(unpack(file, contents.icon, kMaxIcon), iconPixels);
    pack.kind = PackKind::of(std::move(contents.files), pack.minFormat, [&](const PackFile& entry) { return unpack(file, entry, kMaxRule); });
}

void readFolder(PackInfo& pack, int iconPixels) {
    const QDir dir(pack.path);
    if (dir.exists(QStringLiteral("data")) && !dir.exists(QStringLiteral("assets")))
        return;
    const QByteArray meta = readSmall(dir.filePath(QStringLiteral("pack.mcmeta")), kMaxMeta);
    const QByteArray icon = readSmall(dir.filePath(QStringLiteral("pack.png")), kMaxIcon);
    parseMeta(meta, pack);
    pack.iconFile.name = "pack.png";
    pack.icon = smallIcon(icon, iconPixels);
    // Comparing every file would be slow; the same name, text and icon is the same pack.
    QCryptographicHash digest(QCryptographicHash::Md5);
    digest.addData(pack.fileName().toUtf8());
    digest.addData(meta);
    digest.addData(icon);
    pack.identity = "folder" + digest.result();
    QVector<PackFile> files;
    const int root = int(pack.path.size()) + 1;
    for (QDirIterator it(dir.filePath(QStringLiteral("assets")), QDir::Files, QDirIterator::Subdirectories); it.hasNext() && files.size() < kMaxFiles;) {
        PackFile file;
        file.name = it.next().mid(root).toUtf8();
        files.append(file);
    }
    pack.kind = PackKind::of(std::move(files), pack.minFormat, [&](const PackFile& file) { return readSmall(dir.filePath(QString::fromUtf8(file.name)), kMaxRule); });
}

QByteArray saved(const QImage& image) {
    QByteArray result;
    QBuffer output(&result);
    image.save(&output, "png");
    return result;
}

// Width and height from the file's first bytes, or nothing if it is no picture.
QSize pictureSize(const QByteArray& png) {
    if (png.size() < 33 || !png.startsWith("\x89PNG\r\n\x1a\n"))
        return {};
    const quint32 width = qFromBigEndian<quint32>(png.constData() + 16), height = qFromBigEndian<quint32>(png.constData() + 20);
    return width && height && width <= 16384 && height <= 65536 ? QSize(int(width), int(height)) : QSize();
}

// Nothing to see: empty, all in one color, or the black and pink squares that stand for a missing texture.
bool blank(const QImage& image, bool oneColor) {
    bool same = true, missing = true;
    int visible = 0;
    const QRgb first = image.pixel(0, 0);
    for (int y = 0; y < image.height(); ++y) {
        const QRgb* line = reinterpret_cast<const QRgb*>(image.constScanLine(y));
        for (int x = 0; x < image.width(); ++x) {
            const QRgb pixel = line[x];
            same = same && pixel == first;
            const bool pink = qRed(pixel) > 240 && qGreen(pixel) < 8 && qBlue(pixel) > 240, black = qRed(pixel) < 8 && qGreen(pixel) < 8 && qBlue(pixel) < 8;
            visible += qAlpha(pixel) > 16;
            missing = missing && qAlpha(pixel) == 255 && (pink || black);
        }
    }
    return visible * 40 < image.width() * image.height() || missing || (oneColor && same);
}

// The front of a player's head, with what is above it, if this is a skin: custom items are often heads.
QImage face(const QImage& image, bool sure) {
    const int cell = image.width() / 8;
    if (image.width() < 64 || image.width() % 64 || (image.height() != image.width() && image.height() * 2 != image.width()))
        return {};
    const auto seen = [&](int column, int row) {
        int count = 0;
        for (int i = 0; i < 16; ++i)
            count += qAlpha(image.pixel(column * cell + (i % 4 * 2 + 1) * cell / 8, row * cell + (i / 4 * 2 + 1) * cell / 8)) > 16;
        return count;
    };
    // Nothing is drawn in the corners beside the top of the head.
    if (seen(1, 1) < 12 || (!sure && (seen(0, 0) || seen(3, 0) || seen(4, 0) || seen(7, 0))))
        return {};
    QImage result = image.copy(cell, cell, cell, cell);
    QPainter(&result).drawImage(0, 0, image, 5 * cell, cell, cell, cell);
    return result;
}

// An animation has its pictures below each other; the first is enough. A sheet gets a square around it.
QByteArray smallPicture(const QByteArray& png, bool block, bool sheet, bool skull = false) {
    const QSize size = pictureSize(png);
    if (size.isEmpty() || qint64(size.width()) * size.height() > 16 * 1024 * 1024)
        return {};
    QImage image = QImage::fromData(png, "png").convertToFormat(QImage::Format_ARGB32);
    if (image.isNull())
        return {};
    const int width = image.width(), height = image.height();
    const QImage head = block || sheet ? QImage() : face(image, skull);
    if (!head.isNull()) {
        image = head;
    } else if (height > width && height % width == 0) {
        image = image.copy(0, 0, width, width);
    } else if (height != width) {
        if (!sheet)
            return {};
        const int side = qMax(width, height);
        image = image.copy((width - side) / 2, (height - side) / 2, side, side);
    }
    if (blank(image, !block))
        return {};
    if (image.width() > kLookPixels)
        image = image.scaled(kLookPixels, kLookPixels, Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
    return saved(image);
}

// A sky is a cube laid out in two rows of three; the lower one is what is seen when looking around.
QByteArray skyPicture(QByteArray png) {
    const QSize size = pictureSize(png);
    // Interlaced ones are decoded whole before they are made smaller, others line by line.
    if (size.isEmpty() || qint64(size.width()) * size.height() > (png.at(28) ? 16 : 128) * 1024 * 1024)
        return {};
    const bool cube = size.width() * 2 == size.height() * 3;
    if (!cube && size.width() != size.height() * 2)
        return {};      // the sun or the moon
    QBuffer input(&png);
    QImageReader reader(&input, "png");
    if (size.width() > 2 * kWidePixels)
        reader.setScaledSize({2 * kWidePixels, qMax(1, int(qint64(size.height()) * 2 * kWidePixels / size.width()))});
    QImage image = reader.read().convertToFormat(QImage::Format_ARGB32);
    if (image.isNull())
        return {};
    const int width = cube ? image.height() / 2 * 16 / 9 : image.width() * 8 / 9, height = image.height() / (cube ? 2 : 1);
    image = image.copy((image.width() - width) / 2, image.height() - height, width, height);
    if (blank(image, true))
        return {};
    return saved(image.width() > kWidePixels ? image.scaledToWidth(kWidePixels, Qt::SmoothTransformation) : image);
}

// A page of the interface fills 176 x 166 of its 256 x 256.
QByteArray screenPicture(const QByteArray& png, bool letters) {
    const QSize size = pictureSize(png);
    if (size.isEmpty() || size.width() != size.height() || size.width() > 4096)
        return {};
    QImage image = QImage::fromData(png, "png").convertToFormat(QImage::Format_ARGB32);
    if (image.isNull())
        return {};
    if (!letters)
        image = image.copy(0, 0, image.width() * 176 / 256, image.height() * 166 / 256);
    if (blank(image, true))
        return {};
    return saved(image.width() > kWidePixels ? image.scaledToWidth(kWidePixels, Qt::SmoothTransformation) : image);
}
}

QString PackInfo::fileName() const {
    return path.mid(path.lastIndexOf(QLatin1Char('/')) + 1);
}

bool PackReader::stat(PackInfo& pack) {
    const QFileInfo info(pack.path);
    if (info.isDir()) {
        const QFileInfo meta(pack.path + QStringLiteral("/pack.mcmeta"));
        if (!meta.isFile())
            return false;
        const QFileInfo icon(pack.path + QStringLiteral("/pack.png"));
        pack.folder = true;
        pack.size = meta.size() + (icon.exists() ? icon.size() : 0);
        pack.modified = qMax(meta.lastModified().toMSecsSinceEpoch(),
                             icon.exists() ? icon.lastModified().toMSecsSinceEpoch() : 0);
        return true;
    }
    pack.folder = false;
    pack.size = info.size();
    pack.modified = info.lastModified().toMSecsSinceEpoch();
    return info.isFile() && pack.path.endsWith(QLatin1String(".zip"), Qt::CaseInsensitive);
}

void PackReader::read(PackInfo& pack, int iconPixels) {
    pack.state = PackInfo::State::NotAPack;
    if (pack.folder)
        readFolder(pack, iconPixels);
    else
        readZip(pack, iconPixels);
}

PackLook PackReader::look(const PackInfo& pack, bool classic) {
    using Part = PackPicture::Part;
    PackLook look;
    QFile file(pack.path);
    if (!pack.folder && !file.open(QIODevice::ReadOnly))
        return look;
    const auto contents = [&](const PackFile& entry, qint64 limit) {
        return pack.folder ? readSmall(pack.path + QLatin1Char('/') + QString::fromUtf8(entry.name), limit) : unpack(file, entry, limit);
    };
    look.icon = smallIcon(contents(pack.iconFile, kMaxIcon), kLookIcon);

    const auto pictures = [&](Part part, bool old, int count, QVector<QByteArray>& to) {
        QSet<QByteArray> seen;
        for (const PackPicture& each : pack.kind.pictures) {
            if (to.size() >= count)
                return;
            if (each.part != part || each.classic != old || seen.contains(each.file.name))
                continue;
            seen.insert(each.file.name);
            const QByteArray picture = smallPicture(contents(each.file, kMaxTexture), part == Part::Block, part == Part::Sheet, each.file.name.contains("skull"));
            if (!picture.isEmpty() && !to.contains(picture))
                to << picture;
        }
    };
    pictures(Part::Special, false, PackLook::kSpecial, look.items);
    pictures(Part::Special, true, PackLook::kSpecial, look.items);
    if (look.items.isEmpty())
        pictures(Part::Sheet, false, PackLook::kSpecial, look.items);
    const bool special = !look.items.isEmpty();
    // Many packs are not made for the version that runs, and are still used there.
    for (const bool old : {classic, !classic}) {
        if (look.blocks.isEmpty())
            pictures(Part::Block, old, PackLook::kBlocks, look.blocks);
        if (!special && look.items.isEmpty())
            pictures(Part::Item, old, PackLook::kSpecial, look.items);
    }
    if (!special && !look.blocks.isEmpty())
        look.items = look.items.mid(0, PackLook::kItems);
    for (const PackPicture& each : pack.kind.pictures) {
        if (!look.wide.isEmpty() || (each.part != Part::Sky && each.part != Part::Screen))
            continue;
        const bool sky = each.part == Part::Sky;
        look.wide = sky ? skyPicture(contents(each.file, kMaxSky)) : screenPicture(contents(each.file, kMaxTexture), each.file.name.contains("/font/"));
        // A pack with only the sun and the moon.
        if (sky && look.wide.isEmpty() && look.items.size() < PackLook::kItems) {
            const QByteArray picture = smallPicture(contents(each.file, kMaxTexture), false, true);
            if (!picture.isEmpty())
                look.items << picture;
        }
    }
    if (!look.wide.isEmpty())
        look.items.clear();
    return look;
}

qint64 PackReader::size(const PackInfo& pack) {
    if (!pack.folder)
        return QFileInfo(pack.path).size();
    qint64 bytes = 0;
    int files = 0;
    for (QDirIterator it(pack.path, QDir::Files | QDir::Hidden, QDirIterator::Subdirectories); it.hasNext() && ++files < 200000;) {
        it.next();
        bytes += it.fileInfo().size();
    }
    return bytes;
}

QString PackText::displayName(const QString& fileName) {
    QString name = fileName;
    if (name.endsWith(QLatin1String(".zip"), Qt::CaseInsensitive))
        name.chop(4);
    // A color code saved as UTF-8 and read back as Windows text.
    name.replace(QStringLiteral("\u00c2\u00a7"), QStringLiteral("\u00a7"));
    int start = 0;
    while (start < name.size() && (name[start] == QLatin1Char('!') || name[start].isSpace()))
        ++start;
    name = name.mid(start).trimmed();
    return plain(name).trimmed().isEmpty() ? fileName : name;
}

QString PackText::plain(const QString& text) {
    QString result;
    result.reserve(text.size());
    for (int i = 0; i < text.size(); ++i) {
        if (text[i] == QChar(0xA7))
            ++i;
        else
            result += text[i];
    }
    return result;
}
