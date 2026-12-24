#include "packkind.h"

#include <QHash>
#include <QMap>
#include <QRegularExpression>
#include <QSet>
#include <QStringList>

#include <algorithm>

namespace {
constexpr int kRules = 40;          // rules read of a pack that can have thousands
constexpr int kSpecial = 40;        // pictures kept; more than are shown, as some turn out empty
constexpr int kOther = 24;

using Part = PackPicture::Part;
using Files = QVector<PackFile>;

// What players look at most, the best first: the name in 1.8.9 and the one since 1.13.
struct Sample { const char* classic; const char* newer; };
const Sample kItems[] = {
    {"items/diamond_sword", "item/diamond_sword"}, {"items/bow_standby", "item/bow"}, {"items/apple_golden", "item/golden_apple"},
    {"items/ender_pearl", "item/ender_pearl"}, {"items/diamond_pickaxe", "item/diamond_pickaxe"}, {"items/iron_sword", "item/iron_sword"},
    {"items/fishing_rod_uncast", "item/fishing_rod"}, {"items/fireball", "item/fire_charge"}, {"items/diamond", "item/diamond"},
};
const Sample kBlocks[] = {
    {"blocks/wool_colored_red", "block/red_wool"}, {"blocks/planks_oak", "block/oak_planks"}, {"blocks/diamond_ore", "block/diamond_ore"},
    {"blocks/stonebrick", "block/stone_bricks"}, {"blocks/obsidian", "block/obsidian"}, {"blocks/end_stone", "block/end_stone"},
    {"blocks/cobblestone", "block/cobblestone"}, {"blocks/wool_colored_white", "block/white_wool"}, {"blocks/log_oak", "block/oak_log"},
    {"blocks/stone", "block/stone"},
};
const Sample kScreens[] = {
    {"gui/container/inventory", "gui/container/inventory"}, {"gui/container/generic_54", "gui/container/generic_54"},
    {"gui/container/crafting_table", "gui/container/crafting_table"}, {"gui/container/furnace", "gui/container/furnace"},
};

// How many textures Minecraft has of each sort: 1.8.9, and then by pack_format.
struct Vanilla { int format, blocks, items, screens, mobs, particles; };
const Vanilla kVanilla[] = {{3, 373, 227, 43, 142, 2}, {6, 694, 408, 62, 400, 139}, {34, 900, 560, 420, 500, 200}, {75, 1111, 792, 523, 615, 254}, {INT_MAX, 1322, 836, 572, 746, 306}};

const Vanilla& vanilla(int format, bool classic) {
    if (classic)
        return kVanilla[0];
    for (const Vanilla& each : kVanilla)
        if (&each != kVanilla && format <= each.format)
            return each;
    return std::end(kVanilla)[-1];
}

QByteArray baseName(const QByteArray& path) {
    const QByteArray name = path.mid(path.lastIndexOf('/') + 1);
    return name.left(name.lastIndexOf('.'));
}

// ---- Items by their names ----

// Parts of an armor are apart, or a pack with many of them would show nothing but boots.
enum Topic { Weapon, Helmet, Bow, Chestplate, Tool, Leggings, Potion, Boots, Other, TopicCount };

Topic topicOf(const QByteArray& path) {
    static const struct { Topic topic; const char* words; } kinds[] = {
        {Tool, "pickaxe drill shovel _hoe fishing_rod gauntlet"},
        {Bow, "bow wand staff"},
        {Weapon, "sword blade katana dagger scythe cleaver claymore spear axe mace"},
        {Helmet, "helmet"},
        {Chestplate, "chestplate tunic"},
        {Leggings, "leggings"},
        {Boots, "boots"},
        {Potion, "potion"},
    };
    static const QVector<QPair<Topic, QList<QByteArray>>> all = []() {
        QVector<QPair<Topic, QList<QByteArray>>> result;
        for (const auto& kind : kinds)
            result.append({kind.topic, QByteArray(kind.words).split(' ')});
        return result;
    }();
    const QByteArray name = baseName(path);
    for (const auto& kind : all)
        for (const QByteArray& word : kind.second)
            if (name.contains(word) && !(kind.first == Bow && name.contains("bowl")))
                return kind.first;
    return Other;
}

// ---- Choosing pictures ----

// Parts of another picture, or helpers of a shader: they say nothing alone.
bool telling(const PackFile& file, const QSet<QByteArray>& names) {
    const QByteArray name = baseName(file.name);
    for (const char* part : {"overlay", "_layer_", "layer_1", "layer_2", "pulling", "_cast", "emissive", "broken", "leather_layer", "_glow", "empty_", "blank", "transparent", "invisible", "_clear"})
        if (name.contains(part))
            return false;
    if (name.size() > 2 && name[name.size() - 2] == '_' && strchr("ens", name[name.size() - 1]))
        return !names.contains(file.name.left(file.name.size() - 6) + ".png");
    return !name.isEmpty();
}

// count of the files, spread evenly over the folders below at, and evenly in each. The files are sorted.
void spread(const Files& from, int begin, int end, int at, int count, Files& to) {
    if (count <= 0 || begin >= end)
        return;
    if (end - begin <= count) {
        to += from.mid(begin, end - begin);
        return;
    }
    struct Group { int begin, end, share = 0; bool folder; };
    QVector<Group> groups;
    QByteArray last;
    Group direct{0, 0, 0, false};
    Files loose;
    for (int i = begin; i < end; ++i) {
        const int slash = from[i].name.indexOf('/', at);
        if (slash < 0) {
            loose << from[i];
            continue;
        }
        const QByteArray folder = from[i].name.mid(at, slash - at);
        if (groups.isEmpty() || folder != last || groups.last().end != i)
            groups.append({i, i, 0, true});
        groups.last().end = i + 1;
        last = folder;
    }
    direct.end = int(loose.size());
    if (direct.end)
        groups.append(direct);
    // More folders than places: every n-th of them. Otherwise one place each in turn, as long as there are files.
    if (groups.size() > count) {
        QVector<Group> some;
        for (int i = 0; i < count; ++i)
            some << groups[int(qint64(i) * groups.size() / count)];
        groups = some;
    }
    for (int left = count; left > 0;)
        for (Group& group : groups)
            if (left > 0 && group.share < group.end - group.begin) {
                ++group.share;
                --left;
            }
    for (const Group& group : groups) {
        if (group.folder) {
            spread(from, group.begin, group.end, int(from[group.begin].name.indexOf('/', at)) + 1, group.share, to);
        } else {
            for (int i = 0; i < group.share; ++i)
                to << loose[int(qint64(i) * loose.size() / group.share)];
        }
    }
}

Files spread(const Files& from, int count) {
    Files to;
    spread(from, 0, int(from.size()), 0, count, to);
    return to;
}

// The same picture under two names is one picture.
Files different(const Files& from) {
    Files to;
    QSet<quint64> seen;
    for (const PackFile& file : from) {
        const quint64 key = quint64(file.crc) << 32 | file.full;
        if (file.crc && seen.contains(key))
            continue;
        seen.insert(key);
        to << file;
    }
    return to;
}

// Frames of an animation and tiers of an item have one name with a number. One of each is enough where there are others.
Files named(const Files& from, int count) {
    Files to;
    QSet<QByteArray> seen;
    for (const PackFile& file : from) {
        QByteArray name = baseName(file.name);
        while (!name.isEmpty() && (name.back() == '_' || (name.back() >= '0' && name.back() <= '9')))
            name.chop(1);
        if (seen.contains(name))
            continue;
        seen.insert(name);
        to << file;
    }
    return to.size() < count ? from : to;
}

// A sword, a helmet, a bow... in turn, so that the first ones show what there is.
Files mixed(const Files& from) {
    QVector<Files> topics(TopicCount);
    for (const PackFile& file : from)
        topics[topicOf(file.name)] << file;
    Files to;
    for (int i = 0; to.size() < from.size(); ++i)
        for (const Files& topic : topics)
            if (i < topic.size())
                to << topic[i];
    return to;
}

Files tellingOnes(const Files& from) {
    QSet<QByteArray> names;
    for (const PackFile& file : from)
        names.insert(file.name);
    Files to;
    for (const PackFile& file : from)
        if (telling(file, names))
            to << file;
    return different(to);
}

// ---- Words ----

QVector<int> topicCounts(const Files& items) {
    QVector<int> counts(TopicCount, 0);
    for (const PackFile& file : items)
        ++counts[topicOf(file.name)];
    return counts;
}

// "Potions" for a pack of nearly nothing else.
QString topicWord(const QVector<int>& counts) {
    int all = 0;
    for (const int count : counts)
        all += count;
    const auto most = [&](int count) { return count > 0 && count * 5 >= all * 4; };
    return most(counts[Weapon]) ? QStringLiteral("Swords") : most(counts[Bow]) ? QStringLiteral("Bows") : most(counts[Tool]) ? QStringLiteral("Tools")
         : most(counts[Potion]) ? QStringLiteral("Potions")
         : most(counts[Helmet] + counts[Chestplate] + counts[Leggings] + counts[Boots]) ? QStringLiteral("Armor") : QString();
}

QString joined(const QStringList& parts) {
    QString text = parts.join(QStringLiteral(" and ")).toLower();
    if (!text.isEmpty())
        text[0] = text[0].toUpper();
    return text;
}

// "totem_of_undying" as a name.
QString asName(const QByteArray& path) {
    return joined({QString::fromLatin1(baseName(path)).replace(QLatin1Char('_'), QLatin1Char(' ')).left(28)});
}

bool image(const QByteArray& name) { return name.endsWith(".png"); }
}

PackKind PackKind::of(Files files, int format, const std::function<QByteArray(const PackFile&)>& read) {
    PackKind kind;
    std::sort(files.begin(), files.end(), [](const PackFile& a, const PackFile& b) { return a.name < b.name; });

    Files blocks, items, screens, mobs, particles, armor, sky, connected, custom, panels, ours, rules, models, letters, paintings;
    int sounds = 0, colors = 0, words = 0, shapes = 0, foreign = 0, skyblock = 0;
    QHash<QByteArray, int> known;       // Minecraft's textures by name, for the samples
    bool classic = false;
    for (int i = 0; i < files.size(); ++i) {
        const PackFile& file = files[i];
        const QByteArray& path = file.name;
        if (!path.startsWith("assets/") || path.endsWith('/'))
            continue;
        const int slash = path.indexOf('/', 7);
        if (slash < 0)
            continue;
        const QByteArray space = path.mid(7, slash - 7), rest = path.mid(slash + 1);
        const bool png = image(path);
        if (space != "minecraft") {
            const bool hypixel = space.contains("skyblock") || space == "cittofirmgenerated" || space == "firmament" || space == "notenoughupdates" || space == "skyhanni";
            if (space == "fabricskyboxes" && png) {
                sky << file;
            } else if (png) {
                (rest.startsWith("textures/item") || rest.contains("skull") ? custom : hypixel ? panels : ours) << file;
                skyblock += hypixel;
            } else {
                ++foreign;
            }
            continue;
        }
        const bool optifine = rest.startsWith("optifine/"), patcher = rest.startsWith("mcpatcher/");
        if (optifine || patcher) {
            const QByteArray inner = rest.mid(patcher ? 10 : 9), part = inner.left(qMax(0, int(inner.indexOf('/'))));
            if (part == "cit") {
                if (png)
                    custom << file;
                else if (path.endsWith(".properties"))
                    rules << file;
            } else if (part.startsWith("sky")) {
                if (png)
                    sky << file;
            } else if (part == "ctm") {
                if (png)
                    connected << file;
            } else if (part == "cem" || part == "random" || part == "mob") {
                if (png)
                    mobs << file;
                shapes += part == "cem";
            } else if (part == "colormap" || inner == "color.properties") {
                ++colors;
            } else if (part == "gui" && png) {
                screens << file;
            }
            continue;
        }
        if (rest.startsWith("sounds")) { ++sounds; continue; }
        if (rest.startsWith("lang/")) { ++words; continue; }
        if (rest.startsWith("font/") && !png) { letters << file; continue; }
        if (rest.startsWith("items/") || rest.startsWith("models/item/")) { models << file; continue; }
        if (rest.startsWith("models/") || rest.startsWith("blockstates/")) { ++shapes; continue; }
        if (!rest.startsWith("textures/") || !png)
            continue;
        const QByteArray texture = rest.mid(9), folder = texture.left(qMax(0, int(texture.indexOf('/'))));
        const bool flat = texture.indexOf('/', folder.size() + 1) < 0;
        known.insert(texture.left(texture.size() - 4), i);
        classic = classic || folder == "blocks" || folder == "items";
        if (folder == "block" || folder == "blocks") { if (flat) blocks << file; }
        // Minecraft has no folders among its items; a pack has them for its own.
        else if (folder == "item" || folder == "items") (flat ? items : custom) << file;
        else if (folder == "gui") screens << file;
        else if (texture.startsWith("models/armor") || texture.startsWith("entity/equipment")) armor << file;
        else if (folder == "entity") mobs << file;
        else if (folder == "particle") particles << file;
        else if (folder == "environment") sky << file;
        else if (folder == "colormap") ++colors;
        else if (folder == "font") letters << file;
        else if (folder == "painting") paintings << file;
    }

    // What the custom textures wait for: an item of SkyBlock, a name, a number in the item.
    static const QRegularExpression hypixelItem(QStringLiteral("ExtraAttributes|custom_data[^\\n=]{0,40}\\bid\\s*=\\s*(?:\\S*:)?[A-Z][A-Z0-9_]{2,}|skyblock"));
    int asked = 0, special = 0, hypixel = 0;
    const auto sample = [&](const Files& from, bool rule) {
        for (const PackFile& file : spread(from, kRules)) {
            const QString text = QString::fromLatin1(read(file));
            if (text.isEmpty())
                continue;
            ++asked;
            const bool ours = hypixelItem.match(text).hasMatch();
            hypixel += ours;
            special += ours || rule || text.contains(QLatin1String("custom_model_data")) || text.contains(QLatin1String("custom_data")) || text.contains(QLatin1String("custom_name"));
        }
    };
    sample(rules, true);
    if (rules.isEmpty() && !models.isEmpty())
        sample(models, false);
    // The panels of mods for SkyBlock stand for the pack only where it has no items.
    const bool hud = custom.isEmpty() && !panels.isEmpty();
    if (hud)
        custom = panels;
    const bool customItems = !custom.isEmpty() && (special > 0 || skyblock > 0 || rules.isEmpty());
    const bool forSkyblock = hypixel * 4 >= qMax(1, asked) || skyblock * 4 >= qMax(8, int(custom.size()));

    const Vanilla& all = vanilla(format, classic);
    const double blockShare = double(blocks.size()) / all.blocks, itemShare = double(items.size()) / all.items;
    const int usual = int(blocks.size() + items.size() + mobs.size() + screens.size());
    const bool mostlyCustom = customItems && (custom.size() >= qMax(8, usual) || usual == 0);
    kind.overlay = mostlyCustom && blockShare < 0.4 && itemShare < 0.6;

    // ---- What it is called ----
    const Files own = tellingOnes(items);
    const QVector<int> topics = topicCounts(own);
    const int armorParts = topics[Helmet] + topics[Chestplate] + topics[Leggings] + topics[Boots] + int(armor.size());
    if (mostlyCustom) {
        kind.words = forSkyblock ? (hud ? QStringLiteral("Skyblock interface") : QStringLiteral("Skyblock items")) : QStringLiteral("Custom items");
        const QString one = topicWord(topicCounts(tellingOnes(custom)));
        if (!forSkyblock && !one.isEmpty())
            kind.words = one;
        if (!kind.overlay)
            kind.words += QStringLiteral(" and blocks");
    } else if (blockShare > 0.5 && itemShare > 0.5 && !screens.isEmpty() && !mobs.isEmpty()) {
        kind.words = QStringLiteral("All textures");
    } else if (blockShare < 0.05 && itemShare < 0.5 && topics[Weapon] && (armorParts || topics[Bow]) && (topics[Weapon] + armorParts + topics[Bow] + topics[Tool]) * 4 >= own.size()) {
        kind.words = armorParts ? QStringLiteral("PvP: swords and armor") : QStringLiteral("PvP: swords and bows");
    } else {
        const QString one = topicWord(topics);
        // What everybody sees first names a pack before its extras do.
        const bool usualOnes = blockShare > 0.05 || itemShare > 0.05;
        const auto few = [](double share, int count) { return count ? qMax(share, 0.02) : 0.0; };
        const struct { QString name; double weight; } parts[] = {
            {QStringLiteral("Blocks"), few(blockShare, int(blocks.size()))},
            {one.isEmpty() ? QStringLiteral("Items") : one, few(itemShare, int(own.size()))},
            {QStringLiteral("Interface"), few(double(screens.size()) / all.screens, int(screens.size()))},
            {QStringLiteral("Mobs"), few(double(mobs.size()) / all.mobs, int(mobs.size()))},
            {QStringLiteral("Armor"), usualOnes || one == QLatin1String("Armor") ? 0 : few(armor.size() / 60.0, int(armor.size()))},
            {QStringLiteral("Particles"), usualOnes ? 0 : few(particles.size() / double(qMax(20, all.particles)), int(particles.size()))},
            {QStringLiteral("Paintings"), usualOnes ? 0 : few(paintings.size() / 60.0, int(paintings.size()))},
            {QStringLiteral("Sky"), sky.isEmpty() || usualOnes ? 0 : 0.2},
            {QStringLiteral("Connected textures"), connected.isEmpty() || usualOnes ? 0 : 0.15},
            {QStringLiteral("Custom items"), customItems ? 0.1 : 0},
            {QStringLiteral("Font"), letters.isEmpty() ? 0 : 0.05},
            {QStringLiteral("Sounds"), sounds ? 0.05 : 0},
            {QStringLiteral("Colors"), colors && shapes < 20 ? 0.03 : 0},
            // Named only where there is nothing to see.
            {QStringLiteral("Other mods"), !ours.isEmpty() || foreign ? 0.01 : 0},
            {QStringLiteral("Models"), shapes || !models.isEmpty() ? 0.005 : 0},
            {QStringLiteral("Texts"), words ? 0.004 : 0},
        };
        double most = 0;
        for (const auto& part : parts)
            most = qMax(most, part.weight);
        QVector<QPair<double, int>> order;
        for (int i = 0; i < int(std::size(parts)); ++i)
            if (parts[i].weight > 0 && parts[i].weight >= most * 0.4 && (parts[i].weight > 0.01 || parts[i].weight == most))
                order.append({-parts[i].weight, i});
        std::sort(order.begin(), order.end());
        QVector<int> chosen;
        // Blocks and items are what a pack is asked for first.
        if (parts[0].weight >= 0.08 && parts[1].weight >= 0.08)
            chosen = {0, 1};
        for (int i = 0; i < order.size() && chosen.size() < 2; ++i)
            chosen << order[i].second;
        std::sort(chosen.begin(), chosen.end());
        QStringList names;
        for (const int i : qAsConst(chosen))
            names << parts[i].name;
        names.removeDuplicates();
        kind.words = joined(names);
        // A single texture has a better name than its folder.
        const Files single = items + blocks;
        if (single.size() == 1 && known.size() == 1 && custom.isEmpty() && connected.isEmpty())
            kind.words = asName(single.first().name);
    }

    // ---- What shows it ----
    const auto add = [&](Part part, const Files& from, int count) {
        for (const PackFile& file : from.mid(0, count))
            kind.pictures.append({part, file.name.contains("/textures/blocks/") || file.name.contains("/textures/items/"), file});
    };
    const auto samples = [&](Part part, const auto& from) {
        for (const bool old : {true, false})
            for (const Sample& each : from) {
                const auto found = known.constFind(old ? each.classic : each.newer);
                if (found != known.constEnd())
                    kind.pictures.append({part, old, files[*found]});
            }
    };
    if (mostlyCustom)
        add(Part::Special, mixed(spread(named(tellingOnes(custom), 18), kSpecial)), kSpecial);
    samples(Part::Block, kBlocks);
    if (!kind.overlay)
        add(Part::Block, spread(tellingOnes(blocks), kOther), kOther);
    if (!mostlyCustom) {
        samples(Part::Item, kItems);
        // Others of its own, for a pack with few of those: it may be all doors, or all potions.
        add(Part::Item, mixed(spread(named(own, 6), kOther)), kOther);
        if (own.isEmpty() && blocks.isEmpty()) {
            Files large = sky;
            // The richest sky has the largest file.
            std::stable_sort(large.begin(), large.end(), [](const PackFile& a, const PackFile& b) { return a.full > b.full; });
            add(Part::Sky, large, 4);
            samples(Part::Screen, kScreens);
            const bool screenShown = std::any_of(kind.pictures.begin(), kind.pictures.end(), [](const PackPicture& each) { return each.part == Part::Screen; });
            for (const PackFile& file : qAsConst(letters))
                if (!screenShown && file.name.endsWith("/ascii.png"))
                    add(Part::Screen, {file}, 1);
            for (const Files* each : {&custom, &connected, &screens, &mobs, &armor, &particles, &paintings, &ours})
                if (kind.pictures.size() < 8)
                    add(each == &custom || each == &connected ? Part::Special : Part::Sheet, spread(tellingOnes(*each), kOther), kOther);
        }
    }
    return kind;
}
