// Prototype. The same renderer as a quick look at resource packs: a small scene, the hotbar and some items.
#pragma once
#include "draw.h"
#include <QElapsedTimer>
#include <QPainter>

struct PackScene {
    World world; Light light; std::shared_ptr<Source> base; bool old = false;
    static QByteArray pick(bool old, const char* now, const char* then) { return old ? then : now; }

    void build(const QString& jar, bool era) {
        old = era; base = std::make_shared<Zip>(jar);
        World& w = world; w.size(25, 14, 19);
        w.sun = QVector3D(-.48f, .74f, .56f).normalized(); w.sunColor = QVector3D(2.7f, 2.5f, 2.1f); w.skyColor = QVector3D(.62f, .78f, 1.0f); w.ground = QVector3D(.25f, .25f, .25f);
        auto set = [&](int x, int y, int z, const char* now, const char* then = nullptr) { if (w.inside(x, y, z)) w.cells[w.at(x, y, z)] = quint16(w.id(pick(old, now, then ? then : now))); };
        auto box = [&](int x0, int y0, int z0, int x1, int y1, int z1, const char* now, const char* then = nullptr) { for (int y = y0; y <= y1; ++y) for (int z = z0; z <= z1; ++z) for (int x = x0; x <= x1; ++x) set(x, y, z, now, then); };
        const char *grass = "grass_block[snowy=false]", *grassOld = "grass#snowy=false", *log = "oak_log[axis=y]", *logOld = "oak_log#axis=y", *planks = "oak_planks", *leaves = "oak_leaves";
        box(0, 0, 0, 24, 1, 18, "stone"); box(0, 2, 0, 24, 2, 18, "dirt"); box(0, 3, 0, 24, 3, 18, grass, grassOld);
        // What one looks at first: the edge at the front, cut open to show the ores.
        const char* ores[] = {"coal_ore", "iron_ore", "gold_ore", "redstone_ore", "lapis_ore", "diamond_ore", "emerald_ore"};
        for (int i = 0; i < 7; ++i) { set(2 + i * 3, 1, 18, ores[i]); set(3 + i * 3, i % 2, 18, ores[i]); }
        box(20, 0, 18, 24, 0, 18, "cobblestone");
        // House
        box(2, 4, 2, 9, 4, 7, "cobblestone"); box(2, 5, 2, 9, 7, 7, planks); box(3, 4, 3, 8, 7, 6, "air");
        for (int x : {2, 9}) for (int z : {2, 7}) box(x, 4, z, x, 7, z, log, logOld);
        box(4, 5, 7, 5, 6, 7, "glass"); box(9, 5, 4, 9, 6, 5, "glass"); box(7, 4, 7, 7, 5, 7, "air");
        for (int k = 0; k < 4; ++k) box(1, 8 + k, 1 + k, 10, 8 + k, 8 - k, "bricks", "brick_block");
        box(2, 8, 2, 9, 11, 7, "bricks", "brick_block"); box(1, 9, 1, 10, 11, 1, "air"); box(1, 9, 8, 10, 11, 8, "air"); box(1, 10, 2, 10, 11, 2, "air"); box(1, 10, 7, 10, 11, 7, "air"); box(1, 11, 3, 10, 11, 3, "air"); box(1, 11, 6, 10, 11, 6, "air");
        set(10, 4, 7, "crafting_table"); set(11, 4, 7, "furnace[facing=south,lit=false]", "furnace#facing=south"); set(10, 5, 7, "bookshelf"); set(11, 4, 6, "bookshelf"); set(2, 6, 8, "wall_torch[facing=south]", "torch#facing=south"); set(3, 4, 9, "hay_block[axis=y]", "hay_block#axis=y");
        // Water and sand; a stone hill with the ores; a Bed Wars wall with wool, end stone, obsidian and TNT
        box(11, 3, 11, 15, 3, 14, "sand"); box(12, 3, 12, 14, 3, 13, "water");
        box(18, 4, 4, 23, 6, 7, "stone"); box(19, 7, 4, 22, 7, 6, "stone"); box(18, 6, 7, 18, 6, 7, "air"); box(23, 6, 7, 23, 6, 7, "air"); box(18, 4, 8, 19, 4, 8, "cobblestone");
        const int spots[][3] = {{19, 5, 7}, {20, 6, 7}, {21, 4, 7}, {22, 5, 7}, {20, 4, 7}, {21, 6, 7}, {23, 4, 7}}; for (int i = 0; i < 7; ++i) set(spots[i][0], spots[i][1], spots[i][2], ores[i]); set(22, 7, 6, ores[5]); set(18, 5, 7, ores[0]);
        const char* wool[] = {"red_wool", "blue_wool", "lime_wool", "yellow_wool", "white_wool"};
        for (int i = 0; i < 5; ++i) set(18 + i, 4, 12, wool[i]);
        set(18, 5, 12, "end_stone"); set(19, 5, 12, "end_stone"); set(20, 5, 12, "obsidian"); set(21, 5, 12, "tnt"); set(19, 6, 12, "tnt"); set(23, 4, 13, "end_stone"); set(17, 4, 13, "tnt");
        set(11, 4, 9, "diamond_block"); set(12, 4, 9, "gold_block"); set(11, 5, 9, "emerald_block"); set(13, 4, 9, "iron_block"); set(12, 5, 9, "glowstone");
        // Tree and small plants
        box(14, 4, 5, 14, 7, 5, log, logOld);
        for (int y = 6; y <= 9; ++y) { const int r = y > 7 ? 1 : 2; for (int z = -r; z <= r; ++z) for (int x = -r; x <= r; ++x) if (!(std::abs(x) == r && std::abs(z) == r && y != 6) && w.state0(14 + x, y, 5 + z)) set(14 + x, y, 5 + z, leaves); }
        for (const auto& p : {std::pair<int, int>{5, 12}, {7, 14}, {3, 15}, {10, 16}, {19, 15}, {12, 11}, {22, 14}, {8, 10}}) set(p.first, 4, p.second, "short_grass", "tall_grass");
        for (const auto& p : {std::pair<int, int>{6, 12}, {17, 15}, {9, 14}}) set(p.first, 4, p.second, "poppy");
        for (const auto& p : {std::pair<int, int>{4, 12}, {20, 10}, {7, 11}}) set(p.first, 4, p.second, "dandelion");
        for (quint16& c : w.cells) if (w.names[c] == "air") c = 0;
    }

    // Everything a change of pack needs. Returns the milliseconds of its parts.
    struct Cost { double open, models, mesh, upload, items, draw; int own; };
    Cost show(Painter& p, const QStringList& packs, int most, QImage* over, int W, int H) {
        Cost c{}; QElapsedTimer t; t.start(); auto lap = [&] { const double ms = double(t.nsecsElapsed()) / 1e6; t.restart(); return ms; };
        Assets a; a.old = old;
        for (const QString& f : packs) a.add(f);
        a.sources.push_back(base); c.open = lap();
        a.texture(old ? "minecraft:blocks/water_still" : "minecraft:block/water_still"); a.texture(old ? "minecraft:blocks/lava_still" : "minecraft:block/lava_still");
        world.dress(a);
        for (State& s : world.states) if (s.water) { s.water = false; s.lava = true; s.glow = {}; s.reach = 0; s.albedo = a.textures[0].mean; s.waterTint = !old; s.tint = QVector3D(.25f, .46f, .89f); }
        c.models = lap();
        if (light.cubes.empty()) { light.bake(world, 96, 3, false); t.restart(); }     // would come with the program
        std::vector<int> layers; for (size_t i = 0; i < a.textures.size(); ++i) layers.push_back(int(i));
        Mesh m = mesh(world, light, layers, 1);
        c.mesh = lap();
        p.textures(a, most); p.load(m); if (!p.airTex) p.loadAir(light);
        c.upload = lap();
        *over = items(a, W, H); c.items = lap(); c.own = a.fromPack;
        return c;
    }

    // Hotbar, hearts and things to hold, as the pack draws them.
    QImage items(const Assets& a, int W, int H) const {
        QImage image(W, H, QImage::Format_ARGB32_Premultiplied); image.fill(Qt::transparent); QPainter q(&image);
        const int s = std::max(1, H / 200), x = W / 2 - 91 * s, y = H - 26 * s;
        auto pic = [&](const QByteArray& name) { return QImage::fromData(a.get("assets/minecraft/textures/" + name + ".png")); };
        auto part = [&](const QImage& i, double sheet, QRectF from, QRectF to) { if (i.isNull()) return; const double k = i.width() / sheet; q.drawImage(to, i, QRectF(from.x() * k, from.y() * k, from.width() * k, from.height() * k)); };
        if (old) {
            const QImage bar = pic("gui/widgets"), icons = pic("gui/icons");
            part(bar, 256, {0, 0, 182, 22}, QRectF(x, y, 182 * s, 22 * s)); part(bar, 256, {0, 22, 24, 24}, QRectF(x - s, y - s, 24 * s, 24 * s));
            for (int i = 0; i < 10; ++i) { part(icons, 256, {16, 0, 9, 9}, QRectF(x + i * 8 * s, y - 17 * s, 9 * s, 9 * s)); part(icons, 256, {52, 0, 9, 9}, QRectF(x + i * 8 * s, y - 17 * s, 9 * s, 9 * s)); part(icons, 256, {16, 27, 9, 9}, QRectF(x + (173 - i * 8) * s, y - 17 * s, 9 * s, 9 * s)); part(icons, 256, {52, 27, 9, 9}, QRectF(x + (173 - i * 8) * s, y - 17 * s, 9 * s, 9 * s)); }
            part(icons, 256, {0, 64, 182, 5}, QRectF(x, y - 7 * s, 182 * s, 5 * s)); part(icons, 256, {0, 69, 120, 5}, QRectF(x, y - 7 * s, 120 * s, 5 * s));
        } else {
            q.drawImage(QRectF(x, y, 182 * s, 22 * s), pic("gui/sprites/hud/hotbar")); q.drawImage(QRectF(x - s, y - s, 24 * s, 23 * s), pic("gui/sprites/hud/hotbar_selection"));
            for (int i = 0; i < 10; ++i) { q.drawImage(QRectF(x + i * 8 * s, y - 17 * s, 9 * s, 9 * s), pic("gui/sprites/hud/heart/container")); q.drawImage(QRectF(x + i * 8 * s, y - 17 * s, 9 * s, 9 * s), pic("gui/sprites/hud/heart/full")); q.drawImage(QRectF(x + (173 - i * 8) * s, y - 17 * s, 9 * s, 9 * s), pic("gui/sprites/hud/food_full")); }
        }
        const char* things[][2] = {{"diamond_sword", "diamond_sword"}, {"fishing_rod", "fishing_rod_uncast"}, {"bow", "bow_standby"}, {"golden_apple", "apple_golden"}, {"ender_pearl", "ender_pearl"}, {"diamond_pickaxe", "diamond_pickaxe"}, {"iron_axe", "iron_axe"}, {"cooked_beef", "beef_cooked"}, {"arrow", "arrow"}};
        for (int i = 0; i < 9; ++i) { const QImage t = pic(QByteArray(old ? "items/" : "item/") + things[i][old]); if (!t.isNull()) q.drawImage(QRectF(x + (3 + i * 20) * s, y + 3 * s, 16 * s, 16 * s), t, QRectF(0, 0, t.width(), t.width())); }
        return image;
    }
    Pose pose(double t) const { Pose p; const double a = qDegreesToRadians(-24 + 30 * std::sin(t * .8)); const QVector3D middle(12.5f, 4.6f, 9.f); p.eye = middle + QVector3D(float(21 * std::sin(a)), 9.5f, float(21 * std::cos(a))); const QVector3D d = (middle - p.eye).normalized(); p.yaw = float(qRadiansToDegrees(std::atan2(-d.x(), d.z()))); p.pitch = float(-qRadiansToDegrees(std::asin(d.y()))); p.fov = 42; return p; }
};
