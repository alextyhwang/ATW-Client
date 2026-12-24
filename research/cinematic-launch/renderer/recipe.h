// Prototype tool: turns the pack scene into a recipe for one still picture. For every point it keeps which face is seen (and what is
// behind it where a texture may have holes), for every face where it lies on the picture, its light and its texture's names.
// No picture and no model of Minecraft is in it; src/core/packs/packpicture.cpp puts a pack's textures in.
#pragma once
#include "packs.h"
#include <QBuffer>
#include <QDataStream>

struct Recipe {
    struct Face { Quad q; QVector3D at[4]; QVector3D light[4]; int texture; int tint; };
    static constexpr int kDepth = 5;

    // Names before 1.13, where they differ.
    static QByteArray oldName(QByteArray n) {
        static const QMap<QByteArray, QByteArray> odd{{"grass_block_side", "grass_side"}, {"grass_block_top", "grass_top"}, {"grass_block_side_overlay", "grass_side_overlay"}, {"oak_log", "log_oak"}, {"oak_log_top", "log_oak_top"}, {"oak_planks", "planks_oak"}, {"oak_leaves", "leaves_oak"},
            {"bricks", "brick"}, {"short_grass", "tallgrass"}, {"poppy", "flower_rose"}, {"dandelion", "flower_dandelion"}, {"red_wool", "wool_colored_red"}, {"blue_wool", "wool_colored_blue"}, {"lime_wool", "wool_colored_lime"}, {"yellow_wool", "wool_colored_yellow"}, {"white_wool", "wool_colored_white"},
            {"torch", "torch_on"}, {"furnace_front", "furnace_front_off"}, {"quartz_block_top", "quartz_block_top"}, {"hay_block_side", "hay_block_side"}};
        return odd.value(n, n);
    }

    static bool make(const QString& jar, const QString& out, int W, int H, int fine) {
        PackScene s; s.build(jar, false); Assets a; a.sources.push_back(s.base);
        a.texture("minecraft:block/water_still"); a.texture("minecraft:block/lava_still");
        s.world.dress(a); World& w = s.world;
        for (State& t : w.states) if (t.water) { t.water = false; t.lava = true; t.glow = {}; t.reach = 0; t.albedo = QVector3D(.05f, .12f, .3f); t.waterTint = true; }
        s.light.bake(w, 160, 3, false);
        std::vector<int> layers; for (size_t i = 0; i < a.textures.size(); ++i) layers.push_back(int(i));
        const Mesh m = mesh(w, s.light, layers, 0);
        // The same view as the moving preview, a little closer.
        Pose p; const QVector3D middle(12.6f, 5.35f, 8.4f); const double turn = qDegreesToRadians(-9.); p.eye = middle + QVector3D(float(24 * std::sin(turn)), 9.4f, float(24 * std::cos(turn))); const QVector3D d = (middle - p.eye).normalized(); p.yaw = float(qRadiansToDegrees(std::atan2(-d.x(), d.z()))); p.pitch = float(-qRadiansToDegrees(std::asin(d.y()))); p.fov = opt("fov", "27.5").toFloat();
        const QMatrix4x4 view = viewOf(p, float(W) / float(H)); const int w2 = W * fine, h2 = H * fine;
        struct Seen { float z; quint16 face; };
        std::vector<std::vector<Seen>> points(size_t(w2) * size_t(h2)); std::vector<Face> faces; std::vector<quint8> sun;
        QByteArray body; QDataStream o(&body, QIODevice::WriteOnly); o.setByteOrder(QDataStream::LittleEndian); o.setFloatingPointPrecision(QDataStream::SinglePrecision);
        std::vector<std::array<float, 9>> maps; std::vector<std::array<float, 12>> lights; std::vector<int> tex, dye; std::vector<QVector4D> plane;
        auto hole = [&](int t) { return a.textures[size_t(t)].clear; };
        for (size_t i = 0; i < m.solid.size(); i += 4) {
            const Vertex* v = &m.solid[i]; QVector4D c[4]; bool front = true;
            for (int k = 0; k < 4; ++k) { c[k] = view * QVector4D(v[k].x, v[k].y, v[k].z, 1); front &= c[k].w() > .1f; }
            if (!front) continue;
            QVector2D q[4]; for (int k = 0; k < 4; ++k) q[k] = QVector2D((c[k].x() / c[k].w() * .5f + .5f) * float(w2), (.5f - c[k].y() / c[k].w() * .5f) * float(h2));
            const float area = (q[1].x() - q[0].x()) * (q[3].y() - q[0].y()) - (q[1].y() - q[0].y()) * (q[3].x() - q[0].x());
            if (std::abs(area) < .02f || (area < 0 && !hole(v->layer))) continue;       // from behind
            // Screen to texture: u/w, v/w and 1/w are straight over the picture.
            QMatrix3x3 r; { const float x0 = q[0].x(), y0 = q[0].y(), x1 = q[1].x(), y1 = q[1].y(), x2 = q[3].x(), y2 = q[3].y(); const float det = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
                const int id[3] = {0, 1, 3}; float g[3][3];
                for (int k = 0; k < 3; ++k) { const Vertex& e = v[id[k]]; const float iw = 1 / c[id[k]].w(); g[k][0] = float(e.u) / 32768.f * iw; g[k][1] = float(e.v) / 32768.f * iw; g[k][2] = iw; }
                for (int n = 0; n < 3; ++n) { const float a1 = g[1][n] - g[0][n], a2 = g[2][n] - g[0][n]; r(n, 0) = (a1 * (y2 - y0) - a2 * (y1 - y0)) / det; r(n, 1) = (a2 * (x1 - x0) - a1 * (x2 - x0)) / det; r(n, 2) = g[0][n] - r(n, 0) * x0 - r(n, 1) * y0; } }
            const quint16 id = quint16(maps.size()); bool any = false;
            float lx = 1e9f, ly = 1e9f, hx = -1, hy = -1; for (const QVector2D& e : q) { lx = std::min(lx, e.x()); ly = std::min(ly, e.y()); hx = std::max(hx, e.x()); hy = std::max(hy, e.y()); }
            for (int y = std::max(0, int(ly)); y <= std::min(h2 - 1, int(hy)); ++y) for (int x = std::max(0, int(lx)); x <= std::min(w2 - 1, int(hx)); ++x) {
                const float px = x + .5f, py = y + .5f; int in = 0;
                for (int k = 0; k < 4; ++k) { const QVector2D &e = q[k], &f = q[(k + 1) % 4]; in += ((f.x() - e.x()) * (py - e.y()) - (f.y() - e.y()) * (px - e.x())) >= 0 ? 1 : -1; }
                if (std::abs(in) != 4) continue;
                points[size_t(y) * size_t(w2) + size_t(x)].push_back({1 / (r(2, 0) * px + r(2, 1) * py + r(2, 2)), id}); any = true;
            }
            Q_UNUSED(any);
            std::array<float, 9> f; for (int n = 0; n < 9; ++n) f[size_t(n)] = r(n / 3, n % 3); maps.push_back(f);
            std::array<float, 12> l; for (int k = 0; k < 4; ++k) for (int n = 0; n < 3; ++n) { const float e = v[k].light[n] / 255.f; l[size_t(k * 3 + n)] = e * e * 8; } 
            // light at the texture's corners, not the face's: written with the corners' own u and v
            lights.push_back(l); tex.push_back(v->layer); dye.push_back(v->tint[0] | v->tint[1] << 8 | v->tint[2] << 16);
            for (int k = 0; k < 4; ++k) plane.push_back(QVector4D(float(v[k].u) / 32768.f, float(v[k].v) / 32768.f, v[k].side, v[k].kind));
        }
        if (maps.size() > 65000) qFatal("too many faces");
        // Sun: is a point in the light. One byte for each picture point, soft.
        std::vector<quint8> shade(size_t(w2) * size_t(h2));
        const QMatrix4x4 un = view.inverted();
        std::vector<std::vector<quint16>> stack(kDepth, std::vector<quint16>(size_t(w2) * size_t(h2), 0xFFFF));
        everywhere(h2, [&](int y) { for (int x = 0; x < w2; ++x) {
            auto& list = points[size_t(y) * size_t(w2) + size_t(x)]; std::stable_sort(list.begin(), list.end(), [](const Seen& e, const Seen& f) { return e.z < f.z - .002f || (std::abs(e.z - f.z) <= .002f && e.face > f.face); });
            int n = 0; for (const Seen& e : list) { if (n == kDepth) break; if (n == kDepth - 1 && hole(tex[e.face])) continue; stack[size_t(n++)][size_t(y) * size_t(w2) + size_t(x)] = e.face; if (!hole(tex[e.face])) break; }
            if (list.empty()) continue;
            const Seen* solid = &list.front(); for (const Seen& e : list) if (!hole(tex[e.face])) { solid = &e; break; }
            const QVector4D far = un * QVector4D((x + .5f) / w2 * 2 - 1, 1 - (y + .5f) / h2 * 2, 1, 1); const QVector3D way = (far.toVector3D() / far.w() - p.eye); const QVector3D look = QMatrix4x4(lookOf(p)).mapVector(way.normalized());
            const QVector3D at = p.eye + way.normalized() * (solid->z / -look.z()); const int side = int(plane[size_t(solid->face) * 4].z()); const QVector3D normal = side < 6 ? normalOf(side) : QVector3D(0, 1, 0);
            if (QVector3D::dotProduct(normal, w.sun) <= 0) continue;
            int lit = 0; for (int k = 0; k < 6; ++k) { const QVector3D j(std::sin(k * 2.4f), std::cos(k * 1.7f), std::sin(k * 4.1f)); lit += !w.blocked(at + normal * .02f, (w.sun + j * .018f).normalized(), 60); }
            shade[size_t(y) * size_t(w2) + size_t(x)] = quint8(lit * 42);
        } });
        // Only the faces that are seen, numbered anew.
        std::vector<int> fresh(maps.size(), -1); std::vector<int> keep;
        for (auto& l : stack) for (quint16& f : l) if (f != 0xFFFF) { if (fresh[f] < 0) { fresh[f] = int(keep.size()); keep.push_back(f); } f = quint16(fresh[f]); }
        std::vector<int> used; QMap<int, int> number; for (int f : keep) if (!number.contains(tex[size_t(f)])) { number[tex[size_t(f)]] = int(used.size()); used.push_back(tex[size_t(f)]); }
        const QVector3D grass = a.climate("grass", {}), leaf = a.climate("foliage", {});
        o << quint32(0x41545750) << quint16(W) << quint16(H) << quint16(fine) << quint16(used.size()) << quint16(keep.size()) << quint16(kDepth) << w.sunColor.x() << w.sunColor.y() << w.sunColor.z() << w.sun.x() << w.sun.y() << w.sun.z();
        for (int t : used) { const QByteArray n = a.textures[size_t(t)].name.mid(16); o << n << oldName(n) << quint8(a.textures[size_t(t)].clear ? 1 : 0); }
        for (int f : keep) {
            const int e = dye[size_t(f)]; auto is = [&](const QVector3D& c) { return std::abs((e & 255) - int(c.x() * 255)) < 2 && std::abs((e >> 8 & 255) - int(c.y() * 255)) < 2; };
            const QByteArray n = a.textures[size_t(tex[size_t(f)])].name.mid(16);
            o << quint8(number[tex[size_t(f)]]) << quint8(n.startsWith("water") ? 3 : e == 0xFFFFFF ? 0 : is(grass) ? 1 : is(leaf) ? 2 : 0) << quint8(plane[size_t(f) * 4].z()) << quint8(plane[size_t(f) * 4].w());
            for (float v : maps[size_t(f)]) o << v;
            for (int k = 0; k < 4; ++k) { o << plane[size_t(f) * 4 + size_t(k)].x() << plane[size_t(f) * 4 + size_t(k)].y(); for (int n2 = 0; n2 < 3; ++n2) o << lights[size_t(f)][size_t(k * 3 + n2)]; }
        }
        for (const auto& l : stack) { std::vector<quint16> line(l.size()); for (size_t i = 0; i < l.size(); ++i) line[i] = quint16(l[i] - (i % size_t(w2) ? l[i - 1] : 0)); QByteArray lo, hi; for (quint16 v : line) { lo.append(char(v & 255)); hi.append(char(v >> 8)); } body.append(lo); body.append(hi); }
        body.append(reinterpret_cast<const char*>(shade.data()), qsizetype(shade.size()));
        QFile f(out); if (!f.open(QIODevice::WriteOnly)) return false; const QByteArray packed = qCompress(body, 9); f.write(packed);
        std::printf("recipe %d x %d, %zu faces, %zu textures, %.0f KB\n", W, H, keep.size(), used.size(), double(packed.size()) / 1024); return true;
    }
};
