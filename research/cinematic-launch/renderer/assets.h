// Prototype. Reads block models and textures out of the player's own client.jar and of resource packs laid over it.
// Nothing of Minecraft is part of this program. Written from the public description of the formats (minecraft.wiki: Model,
// Blockstates definition, Pack.mcmeta), no code taken from other projects.
#pragma once
#include <QByteArray>
#include <QDir>
#include <QFile>
#include <QHash>
#include <QImage>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QMap>
#include <QMatrix4x4>
#include <QStringList>
#include <QVector3D>
#include <QtEndian>
#include <cmath>
#include <memory>
#include <vector>
#include <zlib.h>

struct Source {
    virtual ~Source() = default;
    virtual bool has(const QByteArray& name) const = 0;
    virtual QByteArray get(const QByteArray& name) const = 0;
};

// Only the directory at the end of the file is read; entries are unpacked when asked for.
struct Zip : Source {
    struct Entry { quint32 at, packed, size; quint16 method; };
    mutable QFile file;
    const uchar* data = nullptr;
    qint64 length = 0;
    QHash<QByteArray, Entry> entries;

    explicit Zip(const QString& path) : file(path) {
        if (!file.open(QIODevice::ReadOnly) || (length = file.size()) < 22 || !(data = file.map(0, length))) return;
        qint64 end = length - 22;
        while (end > 0 && end > length - 66000 && qFromLittleEndian<quint32>(data + end) != 0x06054b50) --end;
        if (qFromLittleEndian<quint32>(data + end) != 0x06054b50) return;
        const int count = qFromLittleEndian<quint16>(data + end + 10);
        qint64 at = qFromLittleEndian<quint32>(data + end + 16);
        entries.reserve(count);
        while (at + 46 <= end && qFromLittleEndian<quint32>(data + at) == 0x02014b50) {
            const int name = qFromLittleEndian<quint16>(data + at + 28), extra = qFromLittleEndian<quint16>(data + at + 30), note = qFromLittleEndian<quint16>(data + at + 32);
            if (name > 7 && !memcmp(data + at + 46, "assets/", 7))
                entries.insert(QByteArray(reinterpret_cast<const char*>(data + at + 46), name),
                               {qFromLittleEndian<quint32>(data + at + 42), qFromLittleEndian<quint32>(data + at + 20), qFromLittleEndian<quint32>(data + at + 24), qFromLittleEndian<quint16>(data + at + 10)});
            at += 46 + name + extra + note;
        }
    }
    bool has(const QByteArray& name) const override { return entries.contains(name); }
    QByteArray get(const QByteArray& name) const override {
        const auto e = entries.constFind(name);
        if (e == entries.constEnd() || e->size > 64u << 20 || qint64(e->at) + 30 > length) return {};
        const qint64 at = qint64(e->at) + 30 + qFromLittleEndian<quint16>(data + e->at + 26) + qFromLittleEndian<quint16>(data + e->at + 28);
        if (at + e->packed > length) return {};
        if (e->method == 0) return QByteArray(reinterpret_cast<const char*>(data + at), int(e->packed));
        QByteArray out(int(e->size), Qt::Uninitialized);
        z_stream z{};
        if (inflateInit2(&z, -MAX_WBITS) != Z_OK) return {};
        z.next_in = const_cast<Bytef*>(data + at); z.avail_in = e->packed;
        z.next_out = reinterpret_cast<Bytef*>(out.data()); z.avail_out = e->size;
        const int result = inflate(&z, Z_FINISH);
        inflateEnd(&z);
        return result == Z_STREAM_END ? out : QByteArray();
    }
};
struct Folder : Source {
    QString root;
    explicit Folder(QString path) : root(std::move(path)) {}
    bool has(const QByteArray& name) const override { return QFile::exists(root + '/' + QString::fromUtf8(name)); }
    QByteArray get(const QByteArray& name) const override { QFile f(root + '/' + QString::fromUtf8(name)); return f.open(QIODevice::ReadOnly) ? f.readAll() : QByteArray(); }
};

inline QByteArray gunzip(const QByteArray& in) {
    QByteArray out; char buffer[1 << 16];
    z_stream z{};
    if (inflateInit2(&z, 31) != Z_OK) return {};
    z.next_in = reinterpret_cast<Bytef*>(const_cast<char*>(in.data())); z.avail_in = uInt(in.size());
    int r;
    do { z.next_out = reinterpret_cast<Bytef*>(buffer); z.avail_out = sizeof buffer; r = inflate(&z, Z_NO_FLUSH); out.append(buffer, int(sizeof buffer - z.avail_out)); } while (r == Z_OK);
    inflateEnd(&z);
    return out;
}

enum Side { Down, Up, North, South, West, East, None };
inline QVector3D normalOf(int side) {
    static const QVector3D n[] = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}, {0, 0, 0}};
    return n[side];
}
inline int sideOf(const QVector3D& n) {
    int best = None; float most = .9f;
    for (int i = 0; i < 6; ++i) { const float d = QVector3D::dotProduct(n, normalOf(i)); if (d > most) { most = d; best = i; } }
    return best;
}

struct Quad {
    QVector3D at[4];        // block units, seen from outside: top left, top right, bottom right, bottom left
    QVector2D uv[4];        // 0 to 1
    QVector3D normal;
    int texture = 0;        // index into Assets::textures
    int cull = None, side = None, tint = -1;
    bool shade = true;
};
struct Shape { std::vector<Quad> quads; bool full = false; };

struct Texture { QByteArray name; QImage image; std::vector<int> frames; int ticks = 1, tall = 0; bool blend = false, clear = false, glass = false; QVector3D mean; };

struct Assets {
    std::vector<std::shared_ptr<Source>> sources;       // the first wins
    std::vector<Texture> textures;
    QHash<QByteArray, int> known;
    QHash<QByteArray, QJsonObject> parsed;
    bool old = false;                                   // names from before 1.13
    int fromPack = 0;

    void add(const QString& path) {
        if (QFileInfo(path).isDir()) sources.push_back(std::make_shared<Folder>(path));
        else sources.push_back(std::make_shared<Zip>(path));
    }
    QByteArray get(const QByteArray& name, int* from = nullptr) const {
        for (size_t i = 0; i < sources.size(); ++i)
            if (sources[i]->has(name)) { if (from) *from = int(i); return sources[i]->get(name); }
        return {};
    }
    static QByteArray place(const QByteArray& id, const char* kind, const char* ending) {
        const int colon = id.indexOf(':');
        const QByteArray space = colon < 0 ? QByteArray("minecraft") : id.left(colon);
        return "assets/" + space + '/' + kind + '/' + id.mid(colon + 1) + ending;
    }
    QJsonObject json(const QByteArray& path) {
        const auto found = parsed.constFind(path);
        if (found != parsed.constEnd()) return *found;
        const QJsonObject made = QJsonDocument::fromJson(get(path)).object();
        parsed.insert(path, made);
        return made;
    }

    int texture(const QByteArray& id) {
        const QByteArray name = id.contains(':') ? id : "minecraft:" + id;
        const auto found = known.constFind(name);
        if (found != known.constEnd()) return *found;
        Texture t;
        t.name = name;
        const QByteArray path = place(name, "textures", ".png");
        int from = -1;
        const QByteArray bytes = get(path, &from);
        if (from == 0 && sources.size() > 1) ++fromPack;
        t.image = QImage::fromData(bytes).convertToFormat(QImage::Format_RGBA8888);
        if (t.image.isNull()) {     // the game's own sign for a missing picture
            t.image = QImage(16, 16, QImage::Format_RGBA8888);
            for (int y = 0; y < 16; ++y) for (int x = 0; x < 16; ++x) t.image.setPixelColor(x, y, (x < 8) == (y < 8) ? QColor(248, 0, 248) : QColor(0, 0, 0));
        }
        t.tall = t.image.width();
        const QByteArray meta = from >= 0 && sources[size_t(from)]->has(path + ".mcmeta") ? sources[size_t(from)]->get(path + ".mcmeta") : QByteArray();
        if (!meta.isEmpty()) {
            const QJsonObject a = QJsonDocument::fromJson(meta).object()["animation"].toObject();
            t.ticks = std::max(1, a["frametime"].toInt(1));
            t.blend = a["interpolate"].toBool();
            if (a.contains("height")) t.tall = a["height"].toInt(t.tall);
            const int count = std::max(1, t.image.height() / std::max(1, t.tall));
            for (const QJsonValue f : a["frames"].toArray()) {
                const int index = f.isObject() ? f.toObject()["index"].toInt() : f.toInt(), times = f.isObject() ? std::max(1, f.toObject()["time"].toInt(t.ticks) / t.ticks) : 1;
                for (int k = 0; k < times; ++k) if (index < count) t.frames.push_back(index);
            }
            if (t.frames.empty()) for (int k = 0; k < count; ++k) t.frames.push_back(k);
        }
        if (t.frames.empty()) { t.frames.push_back(0); if (t.image.height() % t.tall) t.tall = t.image.height(); }
        double r = 0, g = 0, b = 0, n = 0;
        for (int y = 0; y < std::min(t.tall, t.image.height()); y += std::max(1, t.tall / 16)) for (int x = 0; x < t.image.width(); x += std::max(1, t.image.width() / 16)) {
            const QRgb c = t.image.pixel(x, y);
            if (qAlpha(c) < 250) t.clear = true;
            if (qAlpha(c) > 10 && qAlpha(c) < 245) t.glass = true;
            if (qAlpha(c) > 100) { r += std::pow(qRed(c) / 255., 2.2); g += std::pow(qGreen(c) / 255., 2.2); b += std::pow(qBlue(c) / 255., 2.2); ++n; }
        }
        if (n > 0) t.mean = QVector3D(float(r / n), float(g / n), float(b / n));
        textures.push_back(t);
        known.insert(name, int(textures.size()) - 1);
        return int(textures.size()) - 1;
    }

    // A model with everything its parents say. Elements come from the nearest that has some.
    struct Model { QJsonArray elements; QHash<QString, QString> textures; bool ok = false; };
    Model model(QByteArray id) {
        Model m;
        for (int depth = 0; depth < 12 && !id.isEmpty() && !id.startsWith("builtin/"); ++depth) {
            const QJsonObject j = json(place(old && !id.contains('/') ? "block/" + id : id, "models", ".json"));
            if (j.isEmpty()) break;
            m.ok = true;
            const QJsonObject t = j["textures"].toObject();
            for (auto i = t.begin(); i != t.end(); ++i)
                if (!m.textures.contains(i.key())) m.textures.insert(i.key(), i.value().isObject() ? i.value().toObject()["sprite"].toString() : i.value().toString());
            if (m.elements.isEmpty()) m.elements = j["elements"].toArray();
            id = j["parent"].toString().toUtf8();
        }
        return m;
    }
    int named(const Model& m, QString name) {
        for (int i = 0; i < 12 && name.startsWith('#'); ++i) name = m.textures.value(name.mid(1), QString());
        return texture(name.toUtf8());
    }

    void addModel(Shape& shape, const QJsonObject& variant) {
        const Model m = model(variant["model"].toString().toUtf8());
        QMatrix4x4 turn;
        turn.rotate(-variant["y"].toDouble(), 0, 1, 0);
        turn.rotate(-variant["x"].toDouble(), 1, 0, 0);
        turn.rotate(-variant["z"].toDouble(), 0, 0, 1);
        const bool lock = variant["uvlock"].toBool();
        auto vec = [](const QJsonValue& v) { const QJsonArray a = v.toArray(); return QVector3D(float(a[0].toDouble()), float(a[1].toDouble()), float(a[2].toDouble())); };
        for (const QJsonValue value : m.elements) {
            const QJsonObject e = value.toObject();
            const QVector3D a = vec(e["from"]), b = vec(e["to"]);
            QMatrix4x4 bend;
            const QJsonObject r = e["rotation"].toObject();
            if (!r.isEmpty()) {
                const QVector3D o = vec(r["origin"]);
                bend.translate(o);
                if (r.contains("axis")) {
                    const QString axis = r["axis"].toString();
                    const QVector3D line(axis == "x", axis == "y", axis == "z");
                    const float angle = float(r["angle"].toDouble());
                    bend.rotate(angle, line);
                    if (r["rescale"].toBool()) { const float s = 1 / std::cos(qDegreesToRadians(angle)); bend.scale(line.x() ? 1 : s, line.y() ? 1 : s, line.z() ? 1 : s); }
                } else {
                    bend.rotate(float(r["z"].toDouble()), 0, 0, 1); bend.rotate(float(r["y"].toDouble()), 0, 1, 0); bend.rotate(float(r["x"].toDouble()), 1, 0, 0);
                }
                bend.translate(-o);
            }
            const QJsonObject faces = e["faces"].toObject();
            static const char* names[] = {"down", "up", "north", "south", "west", "east"};
            for (int side = 0; side < 6; ++side) {
                const QJsonObject f = faces[names[side]].toObject();
                if (f.isEmpty()) continue;
                Quad q;
                const float x0 = a.x(), y0 = a.y(), z0 = a.z(), x1 = b.x(), y1 = b.y(), z1 = b.z();
                float u[4];
                switch (side) {
                case Up:    q.at[0] = {x0, y1, z0}; q.at[1] = {x1, y1, z0}; q.at[2] = {x1, y1, z1}; q.at[3] = {x0, y1, z1}; u[0] = x0; u[1] = z0; u[2] = x1; u[3] = z1; break;
                case Down:  q.at[0] = {x0, y0, z1}; q.at[1] = {x1, y0, z1}; q.at[2] = {x1, y0, z0}; q.at[3] = {x0, y0, z0}; u[0] = x0; u[1] = 16 - z1; u[2] = x1; u[3] = 16 - z0; break;
                case North: q.at[0] = {x1, y1, z0}; q.at[1] = {x0, y1, z0}; q.at[2] = {x0, y0, z0}; q.at[3] = {x1, y0, z0}; u[0] = 16 - x1; u[1] = 16 - y1; u[2] = 16 - x0; u[3] = 16 - y0; break;
                case South: q.at[0] = {x0, y1, z1}; q.at[1] = {x1, y1, z1}; q.at[2] = {x1, y0, z1}; q.at[3] = {x0, y0, z1}; u[0] = x0; u[1] = 16 - y1; u[2] = x1; u[3] = 16 - y0; break;
                case West:  q.at[0] = {x0, y1, z0}; q.at[1] = {x0, y1, z1}; q.at[2] = {x0, y0, z1}; q.at[3] = {x0, y0, z0}; u[0] = z0; u[1] = 16 - y1; u[2] = z1; u[3] = 16 - y0; break;
                default:    q.at[0] = {x1, y1, z1}; q.at[1] = {x1, y1, z0}; q.at[2] = {x1, y0, z0}; q.at[3] = {x1, y0, z1}; u[0] = 16 - z1; u[1] = 16 - y1; u[2] = 16 - z0; u[3] = 16 - y0; break;
                }
                if (f.contains("uv")) { const QJsonArray given = f["uv"].toArray(); for (int i = 0; i < 4; ++i) u[i] = float(given[i].toDouble()); }
                const QVector2D corner[4] = {{u[0], u[1]}, {u[2], u[1]}, {u[2], u[3]}, {u[0], u[3]}};
                const int steps = f["rotation"].toInt() / 90;
                for (int i = 0; i < 4; ++i) q.uv[i] = corner[(i - steps + 8) % 4] / 16;
                for (QVector3D& p : q.at) {
                    p = bend.map(p);
                    p = turn.map(p - QVector3D(8, 8, 8)) / 16 + QVector3D(.5f, .5f, .5f);
                }
                q.normal = QVector3D::crossProduct(q.at[3] - q.at[0], q.at[1] - q.at[0]).normalized();
                q.side = sideOf(q.normal);
                if (lock && q.side < 6)
                    for (int i = 0; i < 4; ++i) {
                        const QVector3D p = q.at[i];
                        switch (q.side) {
                        case Up: q.uv[i] = {p.x(), p.z()}; break;
                        case Down: q.uv[i] = {p.x(), 1 - p.z()}; break;
                        case North: q.uv[i] = {1 - p.x(), 1 - p.y()}; break;
                        case South: q.uv[i] = {p.x(), 1 - p.y()}; break;
                        case West: q.uv[i] = {p.z(), 1 - p.y()}; break;
                        default: q.uv[i] = {1 - p.z(), 1 - p.y()};
                        }
                    }
                if (f.contains("cullface")) {
                    const QString c = f["cullface"].toString();
                    for (int i = 0; i < 6; ++i) if (c == names[i]) q.cull = sideOf(turn.mapVector(normalOf(i)));
                }
                q.tint = f.contains("tintindex") ? f["tintindex"].toInt() : -1;
                q.shade = e["shade"].toBool(true) && !e.contains("shade_direction_override");
                q.texture = named(m, f["texture"].toString());
                shape.quads.push_back(q);
            }
        }
    }

    // "minecraft:lantern[hanging=true]" or, before 1.13, "grass#snowy=false".
    Shape shape(const QByteArray& state) {
        Shape shape;
        QByteArray name = state;
        QMap<QByteArray, QByteArray> has;
        const int bracket = state.indexOf('['), hash = state.indexOf('#');
        const int cut = bracket >= 0 ? bracket : hash;
        if (cut >= 0) {
            name = state.left(cut);
            QByteArray rest = state.mid(cut + 1);
            if (rest.endsWith(']')) rest.chop(1);
            for (const QByteArray& pair : rest.split(',')) if (pair.contains('=')) has.insert(pair.left(pair.indexOf('=')), pair.mid(pair.indexOf('=') + 1)); else if (!pair.isEmpty()) has.insert(pair, {});
        }
        const QJsonObject j = json(place(name, "blockstates", ".json"));
        auto first = [](const QJsonValue& v) { return v.isArray() ? v.toArray()[0].toObject() : v.toObject(); };
        const QJsonObject variants = j["variants"].toObject();
        for (auto i = variants.begin(); i != variants.end(); ++i) {
            bool fits = true;
            for (const QByteArray& pair : i.key().toUtf8().split(',')) {
                if (pair.isEmpty() || pair == "normal") continue;
                const int e = pair.indexOf('=');
                const auto mine = has.constFind(pair.left(e));
                fits &= mine != has.constEnd() ? *mine == pair.mid(e + 1) : pair.mid(e + 1) == "false";
            }
            if (fits) { addModel(shape, first(i.value())); break; }
        }
        for (const QJsonValue part : j["multipart"].toArray()) {
            const QJsonObject o = part.toObject();
            std::function<bool(const QJsonObject&)> when = [&](const QJsonObject& w) {
                if (w.contains("OR")) { for (const QJsonValue v : w["OR"].toArray()) if (when(v.toObject())) return true; return false; }
                if (w.contains("AND")) { for (const QJsonValue v : w["AND"].toArray()) if (!when(v.toObject())) return false; return true; }
                for (auto i = w.begin(); i != w.end(); ++i) if (!i.value().toVariant().toString().toUtf8().split('|').contains(has.value(i.key().toUtf8(), "false"))) return false;
                return true;
            };
            if (when(o["when"].toObject())) addModel(shape, first(o["apply"]));
        }
        // Hides its neighbours when all six sides are whole and without holes.
        int whole = 0;
        for (const Quad& q : shape.quads)
            if (q.cull < 6 && q.cull == q.side && !textures[size_t(q.texture)].clear && qFuzzyIsNull((q.at[0] - q.at[2]).lengthSquared() - 2)) whole |= 1 << q.side;
        shape.full = whole == 63;
        return shape;
    }

    // Grass and leaves in a plain, from the pack's own colour maps.
    QVector3D climate(const char* map, const QVector3D& otherwise) const {
        const QImage image = QImage::fromData(get(QByteArray("assets/minecraft/textures/colormap/") + map + ".png"));
        if (image.width() < 256 || image.height() < 256) return otherwise;
        const QColor c = image.pixelColor(int((1 - .8) * 255), int((1 - .4 * .8) * 255));
        return QVector3D(float(c.redF()), float(c.greenF()), float(c.blueF()));
    }
};
