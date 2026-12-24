// Prototype. A small world of blocks, its baked light, and the mesh made from both.
#pragma once
#include "assets.h"
#include <atomic>
#include <functional>
#include <random>
#include <thread>

inline void everywhere(int count, const std::function<void(int)>& work, int threads = 0) {
    if (!threads) threads = std::max(1, int(std::thread::hardware_concurrency()) - 2);
    std::atomic<int> next{0};
    std::vector<std::thread> crew;
    for (int t = 0; t < threads; ++t) crew.emplace_back([&] { for (int i; (i = next++) < count;) work(i); });
    for (std::thread& t : crew) t.join();
}

struct State {
    QByteArray name;
    Shape shape;
    bool air = true, solid = false, water = false, lava = false, glass = false, waterTint = false;
    QVector3D glow, albedo;     // glow: light it gives off
    float reach = 0;
    QVector3D tint{1, 1, 1};
};

struct World {
    int X = 0, Y = 0, Z = 0;
    std::vector<quint16> cells;
    std::vector<QByteArray> names{QByteArray()};
    std::vector<State> states;
    QVector3D sun = QVector3D(.924f, .293f, .246f).normalized(), sunColor{4.6f, 4.1f, 3.4f}, skyColor{.50f, .74f, 1.05f}, ground{.02f, .03f, .05f};

    size_t at(int x, int y, int z) const { return (size_t(y) * size_t(Z) + size_t(z)) * size_t(X) + size_t(x); }
    bool inside(int x, int y, int z) const { return x >= 0 && y >= 0 && z >= 0 && x < X && y < Y && z < Z; }
    const State& state(int x, int y, int z) const { return states[inside(x, y, z) ? cells[at(x, y, z)] : 0]; }
    bool state0(int x, int y, int z) const { return inside(x, y, z) && cells[at(x, y, z)] == 0; }
    int id(const QByteArray& name) {
        for (size_t i = 0; i < names.size(); ++i) if (names[i] == name) return int(i);
        names.push_back(name);
        return int(names.size()) - 1;
    }
    void size(int x, int y, int z) { X = x; Y = y; Z = z; cells.assign(size_t(x) * size_t(y) * size_t(z), 0); }

    // The files scripts/scenes/build.py makes.
    void stamp(const QString& path, int x0) {
        QFile f(path);
        if (!f.open(QIODevice::ReadOnly)) qFatal("no scene %s", qPrintable(path));
        const QByteArray raw = gunzip(f.readAll());
        const uchar* p = reinterpret_cast<const uchar*>(raw.constData());
        std::vector<quint16> map{0};
        int kinds = qFromBigEndian<qint32>(p); p += 4;
        while (kinds--) {
            const int n = qFromBigEndian<quint16>(p);
            const QByteArray name(reinterpret_cast<const char*>(p + 2), n);
            map.push_back(name == "minecraft:air" ? 0 : quint16(id(name))); p += 2 + n;
        }
        const int sx = qFromBigEndian<qint32>(p), sy = qFromBigEndian<qint32>(p + 4), sz = qFromBigEndian<qint32>(p + 8); p += 12;
        for (int y = 0; y < sy; ++y) for (int z = 0; z < sz; ++z) for (int x = 0; x < sx; ++x, ++p)
            if (*p && inside(x + x0, y, z)) cells[at(x + x0, y, z)] = map[*p];
    }

    void dress(Assets& assets) {
        states.clear();
        const QVector3D grass = assets.climate("grass", {.57f, .74f, .35f}), leaves = assets.climate("foliage", {.47f, .67f, .18f});
        for (const QByteArray& full : names) {
            State s;
            s.name = full;
            const QByteArray n = full.mid(full.indexOf(':') + 1);
            if (n.isEmpty() || n.startsWith("light[")) { if (!n.isEmpty()) { s.glow = QVector3D(.10f, .14f, .19f); s.reach = 9; } states.push_back(s); continue; }
            s.air = false;
            if (n.startsWith("water") || n.startsWith("flowing_water")) s.water = true;
            else if (n.startsWith("lava") || n.startsWith("flowing_lava")) { s.lava = true; s.glow = QVector3D(2.4f, .9f, .22f); s.reach = 12; }
            else s.shape = assets.shape(full);
            s.solid = s.shape.full;
            s.glass = n.contains("glass") || n.startsWith("ice");
            if (n.contains("leaves") || n.startsWith("vine")) s.tint = n.contains("birch") ? QVector3D(.50f, .65f, .33f) : n.contains("spruce") ? QVector3D(.38f, .60f, .38f) : leaves;
            else s.tint = grass;
            QVector3D sum; int k = 0;
            for (const Quad& q : s.shape.quads) { sum += assets.textures[size_t(q.texture)].mean; ++k; }
            s.albedo = k ? sum / float(k) : QVector3D(.3f, .3f, .3f);
            if (n.startsWith("lantern")) { s.glow = QVector3D(4.6f, 1.75f, .5f); s.reach = 16; }
            else if (n.startsWith("ice_crystal")) { s.glow = QVector3D(.11f, .23f, .38f); s.reach = 9; }
            else if (n.startsWith("torch")) { s.glow = QVector3D(7.f, 3.3f, 1.f); s.reach = 14; }
            else if (n.startsWith("glowstone") || n.startsWith("sea_lantern")) { s.glow = QVector3D(5.f, 3.6f, 1.8f); s.reach = 14; }
            states.push_back(s);
        }
    }

    // Walks the blocks along a line. True when a solid one is in the way before "far"; hit is that block, before the one in front of it.
    bool blocked(QVector3D from, const QVector3D& way, float far, int* hit = nullptr, int* before = nullptr, int* side = nullptr) const {
        int c[3] = {int(std::floor(from.x())), int(std::floor(from.y())), int(std::floor(from.z()))}, step[3], last = 0;
        float next[3], delta[3];
        for (int i = 0; i < 3; ++i) {
            const float d = way[i];
            step[i] = d > 0 ? 1 : -1;
            delta[i] = std::abs(d) < 1e-6f ? 1e9f : 1 / std::abs(d);
            next[i] = std::abs(d) < 1e-6f ? 1e9f : (d > 0 ? c[i] + 1 - from[i] : from[i] - c[i]) * delta[i];
        }
        const int size[3] = {X, Y, Z};
        for (;;) {
            const int i = next[0] < next[1] ? (next[0] < next[2] ? 0 : 2) : (next[1] < next[2] ? 1 : 2);
            if (next[i] > far) return false;
            const int was[3] = {c[0], c[1], c[2]};
            c[i] += step[i]; next[i] += delta[i]; last = i;
            if (c[i] < 0 ? step[i] < 0 : c[i] >= size[i] && step[i] > 0) return false;
            if (!inside(c[0], c[1], c[2])) continue;
            if (states[cells[at(c[0], c[1], c[2])]].solid) {
                if (hit) for (int k = 0; k < 3; ++k) { hit[k] = c[k]; before[k] = was[k]; }
                if (side) *side = last == 0 ? (step[0] > 0 ? West : East) : last == 1 ? (step[1] > 0 ? Down : Up) : (step[2] > 0 ? North : South);
                return true;
            }
        }
    }
    QVector3D sky(const QVector3D& d) const {
        if (d.y() < -.02f) return ground;
        const float s = std::max(0.f, QVector3D::dotProduct(d, sun));
        return skyColor * (1.1f - .45f * d.y()) + sunColor * .10f * std::pow(s, 6.f);
    }
};

// Light that does not depend on textures: for each open block beside something, what arrives from each of six directions.
// The sun itself is left out; it is drawn with a shadow picture made once.
struct Light {
    std::vector<qint32> index;                  // per block, into cubes, or -1
    std::vector<QVector3D> cubes;               // six for each
    int ax = 0, ay = 0, az = 0;                 // the air: one value for 2 x 2 x 2 blocks
    std::vector<quint8> air;                    // sun visible, and red green blue of the rest

    QVector3D from(const World& w, int x, int y, int z, int side) const {
        if (!w.inside(x, y, z)) return w.sky(normalOf(side)) * .8f;
        const qint32 i = index[w.at(x, y, z)];
        return i < 0 ? QVector3D(-1, 0, 0) : cubes[size_t(i) * 6 + size_t(side)];
    }

    void bake(const World& w, int rays = 96, int rounds = 3, bool fog = true) {
        index.assign(w.cells.size(), -1);
        std::vector<std::array<qint16, 3>> places;
        for (int y = 0; y < w.Y; ++y) for (int z = 0; z < w.Z; ++z) for (int x = 0; x < w.X; ++x) {
            const State& s = w.state(x, y, z);
            if (s.solid) continue;
            bool near = !s.air;
            for (int dy = -1; dy < 2 && !near; ++dy) for (int dz = -1; dz < 2 && !near; ++dz) for (int dx = -1; dx < 2 && !near; ++dx) near = !w.state(x + dx, y + dy, z + dz).air;
            if (near) { index[w.at(x, y, z)] = qint32(places.size()); places.push_back({qint16(x), qint16(y), qint16(z)}); }
        }
        const size_t n = places.size();
        cubes.assign(n * 6, {});
        // Lamps, seen or not.
        std::vector<QVector3D> lamps(n * 6);
        struct Lamp { QVector3D at, color; float reach; };
        std::vector<Lamp> all;
        for (int y = 0; y < w.Y; ++y) for (int z = 0; z < w.Z; ++z) for (int x = 0; x < w.X; ++x) { const State& s = w.state(x, y, z); if (s.reach > 0) all.push_back({QVector3D(x + .5f, y + .5f, z + .5f), s.glow, s.reach}); }
        auto lampAt = [&](const QVector3D& p, QVector3D* six, QVector3D* round) {
            for (const Lamp& l : all) {
                const QVector3D d = l.at - p;
                const float far = d.length();
                if (far > l.reach) continue;
                const QVector3D way = far > .01f ? d / far : QVector3D(0, 1, 0);
                if (far > 1.f && w.blocked(p, way, far - .7f)) continue;
                const float edge = 1 - far / l.reach;
                const QVector3D c = l.color * (edge * edge / (1 + far * far * .35f));
                if (six) for (int k = 0; k < 6; ++k) six[k] += c * std::max(far < .9f ? .5f : 0.f, QVector3D::dotProduct(way, normalOf(k)) * .85f + .15f);
                if (round) *round += c * .5f;
            }
        };
        const int part = 512, parts = int((n + part - 1) / part);
        everywhere(parts, [&](int b) { for (size_t i = size_t(b) * part; i < std::min(n, size_t(b + 1) * part); ++i) lampAt(QVector3D(places[i][0] + .5f, places[i][1] + .5f, places[i][2] + .5f), &lamps[i * 6], nullptr); });
        // Rays that see the sky or a lit wall; every round adds one bounce.
        for (int round = 0; round < rounds; ++round) {
            std::vector<QVector3D> next(n * 6);
            everywhere(parts, [&](int b) {
                std::mt19937 random{unsigned(b * 7919 + round)};
                std::uniform_real_distribution<float> unit(0, 1);
                const int count = round == rounds - 1 ? rays : rays / 3;
                for (size_t i = size_t(b) * part; i < std::min(n, size_t(b + 1) * part); ++i) {
                    for (int side = 0; side < 6; ++side) {
                        const QVector3D up = normalOf(side), a = std::abs(up.y()) > .5f ? QVector3D(1, 0, 0) : QVector3D(0, 1, 0), c = QVector3D::crossProduct(up, a);
                        QVector3D sum;
                        for (int r = 0; r < count; ++r) {
                            const float u = (float(r) + unit(random)) / float(count), angle = 6.2831853f * unit(random), s = std::sqrt(u);
                            const QVector3D way = (a * (s * std::cos(angle)) + c * (s * std::sin(angle)) + up * std::sqrt(1 - u)).normalized();
                            const QVector3D p(places[i][0] + .15f + .7f * unit(random), places[i][1] + .15f + .7f * unit(random), places[i][2] + .15f + .7f * unit(random));
                            int hit[3], before[3], face;
                            if (!w.blocked(p, way, 400, hit, before, &face)) { sum += w.sky(way); continue; }
                            const State& s2 = w.state(hit[0], hit[1], hit[2]);
                            QVector3D there = from(w, before[0], before[1], before[2], face);
                            if (there.x() < 0) there = {};
                            const float slope = QVector3D::dotProduct(normalOf(face), w.sun);
                            if (slope > 0 && !w.blocked(QVector3D(before[0] + .5f, before[1] + .5f, before[2] + .5f), w.sun, 400)) there += w.sunColor * slope;
                            sum += there * s2.albedo;
                        }
                        next[i * 6 + size_t(side)] = sum / float(count) + lamps[i * 6 + size_t(side)];
                    }
                }
            });
            cubes.swap(next);
        }
        ax = (w.X + 1) / 2; ay = (w.Y + 1) / 2; az = (w.Z + 1) / 2;
        air.assign(size_t(ax) * size_t(ay) * size_t(az) * 4, 0);
        if (!fog) return;
        everywhere(ay, [&](int y) {
            std::mt19937 random{unsigned(y)};
            std::uniform_real_distribution<float> unit(0, 1);
            for (int z = 0; z < az; ++z) for (int x = 0; x < ax; ++x) {
                float open = 0, sunny = 0; QVector3D rest;
                for (int k = 0; k < 10; ++k) {
                    const QVector3D p(x * 2 + 2 * unit(random), y * 2 + 2 * unit(random), z * 2 + 2 * unit(random));
                    if (w.state(int(p.x()), int(p.y()), int(p.z())).solid) continue;
                    ++open;
                    sunny += !w.blocked(p, w.sun, 400);
                    QVector3D way;
                    do way = QVector3D(unit(random) * 2 - 1, unit(random) * 2 - 1, unit(random) * 2 - 1); while (way.lengthSquared() > 1 || way.lengthSquared() < .01f);
                    way.normalize();
                    int hit[3], before[3], face;
                    if (!w.blocked(p, way, 400, hit, before, &face)) rest += w.sky(way);
                    else { const QVector3D there = from(w, before[0], before[1], before[2], face); if (there.x() >= 0) rest += there * w.state(hit[0], hit[1], hit[2]).albedo; }
                }
                if (!open) continue;
                rest /= open;
                lampAt(QVector3D(x * 2 + 1.f, y * 2 + 1.f, z * 2 + 1.f), nullptr, &rest);
                quint8* o = &air[(size_t(y) * size_t(az) + size_t(z)) * size_t(ax) * 4 + size_t(x) * 4];
                auto code = [](float v) { return quint8(255 * std::sqrt(std::min(1.f, std::max(0.f, v / 4)))); };
                o[0] = code(rest.x()); o[1] = code(rest.y()); o[2] = code(rest.z()); o[3] = quint8(255 * sunny / open);
            }
        });
    }

    // What would be shipped: the light only, one byte per colour as a square root, zlib.
    QByteArray pack() const {
        QByteArray raw;
        raw.reserve(int(cubes.size() * 3 + air.size()));
        for (int c = 0; c < 3; ++c) for (int side = 0; side < 6; ++side) for (size_t i = size_t(side); i < cubes.size(); i += 6) raw.append(char(quint8(255 * std::sqrt(std::min(1.f, std::max(0.f, cubes[i][c] / 8))))));
        for (int c = 0; c < 4; ++c) for (size_t i = size_t(c); i < air.size(); i += 4) raw.append(char(air[i]));
        return qCompress(raw, 9);
    }
    bool unpack(const World& w, const QByteArray& packed) {
        const QByteArray raw = qUncompress(packed);
        index.assign(w.cells.size(), -1);
        qint32 n = 0;
        // The same order as in bake().
        std::vector<quint8> kind(w.cells.size());
        for (size_t i = 0; i < kind.size(); ++i) { const State& s = w.states[w.cells[i]]; kind[i] = quint8(s.solid ? 2 : s.air ? 0 : 1); }
        for (int y = 0; y < w.Y; ++y) for (int z = 0; z < w.Z; ++z) for (int x = 0; x < w.X; ++x) {
            const size_t me = w.at(x, y, z);
            if (kind[me] == 2) continue;
            bool near = kind[me] != 0;
            for (int dy = std::max(0, y - 1); dy < std::min(w.Y, y + 2) && !near; ++dy) for (int dz = std::max(0, z - 1); dz < std::min(w.Z, z + 2) && !near; ++dz) for (int dx = std::max(0, x - 1); dx < std::min(w.X, x + 2) && !near; ++dx) near = kind[w.at(dx, dy, dz)] != 0;
            if (near) index[me] = n++;
        }
        ax = (w.X + 1) / 2; ay = (w.Y + 1) / 2; az = (w.Z + 1) / 2;
        const size_t airs = size_t(ax) * size_t(ay) * size_t(az) * 4;
        if (size_t(raw.size()) != size_t(n) * 18 + airs) return false;
        cubes.resize(size_t(n) * 6);
        const quint8* p = reinterpret_cast<const quint8*>(raw.constData());
        for (int c = 0; c < 3; ++c) for (int side = 0; side < 6; ++side) for (size_t i = size_t(side); i < cubes.size(); i += 6) { const float v = *p++ / 255.f; cubes[i][c] = v * v * 8; }
        air.resize(airs);
        for (int c = 0; c < 4; ++c) for (size_t i = size_t(c); i < air.size(); i += 4) air[i] = *p++;
        return true;
    }
};

struct Vertex {             // 28 bytes
    float x, y, z;
    quint16 u, v;           // 0 to 1 as 0 to 32768, so a face may repeat
    quint16 layer;
    quint8 side, kind;      // kind: 1 glows, 2 no sun slope
    quint8 light[4];        // square root of light / 8
    quint8 tint[4];
};
struct Piece { QVector3D low, high; int first = 0, count = 0; };
struct Mesh { std::vector<Vertex> solid, water; std::vector<Piece> pieces; int waterCount = 0; };

inline Mesh mesh(const World& w, const Light& light, const std::vector<int>& layers, int threads = 0) {
    constexpr int kPart = 24;
    const int px = (w.X + kPart - 1) / kPart, pz = (w.Z + kPart - 1) / kPart;
    std::vector<std::vector<Vertex>> solid(size_t(px * pz)), water(size_t(px * pz));
    std::vector<Piece> pieces(size_t(px * pz));
    everywhere(px * pz, [&](int part) {
        std::vector<Vertex>& out = solid[size_t(part)];
        const int bx = part % px * kPart, bz = part / px * kPart;
        auto code = [](float v) { return quint8(255 * std::sqrt(std::min(1.f, std::max(0.f, v / 8)))); };
        // Smooth light: the four open blocks that meet at a corner in front of the face; a closed corner is dark.
        auto lit = [&](const QVector3D& p, const QVector3D& n, int side, int x, int y, int z) {
            QVector3D sum; float parts = 0;
            if (side == None) {
                for (int s = 0; s < 6; ++s) { const QVector3D l = light.from(w, x, y, z, s); if (l.x() >= 0) { const float k = s == Up ? 1.6f : .8f; sum += l * k; parts += k; } }
                return parts > 0 ? sum / parts : QVector3D();
            }
            const QVector3D f = p + n * .5f;
            const float fx = f.x() - .5f, fy = f.y() - .5f, fz = f.z() - .5f;
            const int ix = int(std::floor(fx)), iy = int(std::floor(fy)), iz = int(std::floor(fz));
            for (int k = 0; k < 8; ++k) {
                const int dx = k & 1, dy = k >> 1 & 1, dz = k >> 2;
                const float part_ = (dx ? fx - ix : 1 - fx + ix) * (dy ? fy - iy : 1 - fy + iy) * (dz ? fz - iz : 1 - fz + iz);
                if (part_ < .01f) continue;
                const int cx = ix + dx, cy = iy + dy, cz = iz + dz;
                if (w.state(cx, cy, cz).solid) { parts += part_ * .75f; continue; }
                const QVector3D l = light.from(w, cx, cy, cz, side);
                if (l.x() < 0) continue;
                sum += l * part_; parts += part_;
            }
            return parts > 0 ? sum / parts : QVector3D();
        };
        auto put = [&](std::vector<Vertex>& to, const Quad& q, const State& s, int x, int y, int z, int layer, int kind) {
            Vertex v[4]; float bright[4];
            for (int i = 0; i < 4; ++i) {
                const QVector3D p = q.at[i] + QVector3D(x, y, z);
                const QVector3D l = lit(p, q.normal, q.side, x, y, z);
                bright[i] = l.x() + l.y() + l.z();
                v[i] = {p.x(), p.y(), p.z(), quint16(qBound(0.f, q.uv[i].x(), 1.99f) * 32768), quint16(qBound(0.f, q.uv[i].y(), 1.99f) * 32768), quint16(layer), quint8(q.side), quint8(kind | (q.shade ? 0 : 2)),
                        {code(l.x()), code(l.y()), code(l.z()), 255}, {255, 255, 255, 255}};
                if (q.tint >= 0) { v[i].tint[0] = quint8(s.tint.x() * 255); v[i].tint[1] = quint8(s.tint.y() * 255); v[i].tint[2] = quint8(s.tint.z() * 255); }
            }
            const int turn = bright[0] + bright[2] < bright[1] + bright[3] ? 1 : 0;     // the diagonal that keeps corners round
            for (int i = 0; i < 4; ++i) to.push_back(v[(i + turn) % 4]);
        };
        for (int y = 0; y < w.Y; ++y) for (int z = bz; z < std::min(w.Z, bz + kPart); ++z) for (int x = bx; x < std::min(w.X, bx + kPart); ++x) {
            const State& s = w.state(x, y, z);
            if (s.air) continue;
            const State* around[6] = {&w.state(x, y - 1, z), &w.state(x, y + 1, z), &w.state(x, y, z - 1), &w.state(x, y, z + 1), &w.state(x - 1, y, z), &w.state(x + 1, y, z)};
            if (s.water || s.lava) {
                const bool top = s.water ? !around[1]->water : !around[1]->lava;
                if (!top) continue;
                Quad q;
                q.at[0] = {0, .89f, 0}; q.at[1] = {1, .89f, 0}; q.at[2] = {1, .89f, 1}; q.at[3] = {0, .89f, 1};
                q.uv[0] = {0, 0}; q.uv[1] = {1, 0}; q.uv[2] = {1, 1}; q.uv[3] = {0, 1};
                q.normal = {0, 1, 0}; q.side = Up;
                const bool hot = s.lava && s.reach > 0;     // water in the pack preview comes as cool lava
                if (s.lava && !hot) q.tint = s.waterTint ? 0 : -1;
                put(s.water ? water[size_t(part)] : out, q, s, x, y, z, layers[hot ? 1 : 0], hot ? 1 : 0);
                continue;
            }
            for (const Quad& q : s.shape.quads) {
                if (q.cull < 6 && (around[q.cull]->solid || s.glass && around[q.cull] == &s)) continue;
                put(out, q, s, x, y, z, layers[size_t(q.texture)], s.reach > 0 ? 1 : 0);
            }
        }
        Piece& piece = pieces[size_t(part)];
        piece.low = {1e9f, 1e9f, 1e9f}; piece.high = -piece.low;
        for (const Vertex& v : out) for (int i = 0; i < 3; ++i) { const float c = i == 0 ? v.x : i == 1 ? v.y : v.z; piece.low[i] = std::min(piece.low[i], c); piece.high[i] = std::max(piece.high[i], c); }
    }, threads);
    Mesh m;
    size_t total = 0, wet = 0;
    for (const auto& s : solid) total += s.size();
    for (const auto& s : water) wet += s.size();
    m.solid.reserve(total); m.water.reserve(wet);
    for (size_t i = 0; i < solid.size(); ++i) {
        if (!solid[i].empty()) { pieces[i].first = int(m.solid.size()); pieces[i].count = int(solid[i].size()); m.pieces.push_back(pieces[i]); m.solid.insert(m.solid.end(), solid[i].begin(), solid[i].end()); }
        m.water.insert(m.water.end(), water[i].begin(), water[i].end());
    }
    return m;
}
