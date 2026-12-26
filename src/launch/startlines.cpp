#include "startlines.h"

#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QVersionNumber>

#include <algorithm>
#include <limits>

#include "core/versions/gameversions.h"

namespace StartLines {

const char* const kFirst = "The first start can take a few minutes";
const char* const kOnce = "This start takes longer, the next is quick";
const char* const kSlow = "Slower than usual, but still loading";
const char* const kLong = "Still loading, this can take a while";
const char* const kSlowSignIn = "Slow internet, still signing you in";

QString signIn(const QString& whom) {
    return QStringLiteral("Waiting for %1 to sign you in").arg(whom.startsWith(QLatin1String("Minecraft")) ? QStringLiteral("Minecraft") : whom);
}

QStringList reasons() {
    QStringList all;
    for (const char* each : {kFirst, kOnce, kSlow, kLong, kSlowSignIn})
        all << QLatin1String(each);
    for (const char* whom : {"Microsoft", "Xbox Live", "Minecraft's sign-in"})
        all << signIn(QLatin1String(whom));
    return all;
}

namespace {
// What has to be so in the game's own settings, or the line is false: a switch that is on (kOn) or the number of a key. Missing there means as we ship it.
constexpr int kOn = -1;
struct Need { const char* name; int value; };
struct Needs { Need each[3]; };     // the rest is empty
// Where a line holds. Shaders: only versions on which ATW offers some. Marks: only packages that know our service for them.
enum class Where { Everywhere, Shaders, Marks };
struct Tip {
    const char* id;
    const char* classic;    // the words in 1.8.9, and in the newer versions; nullptr: not there
    const char* newer;
    Where where;
    Needs classicNeeds, newerNeeds;
};

// The first ones are what helps most on the first day. Each has to be true, short enough to read in passing, and clear to somebody who has never played: no
// Minecraft basics, which annoy whoever knows them, nothing many servers forbid, no jokes. scripts/tests/startwords_test.cpp checks what a machine can.
const Tip kTips[] = {
    {"menu", "In a world, Esc opens mods and settings", "In a world, Esc opens mods and settings", Where::Everywhere, {}, {}},
    {"big-map", "In a world, M opens the big map", "In a world, B opens the big map", Where::Everywhere, {{{"minimap", kOn}, {"bigMapKey", 50}}}, {{{"minimap", kOn}, {"keyBigMap", 66}}}},
    {"search", "Settings has a search, just type a word", "Settings has a search, just type a word", Where::Everywhere, {}, {}},
    {"skin", "You can change your skin right in the game", "You can change your skin right in the game", Where::Everywhere, {}, {}},
    {"move-map", "Press Esc, then drag the map where you like", "Press Esc, then drag the map where you like", Where::Everywhere, {{{"minimap", kOn}}}, {{{"minimap", kOn}}}},
#ifdef Q_OS_MACOS     // there the search leaves Downloads out, or macOS would ask (docs/MAC_BUILD.md)
    {"packs", "Drop a pack on the launcher to add it", "Drop a pack on the launcher to add it", Where::Everywhere, {}, {}},
#else
    {"packs", "The Packs tab finds packs in your Downloads", "The Packs tab finds packs in your Downloads", Where::Everywhere, {}, {}},
#endif
    {"bow", "Draw a bow to see where the arrow will land", "Draw a bow to see where the arrow will land", Where::Everywhere, {{{"projectiles", kOn}}}, {{{"projectiles", kOn}}}},
    {"shaders", "You can try shaders before you keep them", "You can try shaders before you keep them", Where::Shaders, {}, {}},
    {"sprint", "In Mods, Toggle Sprint keeps you running", "In Mods, Toggle Sprint keeps you running", Where::Everywhere, {}, {}},
    {"mark", "On the big map, press Enter to mark a place", "On the big map, press Enter to mark a place", Where::Everywhere, {{{"minimap", kOn}, {"pointerKey", 28}}}, {{{"minimap", kOn}, {"keyMapPointer", 257}}}},
    {"color", "In Mods, ATW Menu changes the menu color", "In Mods, ATW Menu changes the menu color", Where::Everywhere, {}, {}},
    {"friends", "An A beside a name means they play on ATW", "An A beside a name means they play on ATW", Where::Marks, {{{"marks", kOn}}}, {{{"marks", kOn}}}},
    {"zoom", "In Mods, Zoom brings far things closer", "In Mods, Zoom brings far things closer", Where::Everywhere, {}, {}},
    {"cave", "Inside a cave, the map shows the cave", "Inside a cave, the map shows the cave", Where::Everywhere, {{{"minimap", kOn}, {"rooms", kOn}}}, {{{"minimap", kOn}, {"mapRooms", kOn}}}},
    {"number", "Click the number beside a slider to type it", "Click the number beside a slider to type it", Where::Everywhere, {}, {}},
    {"lag", "Type lag in Settings to find what helps", "Type lag in Settings to find what helps", Where::Everywhere, {}, {}},
    {"profiles", "Profiles can hold a second setup of mods", "Profiles can hold a second setup of mods", Where::Everywhere, {}, {}},
    {"map-zoom", "The = and - keys zoom the map", "The = and - keys zoom the map", Where::Everywhere, {{{"minimap", kOn}, {"zoomInKey", 13}, {"zoomOutKey", 12}}}, {{{"minimap", kOn}, {"keyZoomIn", 61}, {"keyZoomOut", 45}}}},
};

QJsonObject object(const QString& path) {
    QFile file(path);
    return file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()).object() : QJsonObject();
}

bool shaders(const QString& version) {
    const QJsonArray looks = object(QStringLiteral(":/res/shader-looks.json"))[QStringLiteral("looks")].toArray();
    return std::any_of(looks.begin(), looks.end(), [&version](const QJsonValue& look) { return look.toObject()[QStringLiteral("seen")].toObject().contains(version); });
}
}

QVector<Line> of(const QString& version, const QString& package) {
    const bool classic = version == QLatin1String(GameVersions::kClassic);
    QJsonObject set = object(package + (classic ? QStringLiteral("/data/home/.weave/atw-overlay.json") : QStringLiteral("/data/home/.weave/atw-modern.json")));
    // From when all of our map, outlines and paths were one mod with one switch.
    const bool none = classic && !set[QStringLiteral("enabled")].toBool(true);
    set[QStringLiteral("marks")] = object(package + QStringLiteral("/config/theme.json"))[QStringLiteral("marks")].toBool(true);
    QVector<Line> lines;
    for (const Tip& tip : kTips) {
        const char* text = classic ? tip.classic : tip.newer;
        if (!text || (tip.where == Where::Shaders && !shaders(version)) || (tip.where == Where::Marks && !QFile::exists(package + QStringLiteral("/versions/marks.txt"))))
            continue;
        const Needs& needs = classic ? tip.classicNeeds : tip.newerNeeds;
        if (std::all_of(std::begin(needs.each), std::end(needs.each), [&](const Need& need) {
                if (!need.name)
                    return true;
                const QJsonValue value = set[QLatin1String(need.name)];
                if (need.value == kOn)
                    return value.toBool(true) && (!none || !qstrcmp(need.name, "marks"));
                return value.toInt(need.value) == need.value;
            }))
            lines << Line{QLatin1String(tip.id), QLatin1String(text)};
    }
    return lines;
}

Turn::Turn(const QVector<Line>& lines, const QByteArray& before) : lines(lines) {
    for (const QString& id : QString::fromUtf8(before).split(QLatin1Char('\n')))
        if (!id.trimmed().isEmpty() && !seen.contains(id.trimmed()))
            seen << id.trimmed();
}

Line Turn::next() {
    // Not one of this start, as long as there are others; then one that was never seen, in the order of the list; then the oldest.
    const Line* best = nullptr;
    int least = std::numeric_limits<int>::max();
    for (const Line& line : lines) {
        const int rank = (given.lastIndexOf(line.id) + 1) * 1000 + int(seen.lastIndexOf(line.id)) + 1;
        if (rank < least) {
            least = rank;
            best = &line;
        }
    }
    if (!best)
        return {};
    given.removeAll(best->id);
    given << best->id;
    return *best;
}

void Turn::shown(const QString& id) {
    if (id.isEmpty() || (!seen.isEmpty() && seen.last() == id))
        return;
    seen.removeAll(id);
    seen << id;
    news = true;
}

} // namespace StartLines
