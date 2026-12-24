#include "packpicture.h"

#include <QDataStream>
#include <QFile>
#include <QFileInfo>
#include <QHash>
#include <QPainter>
#include <QtEndian>

#include <algorithm>
#include <cmath>
#include <memory>
#include <vector>

#include <zlib.h>

#include "util/fs.h"

namespace {
constexpr quint32 kMark = 0x41545750;
constexpr quint16 kNothing = 0xFFFF;
constexpr int kLargest = 64;        // a block is about this many points wide at most

// ---- Files of a pack, by name ----

class Files {
public:
    explicit Files(const QString& path) : file(path), root(QFileInfo(path).isDir() ? path + QLatin1Char('/') : QString()) {
        if (!root.isEmpty() || !file.open(QIODevice::ReadOnly))
            return;
        length = file.size();
        data = length >= 22 ? file.map(0, length) : nullptr;
        if (!data)
            return;
        qint64 end = length - 22;
        const qint64 last = std::max<qint64>(0, end - 65535);
        while (end > last && qFromLittleEndian<quint32>(data + end) != 0x06054b50)
            --end;
        if (qFromLittleEndian<quint32>(data + end) != 0x06054b50)
            return;
        for (qint64 at = qFromLittleEndian<quint32>(data + end + 16); at + 46 <= end && qFromLittleEndian<quint32>(data + at) == 0x02014b50;) {
            const int name = qFromLittleEndian<quint16>(data + at + 28), extra = qFromLittleEndian<quint16>(data + at + 30), note = qFromLittleEndian<quint16>(data + at + 32);
            if (at + 46 + name > end)
                break;
            const char* text = reinterpret_cast<const char*>(data + at + 46);
            if (name > kStart.size() && !memcmp(text, kStart.constData(), size_t(kStart.size())))
                entries.insert(QByteArray(text + kStart.size(), name - int(kStart.size())),
                               {qFromLittleEndian<quint32>(data + at + 42), qFromLittleEndian<quint32>(data + at + 20), qFromLittleEndian<quint32>(data + at + 24), qFromLittleEndian<quint16>(data + at + 10)});
            at += 46 + name + extra + note;
        }
    }

    // A picture under assets/minecraft/textures, or nothing.
    QImage picture(const QByteArray& name) const {
        QByteArray bytes;
        if (!root.isEmpty()) {
            QFile one(root + QLatin1String(kStart) + QString::fromUtf8(name) + QLatin1String(".png"));
            if (one.open(QIODevice::ReadOnly) && one.size() < kMost)
                bytes = one.readAll();
        } else {
            bytes = unpack(name + ".png");
        }
        return bytes.isEmpty() ? QImage() : QImage::fromData(bytes, "PNG");
    }

private:
    struct Entry { quint32 at, packed, size; quint16 method; };
    static constexpr qint64 kMost = 32 << 20;
    static const QByteArray kStart;

    QByteArray unpack(const QByteArray& name) const {
        const auto e = entries.constFind(name);
        if (e == entries.constEnd() || e->size > kMost || qint64(e->at) + 30 > length)
            return {};
        const qint64 at = qint64(e->at) + 30 + qFromLittleEndian<quint16>(data + e->at + 26) + qFromLittleEndian<quint16>(data + e->at + 28);
        if (at + qint64(e->packed) > length)
            return {};
        if (e->method == 0)
            return QByteArray(reinterpret_cast<const char*>(data + at), int(e->packed));
        if (e->method != 8)
            return {};
        QByteArray out(int(e->size), Qt::Uninitialized);
        z_stream stream{};
        if (inflateInit2(&stream, -MAX_WBITS) != Z_OK)
            return {};
        stream.next_in = const_cast<Bytef*>(data + at);
        stream.avail_in = e->packed;
        stream.next_out = reinterpret_cast<Bytef*>(out.data());
        stream.avail_out = e->size;
        const int result = inflate(&stream, Z_FINISH);
        inflateEnd(&stream);
        return result == Z_STREAM_END ? out : QByteArray();
    }

    QFile file;
    QString root;
    const uchar* data = nullptr;
    qint64 length = 0;
    QHash<QByteArray, Entry> entries;
};
const QByteArray Files::kStart("assets/minecraft/textures/");

using Stack = std::vector<std::unique_ptr<Files>>;

// By the name since 1.13 or the one before, whichever the strongest pack has.
QImage texture(const Stack& stack, const QByteArray& now, const QByteArray& then, bool* old = nullptr) {
    for (const auto& files : stack)
        for (int k = 0; k < 2; ++k) {
            const QImage image = files->picture(k ? then : now);
            if (image.isNull())
                continue;
            if (old)
                *old = k;
            return image;
        }
    return {};
}

// ---- The recipe ----

struct Texture { QByteArray now, then; };
struct Face {
    quint8 texture, tint, side, kind;
    float map[9];
    float corner[4][5];     // u, v, light
};
struct Recipe {
    int width = 0, height = 0, fine = 1, depth = 0;
    float sun[3], from[3];
    std::vector<Texture> textures;
    std::vector<Face> faces;
    std::vector<quint16> seen;      // depth pictures, one behind the other
    std::vector<quint8> shade;
};

const Recipe& recipe() {
    static const Recipe made = [] {
        Recipe r;
        QFile file(QStringLiteral(":/res/packpicture.bin"));
        if (!file.open(QIODevice::ReadOnly))
            return r;
        const QByteArray body = qUncompress(file.readAll());
        QDataStream in(body);
        in.setByteOrder(QDataStream::LittleEndian);
        in.setFloatingPointPrecision(QDataStream::SinglePrecision);
        quint32 mark = 0;
        quint16 width = 0, height = 0, fine = 0, textures = 0, faces = 0, depth = 0;
        in >> mark >> width >> height >> fine >> textures >> faces >> depth;
        if (mark != kMark)
            return r;
        for (float& v : r.sun) in >> v;
        for (float& v : r.from) in >> v;
        for (int i = 0; i < textures; ++i) {
            Texture t;
            quint8 holes;
            in >> t.now >> t.then >> holes;
            t.now.prepend("block/");
            t.then.prepend("blocks/");
            r.textures.push_back(t);
        }
        for (int i = 0; i < faces; ++i) {
            Face f;
            in >> f.texture >> f.tint >> f.side >> f.kind;
            for (float& v : f.map) in >> v;
            for (auto& c : f.corner) for (float& v : c) in >> v;
            r.faces.push_back(f);
        }
        const size_t points = size_t(width) * fine * size_t(height) * fine;
        const qint64 at = in.device()->pos();
        if (in.status() != QDataStream::Ok || body.size() != at + qint64(points * (size_t(depth) * 2 + 1)))
            return Recipe();
        const uchar* p = reinterpret_cast<const uchar*>(body.constData()) + at;
        r.seen.resize(points * depth);
        const size_t line = size_t(width) * fine;
        for (int d = 0; d < depth; ++d, p += points * 2)
            for (size_t i = 0; i < points; ++i) {
                quint16& v = r.seen[size_t(d) * points + i];
                v = quint16(p[i] | p[points + i] << 8);
                if (i % line)
                    v = quint16(v + r.seen[size_t(d) * points + i - 1]);
            }
        r.shade.assign(p, p + points);
        r.width = width;
        r.height = height;
        r.fine = fine;
        r.depth = depth;
        return r;
    }();
    return made;
}

struct Pixels { int size = 0; std::vector<float> rgba; bool old = false; };

const float* linear() {
    static const std::vector<float> table = [] { std::vector<float> t; for (int i = 0; i < 256; ++i) t.push_back(std::pow(float(i) / 255, 2.2f)); return t; }();
    return table.data();
}

Pixels pixels(QImage image, bool old) {
    Pixels p;
    p.old = old;
    if (image.isNull()) {           // the game's own sign for a missing texture
        image = QImage(2, 2, QImage::Format_ARGB32);
        for (int i = 0; i < 4; ++i) image.setPixel(i % 2, i / 2, (i == 0 || i == 3) ? 0xFFF800F8 : 0xFF000000);
    }
    // Of an animated one the first picture.
    image = image.copy(0, 0, image.width(), std::min(image.width(), image.height()));
    if (image.width() > kLargest || image.width() != image.height())
        image = image.scaled(std::min(kLargest, image.width()), std::min(kLargest, image.width()), Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
    image = image.convertToFormat(QImage::Format_ARGB32);
    p.size = image.width();
    p.rgba.reserve(size_t(p.size) * size_t(p.size) * 4);
    for (int y = 0; y < p.size; ++y) {
        const QRgb* line = reinterpret_cast<const QRgb*>(image.constScanLine(y));
        for (int x = 0; x < p.size; ++x)
            p.rgba.insert(p.rgba.end(), {linear()[qRed(line[x])], linear()[qGreen(line[x])], linear()[qBlue(line[x])], float(qAlpha(line[x])) / 255});
    }
    return p;
}

// Grass and leaves of a plain, from the pack's color maps.
void climate(const Stack& stack, const char* map, const QColor& otherwise, float* to) {
    const QImage image = texture(stack, QByteArray("colormap/") + map, QByteArray("colormap/") + map);
    const QColor c = image.width() < 256 || image.height() < 256 ? otherwise : image.pixelColor(50, 173);
    to[0] = linear()[c.red()]; to[1] = linear()[c.green()]; to[2] = linear()[c.blue()];
}

// ---- Hotbar, hearts and things to hold ----

void items(QPainter& painter, const Stack& stack, int width, int height) {
    const int s = std::max(1, height / 180), x = width / 2 - 91 * s, y = height - 27 * s;
    auto whole = [&](const char* name, QRectF to) {
        const QImage image = texture(stack, name, {});
        if (!image.isNull()) painter.drawImage(to, image);
        return !image.isNull();
    };
    // The strongest pack that has either form of the bar decides which one is drawn.
    bool old = false;
    const QImage bar = texture(stack, "gui/sprites/hud/hotbar", "gui/widgets", &old);
    if (!old && !bar.isNull()) {
        painter.drawImage(QRectF(x, y, 182 * s, 22 * s), bar);
        whole("gui/sprites/hud/hotbar_selection", QRectF(x - s, y - s, 24 * s, 23 * s));
        for (int i = 0; i < 10; ++i) {
            const QRectF heart(x + i * 8 * s, y - 13 * s, 9 * s, 9 * s), food(x + (173 - i * 8) * s, y - 13 * s, 9 * s, 9 * s);
            whole("gui/sprites/hud/heart/container", heart);
            whole("gui/sprites/hud/heart/full", heart);
            whole("gui/sprites/hud/food_empty", food);
            whole("gui/sprites/hud/food_full", food);
        }
    } else if (!bar.isNull()) {
        const QImage icons = texture(stack, {}, "gui/icons");
        auto part = [&](const QImage& sheet, QRectF from, QRectF to) {
            const double k = sheet.width() / 256.;
            if (!sheet.isNull()) painter.drawImage(to, sheet, QRectF(from.x() * k, from.y() * k, from.width() * k, from.height() * k));
        };
        part(bar, {0, 0, 182, 22}, QRectF(x, y, 182 * s, 22 * s));
        part(bar, {0, 22, 24, 24}, QRectF(x - s, y - s, 24 * s, 24 * s));
        for (int i = 0; i < 10; ++i) {
            const QRectF heart(x + i * 8 * s, y - 13 * s, 9 * s, 9 * s), food(x + (173 - i * 8) * s, y - 13 * s, 9 * s, 9 * s);
            part(icons, {16, 0, 9, 9}, heart);
            part(icons, {52, 0, 9, 9}, heart);
            part(icons, {16, 27, 9, 9}, food);
            part(icons, {52, 27, 9, 9}, food);
        }
    }
    const char* const things[][2] = {{"diamond_sword", "diamond_sword"}, {"fishing_rod", "fishing_rod_uncast"}, {"bow", "bow_standby"}, {"golden_apple", "apple_golden"}, {"ender_pearl", "ender_pearl"},
                                     {"diamond_pickaxe", "diamond_pickaxe"}, {"iron_axe", "iron_axe"}, {"cooked_beef", "beef_cooked"}, {"arrow", "arrow"}};
    for (int i = 0; i < 9; ++i) {
        const QImage image = texture(stack, QByteArray("item/") + things[i][0], QByteArray("items/") + things[i][1]);
        const QRectF to(x + (3 + i * 20) * s, y + 3 * s, 16 * s, 16 * s);
        if (image.isNull()) continue;
        painter.setRenderHint(QPainter::SmoothPixmapTransform, image.width() > to.width());
        painter.drawImage(to, image, QRectF(0, 0, image.width(), image.width()));
    }
}
}

QStringList PackPicture::games(const QString& version, bool old) {
    QStringList found;
    const QString classic = QStringLiteral("1.8.9");
    for (const QString& id : old ? QStringList{classic, version} : QStringList{version, classic}) {
        const QString jar = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/home/AppData/Roaming/.minecraft/versions/%1/%1.jar").arg(id));
        if (!found.contains(jar) && QFileInfo::exists(jar))
            found << jar;
    }
    return found;
}

QSize PackPicture::size() { return QSize(recipe().width, recipe().height); }

QImage PackPicture::make(const QStringList& packs, const QStringList& games) {
    const Recipe& r = recipe();
    if (!r.width)
        return {};
    Stack stack;
    for (const QStringList& list : {packs, games})
        for (const QString& path : list)
            stack.push_back(std::make_unique<Files>(path));

    std::vector<Pixels> textures;
    for (const Texture& t : r.textures) {
        bool old = false;
        const QImage image = texture(stack, t.now, t.then, &old);
        textures.push_back(pixels(image, old));
    }
    float dyes[4][3] = {{1, 1, 1}, {1, 1, 1}, {1, 1, 1}, {}};
    climate(stack, "grass", QColor(0x91, 0xBD, 0x59), dyes[1]);
    climate(stack, "foliage", QColor(0x77, 0xAB, 0x2F), dyes[2]);
    const QColor water(0x3F, 0x76, 0xE4);       // gray and dyed since 1.13, blue by itself before
    dyes[3][0] = linear()[water.red()]; dyes[3][1] = linear()[water.green()]; dyes[3][2] = linear()[water.blue()];

    // Sky, light at the horizon.
    const float skyLow[3] = {.42f, .56f, .72f}, skyHigh[3] = {.17f, .32f, .60f};
    static const float slopes[7][3] = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, .55f, 0}};
    static const std::vector<uchar> bright = [] { std::vector<uchar> t(4097); for (int i = 0; i <= 4096; ++i) t[size_t(i)] = uchar(std::pow(i / 4096.f, 1 / 2.2f) * 255 + .5f); return t; }();

    const int across = r.width * r.fine, down = r.height * r.fine;
    const size_t points = size_t(across) * size_t(down);
    QImage image(r.width, r.height, QImage::Format_ARGB32_Premultiplied);
    std::vector<float> row(size_t(r.width) * 3);
    for (int y = 0; y < down; ++y) {
        if (y % r.fine == 0)
            std::fill(row.begin(), row.end(), 0.f);
        const float height = float(y) / float(down);
        for (int x = 0; x < across; ++x) {
            const size_t me = size_t(y) * size_t(across) + size_t(x);
            float sum[3] = {0, 0, 0}, left = 1;
            for (int d = 0; d < r.depth && left > .02f; ++d) {
                const quint16 id = r.seen[size_t(d) * points + me];
                if (id == kNothing)
                    break;
                const Face& f = r.faces[id];
                const Pixels& t = textures[f.texture];
                const float px = float(x) + .5f, py = float(y) + .5f, w = 1 / (f.map[6] * px + f.map[7] * py + f.map[8]);
                const float u = (f.map[0] * px + f.map[1] * py + f.map[2]) * w, v = (f.map[3] * px + f.map[4] * py + f.map[5]) * w;
                const int tx = std::min(t.size - 1, std::max(0, int(u * float(t.size)))), ty = std::min(t.size - 1, std::max(0, int(v * float(t.size))));
                const float* c = &t.rgba[(size_t(ty) * size_t(t.size) + size_t(tx)) * 4];
                if (c[3] < .1f)
                    continue;
                // Light between the face's corners.
                const float (*k)[5] = f.corner;
                const float ax = k[1][0] - k[0][0], ay = k[1][1] - k[0][1], bx = k[3][0] - k[0][0], by = k[3][1] - k[0][1];
                const float s = std::min(1.f, std::max(0.f, ((u - k[0][0]) * ax + (v - k[0][1]) * ay) / std::max(1e-6f, ax * ax + ay * ay)));
                const float q = std::min(1.f, std::max(0.f, ((u - k[0][0]) * bx + (v - k[0][1]) * by) / std::max(1e-6f, bx * bx + by * by)));
                const float* n = slopes[f.side];
                const float sunny = std::max(0.f, n[0] * r.from[0] + n[1] * r.from[1] + n[2] * r.from[2]) * float(r.shade[me]) / 252;
                const float* dye = dyes[f.tint == 3 && t.old ? 0 : f.tint];
                const float cover = c[3] > .95f ? 1.f : c[3];
                for (int e = 0; e < 3; ++e) {
                    const float light = (k[0][2 + e] * (1 - s) + k[1][2 + e] * s) * (1 - q) + (k[3][2 + e] * (1 - s) + k[2][2 + e] * s) * q;
                    const float surface = c[e] * dye[e];
                    sum[e] += left * cover * (surface * (light + r.sun[e] * sunny) + (f.kind & 1 ? surface * surface * 2.6f : 0));
                }
                left *= 1 - cover;
            }
            float* to = &row[size_t(x / r.fine) * 3];
            for (int e = 0; e < 3; ++e) {
                const float c = (sum[e] + left * (skyHigh[e] + (skyLow[e] - skyHigh[e]) * std::min(1.f, height * 1.3f)) * 1.25f) * .8f, c2 = c * c;
                to[e] += c / std::sqrt(std::sqrt(1 + c2 * c2));
            }
        }
        if (y % r.fine == r.fine - 1) {
            QRgb* line = reinterpret_cast<QRgb*>(image.scanLine(y / r.fine));
            const float part = 4096.f / float(r.fine * r.fine);
            for (int x = 0; x < r.width; ++x)
                line[x] = qRgb(bright[size_t(std::min(4096.f, row[size_t(x) * 3] * part))], bright[size_t(std::min(4096.f, row[size_t(x) * 3 + 1] * part))], bright[size_t(std::min(4096.f, row[size_t(x) * 3 + 2] * part))]);
        }
    }
    QPainter painter(&image);
    items(painter, stack, r.width, r.height);
    return image;
}
