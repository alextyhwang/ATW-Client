// The words of a start: src/launch/startlines.cpp has them, startwords.cpp says when one of the reasons is so. The lines of the log are from real ones.
//   startwords_test list    prints every line for a version of each kind
#include "launch/launchshow.h"
#include "launch/startlines.h"
#include "launch/startwords.h"
#include "core/versions/gameversions.h"
#include "gui/style/atwtheme.h"
#include "util/fs.h"

#include <QApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QFontMetricsF>
#include <QRegularExpression>
#include <QSet>
#include <QTemporaryDir>
#include <QTextStream>

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static QString said(const char* name) {
    QFile file(LaunchShow::file(name));
    return file.open(QIODevice::ReadOnly) ? QString::fromUtf8(file.readAll()) : QString();
}

static bool comes(const char* name, const QString& words, int ms = 3000) {
    QElapsedTimer time;
    for (time.start(); time.elapsed() < ms && said(name) != words;)
        QCoreApplication::processEvents(QEventLoop::AllEvents | QEventLoop::WaitForMoreEvents, 20);
    return said(name) == words;
}

static void put(const QString& path, const QByteArray& text) {
    QDir().mkpath(QFileInfo(path).path());
    QFile file(path);
    CHECK(file.open(QIODevice::WriteOnly));
    file.write(text);
}

static QStringList ids(const QVector<StartLines::Line>& lines) {
    QStringList all;
    for (const StartLines::Line& line : lines)
        all << line.id;
    return all;
}

static QString text(const QVector<StartLines::Line>& lines, const char* id) {
    for (const StartLines::Line& line : lines)
        if (line.id == QLatin1String(id))
            return line.text;
    return {};
}

// Everything that can stand above the bar fits beside "100%" on the usual screens, is one plain sentence and says nothing about our own steps.
static void readable(const QString& words) {
    int wide = 0;
    for (const QChar letter : words + QStringLiteral("100%"))
        wide += qRound(16 * QFontMetricsF(AtwTheme::outlines(1024)).horizontalAdvance(letter) / 1024);
    if (wide > 580 - 16)
        QTextStream(stdout) << "too long: " << words << Qt::endl;
    CHECK(wide <= 580 - 16);
    CHECK(words.size() >= 15 && words.size() <= 45 && words.at(0).isUpper());
    CHECK(!words.endsWith(QLatin1Char('.')) && !words.contains(QLatin1Char('!')) && !words.contains(QStringLiteral("...")));
    static const QRegularExpression ours(QStringLiteral("\\b(class|cache|textures|metadata|bootstrap|java|initializ|preparing|opening|setting up|menu is|almost)"), QRegularExpression::CaseInsensitiveOption);
    CHECK(!ours.match(words).hasMatch());
}

static void lines() {
    QTemporaryDir place;
    const QString package = place.path();
    const auto of = [&package](const char* version) { return StartLines::of(QLatin1String(version), package); };
    for (const QString& reason : StartLines::reasons())
        readable(reason);
    for (const char* version : {"1.8.9", "1.16.5", "1.21.11", "26.4.1"}) {
        put(package + "/versions/marks.txt", "wss://127.0.0.1/v1");
        const QVector<StartLines::Line> all = of(version);
        QSet<QString> seen;
        for (const StartLines::Line& line : all) {
            readable(line.text);
            CHECK(!seen.contains(line.id) && !seen.contains(line.text));
            seen << line.id << line.text;
        }
        CHECK(all.size() >= 15);
        // Weeks of starts: no line comes again before all others were there.
        QByteArray before;
        QStringList order;
        for (int start = 0; start < 3 * all.size(); ++start) {
            StartLines::Turn turn(all, before);
            const QString id = turn.next().id;
            turn.shown(id);
            before = turn.save();
            CHECK(!order.mid(std::max<qsizetype>(0, order.size() - all.size() + 1)).contains(id));
            order << id;
        }
        CHECK(order.first() == "menu");
        // A line nobody had time to read comes again in the next start; in the same long one others follow, all of them.
        StartLines::Turn turn(all, before);
        const QString first = turn.next().id;
        CHECK(!turn.changed() && StartLines::Turn(all, turn.save()).next().id == first);
        QStringList one{first};
        for (int i = 1; i < all.size(); ++i)
            one << turn.next().id;
        CHECK(QSet<QString>(one.begin(), one.end()).size() == all.size());
    }
    CHECK(StartLines::Turn().next().text.isEmpty());

    // Only what is true for this version, and as the player has set it up.
    const QString classic = package + "/data/home/.weave/atw-overlay.json", newer = package + "/data/home/.weave/atw-modern.json";
    CHECK(text(of("1.8.9"), "big-map").contains(" M ") && text(of("26.4.1"), "big-map").contains(" B "));
    CHECK(ids(of("1.8.9")).contains("shaders") && ids(of("26.4.1")).contains("shaders") && !ids(of("1.7.10")).contains("shaders"));
    put(classic, R"({"bigMapKey": 49, "projectiles": false})");
    CHECK(!ids(of("1.8.9")).contains("big-map") && !ids(of("1.8.9")).contains("bow") && ids(of("1.8.9")).contains("cave"));
    CHECK(ids(of("26.4.1")).contains("big-map") && ids(of("26.4.1")).contains("bow"));
    put(classic, R"({"minimap": false})");
    for (const char* id : {"big-map", "mark", "move-map", "cave", "map-zoom"})
        CHECK(!ids(of("1.8.9")).contains(QLatin1String(id)));
    put(classic, R"({"enabled": false})");
    CHECK(!ids(of("1.8.9")).contains("bow") && !ids(of("1.8.9")).contains("cave") && ids(of("1.8.9")).contains("friends"));
    put(newer, R"({"keyBigMap": 77, "mapRooms": false, "minimap": true})");
    CHECK(!ids(of("26.4.1")).contains("big-map") && !ids(of("26.4.1")).contains("cave") && ids(of("26.4.1")).contains("mark"));
    put(package + "/config/theme.json", R"({"marks": false})");
    CHECK(!ids(of("1.8.9")).contains("friends"));
    put(package + "/config/theme.json", "{}");
    QFile::remove(package + "/versions/marks.txt");
    CHECK(!ids(of("26.4.1")).contains("friends"));

    // The keys and names the lines rely on are still those of the mods.
    const auto source = [](const char* path) {
        QFile file(QStringLiteral(ATW_SOURCE) + QLatin1Char('/') + QLatin1String(path));
        CHECK(file.open(QIODevice::ReadOnly));
        return QString::fromUtf8(file.readAll());
    };
    const QString overlay = source("weave-mods/optimal-zone/src/main/java/com/atw/optimalzone/OverlayConfig.java"), modern = source("modern/src/main/java/com/atw/modern/Config.java");
    for (const char* each : {"bigMapKey = Keyboard.KEY_M;", "zoomInKey = Keyboard.KEY_EQUALS;", "zoomOutKey = Keyboard.KEY_MINUS;", "pointerKey = Keyboard.KEY_RETURN;", "minimap = true;", "projectiles = true;", "rooms = true;"})
        CHECK(overlay.contains(QLatin1String(each)));
    for (const char* each : {"keyBigMap = 66, keyZoomIn = 61, keyZoomOut = 45,", "keyMapPointer = 257;", "minimap = true,", "projectiles = true,", "mapRooms = true;"})
        CHECK(modern.contains(QLatin1String(each)));
    const QString names = source("res/mod-texts.json");
    for (const char* each : {"\"Toggle Sneak/Sprint\"", "\"ATW Menu\"", "\"Zoom\"", "\"Arrow Path\""})
        CHECK(names.contains(QLatin1String(each)));
}

int main(int argc, char* argv[]) {
    QApplication app(argc, argv);
    AtwTheme::ensureFonts();
    if (argc > 1 && QLatin1String(argv[1]) == QLatin1String("list")) {
        QTemporaryDir place;
        put(place.path() + "/versions/marks.txt", "wss://127.0.0.1/v1");
        for (const char* version : {"1.8.9", "26.4.1"})
            for (const StartLines::Line& line : StartLines::of(QLatin1String(version), place.path()))
                QTextStream(stdout) << version << "  " << line.text << Qt::endl;
        for (const QString& reason : StartLines::reasons())
            QTextStream(stdout) << "reason  " << reason << Qt::endl;
        return 0;
    }
    lines();
    const char* launching = "[10:36:40] [Genesis/GameBootstrap/main/INFO] Launching Minecraft 1.21.11 v1_21_11 (parsed from 1.21.11)";
    const char* recording = "[10:36:42] [Genesis/main/INFO] Class cache: recording this launch into cache/1932fbe8";
    const char* bootstrap = "[13:43:35] [main/INFO]: Vanilla bootstrap took 3104 milliseconds";
    CHECK(StartWords::of(launching) == "Loading mods");
    CHECK(StartWords::records(recording) && !StartWords::records(launching));
    CHECK(StartWords::of(bootstrap) == "Setting up the game");
    CHECK(StartWords::of("[10:29:39] [main/INFO] [net.weavemc.loader.impl.WeaveLoader]: Weave initialized in 1120ms") == "Setting up the game");
    CHECK(StartWords::of("[10:36:40] [Genesis/main/INFO] Found external file: pets.json").isEmpty());

    LaunchShow::clear();
    QTemporaryDir place;
    const QString log = place.path() + QStringLiteral("/renderer.log");
    auto write = [&log](const QByteArray& text) {
        QFile file(log);
        file.open(QIODevice::Append);
        file.write(text);
    };
    StartWords words;
    words.step(QStringLiteral("Renewing your sign-in"));
    CHECK(said("doing") == "Renewing your sign-in" && said("why").isEmpty());
    // The player hears of a step only when it takes long.
    const QString waits = StartLines::signIn(QStringLiteral("Microsoft"));
    words.explainLater(waits, 100);
    CHECK(said("why").isEmpty());
    CHECK(comes("why", waits));
    words.explain({});
    CHECK(said("why").isEmpty());
    words.explainLater(StartLines::signIn(QStringLiteral("Xbox Live")), 50);
    words.explain({});      // the answer was quicker
    CHECK(!comes("why", StartLines::signIn(QStringLiteral("Xbox Live")), 300));

    words.follow(log, true);        // before Java has made the file
    write(QByteArray(launching).left(40));
    CHECK(!comes("doing", QStringLiteral("Loading mods"), 400));     // half a line says nothing
    write(QByteArray(launching).mid(40) + '\n');
    CHECK(comes("doing", QStringLiteral("Loading mods")) && said("why").isEmpty());
    write(QByteArray(recording) + '\n' + bootstrap + '\n');
    CHECK(comes("why", QLatin1String(StartLines::kFirst)) && comes("doing", QStringLiteral("Setting up the game")));
    LaunchShow::put("at", "0.2 Loading textures");
    write(QByteArray(launching) + '\n');
    CHECK(!comes("doing", QStringLiteral("Loading mods"), 400));     // the game speaks for itself now
    LaunchShow::clear();
    StartWords again;
    again.follow(log, false);       // not the first start, but something changed
    CHECK(comes("why", QLatin1String(StartLines::kOnce)));
    LaunchShow::clear();
    QTextStream(stdout) << (failures ? "FAILED" : "PASSED") << Qt::endl;
    return failures ? 1 : 0;
}
