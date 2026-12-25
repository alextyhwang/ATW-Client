// The pace of the flight (launch/film.h) and the guess of when the menu comes (launch/startguess.h), without a film: starts as short and as long as there are, guessed right
// and wrong. The camera flies between .6 and 1.5 times the film's own speed, changes it gently, brings 60 new pictures every second and comes to rest on the menu's
// picture within about two seconds of the menu. And which picture a real package begins with, from the files the last start left.
//   pace_test [table]
#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QProcess>
#include <QTextStream>

#include <algorithm>
#include <cmath>
#include <tuple>
#include <vector>

#include "buildconfig.h"
#include "core/look/scenes.h"
#include "launch/film.h"
#include "util/fs.h"

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

struct Flight { double begins = 0, slowest = 9, fastest = 0, fewest = 60, wait = 0, turn = 0; bool arrived = false, tooFar = false; };

// steps: when each step of this start comes; the last start had the same ones in their usual places.
static Flight fly(const FilmPlan& films, StartGuess guess, const std::vector<QPair<QByteArray, double>>& steps, double real) {
    Flight f;
    FilmPlan plan = films;
    plan.begin(guess.whole(), false);
    f.begins = plan.start;
    FilmPace pace(plan);
    const double dt = 1 / 60.;
    double t = .6, before = pace.at(), rate = pace.speed();
    int jumps = 0, frame = 0;
    std::vector<double> fresh;
    while (t < 300 && !pace.arrived()) {
        for (const auto& step : steps)
            if (step.second <= t)
                guess.reached(step.first, step.second);
        if (t >= real)
            pace.hurry();
        else if (frame++ % 6 == 0)
            pace.expect(guess.left(t));
        const bool room = !pace.inEnding();
        pace.step(dt);
        f.tooFar |= pace.tooFar();
        if (pace.jumps() == jumps && !pace.arrived()) {     // the last step is only as long as the rest
            const double now = (pace.at() - before) / dt;
            f.turn = std::max(f.turn, std::abs(now - rate) / dt);
            rate = now;
            f.slowest = std::min(f.slowest, now);
            f.fastest = std::max(f.fastest, now);
            fresh.push_back(std::min(60., now * 60 * (room ? 1 : now >= 1 ? 1 : now >= .5 ? 2 : 4)));
        }
        jumps = pace.jumps();
        before = pace.at();
        t += dt;
    }
    for (size_t i = 0; i + 60 <= fresh.size(); i += 6) {
        double sum = 0;
        for (size_t k = i; k < i + 60; ++k)
            sum += fresh[k] / 60;
        f.fewest = std::min(f.fewest, sum);
    }
    f.wait = t - real;
    f.arrived = pace.arrived() && pace.settled() > .9;
    return f;
}

static const std::vector<QPair<QByteArray, double>> kSteps = {{"java", .12}, {"java Loading", .22}, {"java Setting up", .36}, {"window", .5}, {"game", .7}, {"game 25", .78}, {"game 50", .86}, {"game 75", .93}, {"game 90", .97}};

// As a real start of 1.8.9 told them, on a computer whose menu was there after 7.43 s.
static const std::vector<QPair<QByteArray, double>> kTold = {{"java", .08}, {"java Loading mods", .38}, {"java Setting up the game", 2.02}, {"window", 3.39}, {"game", 5.21}, {"game Loading Minecraft", 5.21}, {"game 25", 5.21}, {"game 50", 5.21},
    {"game Loading font textures", 6.3}, {"game Loading cosmetics", 6.66}, {"game Loading metadata", 6.69}, {"game 75", 6.69}, {"game Almost there", 6.78}, {"game 90", 6.78}};

// And one of 26.4.1, after 8.18 s.
static const std::vector<QPair<QByteArray, double>> kToldNewer = {{"java", .08}, {"java Loading mods", .32}, {"java Setting up the game", 4.4}, {"game", 5.68}, {"game 25", 5.68}, {"game 50", 5.68}, {"game Loading textures", 5.87},
    {"game 75", 6.}, {"game 90", 6.32}, {"game Almost there", 6.51}, {"window", 7.5}};

static StartGuess after(double whole) {
    StartGuess first({}, "v1", whole);
    for (const auto& step : kSteps)
        first.reached(step.first, step.second * whole);
    return StartGuess(first.save(whole), "v1", 99);
}

static void table(const FilmPlan& plan, bool show) {
    QTextStream out(stdout);
    if (show)
        out << plan.name << "\n  menu after | guess | begins at | slowest | fastest | fewest new pictures a second | wait at the menu" << Qt::endl;
    for (const double real : {8., 10., 12., 15., 20., 38.})
        for (const double off : {1., .7, 1.3}) {
            // Everything of this start is slower or faster than the last one.
            std::vector<QPair<QByteArray, double>> steps;
            for (const auto& step : kSteps)
                steps.push_back({step.first, step.second * real});
            const Flight f = fly(plan, after(real * off), steps, real);
            if (show)
                out << QStringLiteral("  %1 s | %2 s | %3 | %4 | %5 | %6 | %7 s").arg(real).arg(real * off, 0, 'f', 1).arg(f.begins).arg(f.slowest, 0, 'f', 2).arg(f.fastest, 0, 'f', 2).arg(f.fewest, 0, 'f', 0).arg(f.wait, 0, 'f', 1) << Qt::endl;
            CHECK(f.arrived && !f.tooFar);
            CHECK(f.slowest > .55 && f.fastest < 1.55 && f.turn < 1.7);
            CHECK(f.fewest > 58);
            CHECK(f.wait > .5 && f.wait < 2.3);
        }
}

static void put(const QString& name, const QByteArray& text) {
    const QString path = FS::combinePaths(FS::getPackageRoot(), name);
    QDir().mkpath(QFileInfo(path).path());
    QFile file(path);
    CHECK(file.open(QIODevice::WriteOnly) && file.write(text) == text.size());
}

static void package() {
    for (const char* name : {"branding/scenes/1.8.9.jpg", "branding/film/1.8.9.jpg", "branding/film/1.8.9-28.jpg", "branding/film/1.8.9-32.jpg", "branding/film/1.8.9-1440.film"})
        put(QLatin1String(name), "x");
    // No picture for 35: then it is no place to begin.
    put(QStringLiteral("branding/film/1.8.9.json"), R"({"starts": [7, 28, 32, 35], "start": 7, "rooms": [0, 14.0], "ending": 28.0, "end": 39.77, "spawn": 43.0, "spawnEnd": 59.983})");
    const QString last = QStringLiteral("data/tmp/launch-show/whole-1.8.9"), theme = QStringLiteral("config/theme.json");
    const auto begins = [](double at, const char* picture) {
        const FilmPlan plan = FilmPlan::of(QStringLiteral("1.8.9"));
        const QString shown = Scenes::file(QStringLiteral("1.8.9"), Scenes::Kind::Cover);      // the launcher's own header
        if (plan.start != at || !plan.cover().endsWith(QLatin1String(picture)) || shown != plan.cover())
            QTextStream(stdout) << "begins at " << plan.start << " with " << QFileInfo(shown).fileName() << ", not " << at << Qt::endl;
        CHECK(plan.start == at && plan.cover().endsWith(QLatin1String(picture)) && shown == plan.cover());
    };
    put(theme, "{}");
    put(last, "8.1");
    begins(32, "/1.8.9-32.jpg");
    put(last, "4");
    begins(32, "/1.8.9-32.jpg");
    put(last, "12.5");
    begins(28, "/1.8.9-28.jpg");
    // The file with the steps counts before that one.
    put(QStringLiteral("data/tmp/launch-show/start-1.8.9"), "build " + BuildConfig::VERSION_TAG.toUtf8() + "\nwhole 30 31\nsteps 30\nstep 3 java\n");
    begins(7, "/1.8.9.jpg");
    QFile::remove(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp/launch-show"), QStringLiteral("start-1.8.9")));
    // Straight into Hypixel: that ending only follows a room.
    put(last, "8.1");
    put(theme, "{\"joinHypixel\": true}");
    begins(7, "/1.8.9.jpg");
}

int main(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
    // A package is where its program is, so it makes a folder of its own.
    if (const QDir here(QCoreApplication::applicationDirPath()); here.dirName() != QLatin1String("pace-package")) {
        QDir folder(here.filePath(QStringLiteral("pace-package")));
        folder.removeRecursively();
        QDir().mkpath(folder.path());
        const QString program = folder.filePath(QFileInfo(QCoreApplication::applicationFilePath()).fileName());
        QProcess process;
        process.setProcessChannelMode(QProcess::ForwardedChannels);
        if (!QFile::copy(QCoreApplication::applicationFilePath(), program))
            return 3;
        process.start(program, QCoreApplication::arguments().mid(1));
        return process.waitForFinished(60000) && process.exitStatus() == QProcess::NormalExit ? process.exitCode() : 3;
    }
    package();
    const bool show = argc > 1 && !qstrcmp(argv[1], "table");
    FilmPlan lobby, cave;
    lobby.name = QStringLiteral("1.8.9");
    lobby.starts = {7, 25, 28, 29.5, 31, 33};
    lobby.start = 7;
    lobby.rooms = {0, 14};
    lobby.ending = 28;
    lobby.end = 39.77;
    lobby.spawn = 43;
    lobby.spawnEnd = 59.983;
    cave.name = QStringLiteral("26.4");
    cave.starts = {4.2, 18.5, 21, 23, 24.3};
    cave.start = 4.2;
    cave.rooms = {0, 11.4167};
    cave.ending = 22.8333;
    cave.end = 31.03;
    table(lobby, show);
    table(cave, show);
    // Worse than that: every step comes as the last time, and then the menu does not, or is there far too soon. Then it glides almost to a stand, or the menu waits longer.
    for (const FilmPlan& plan : {lobby, cave})
        for (const auto& [guess, real] : std::initializer_list<std::pair<double, double>>{{8, 38}, {12, 20}, {15, 11}, {20, 14}}) {
            std::vector<QPair<QByteArray, double>> steps;
            for (const auto& step : kSteps)
                steps.push_back({step.first, std::min(step.second * guess, real)});
            const Flight f = fly(plan, after(guess), steps, real);
            if (show)
                QTextStream(stdout) << QStringLiteral("  %1, all steps as before but the menu after %2 instead of %3 s: speed %4 to %5, wait %6 s").arg(plan.name).arg(real).arg(guess).arg(f.slowest, 0, 'f', 2).arg(f.fastest, 0, 'f', 2).arg(f.wait, 0, 'f', 1) << Qt::endl;
            CHECK(f.arrived && !f.tooFar && f.wait < 7 && f.fastest < 2.05);
        }
    // The very first start: nothing is remembered.
    for (const auto& [classic, thought, real] : std::initializer_list<std::tuple<bool, double, double>>{{true, 12, 8}, {true, 12, 10}, {true, 12, 14}, {true, 12, 25}, {false, 12, 8}, {false, 12, 10}, {false, 12, 14},
                                                                                                       {false, 18, 12}, {false, 18, 18}, {false, 18, 25}}) {
        std::vector<QPair<QByteArray, double>> steps;
        for (const auto& step : classic ? kTold : kToldNewer)
            steps.push_back({step.first, step.second * real / (classic ? 7.43 : 8.18)});
        const Flight f = fly(classic ? lobby : cave, StartGuess({}, "v1", thought, classic), steps, real);
        if (show)
            QTextStream(stdout) << QStringLiteral("  a very first start of %1 s%7, guessed %8: from %2, speed %3 to %4, %5 new pictures, wait %6 s").arg(real).arg(f.begins).arg(f.slowest, 0, 'f', 2).arg(f.fastest, 0, 'f', 2).arg(f.fewest, 0, 'f', 0).arg(f.wait, 0, 'f', 1).arg(classic ? QString() : QStringLiteral(" of a newer version")).arg(thought) << Qt::endl;
        CHECK(f.arrived && !f.tooFar && f.fastest < 1.55 && f.wait < 4 && f.fewest > (real >= 25 ? 38 : 58));     // it glides there
    }
    // Real starts of a busy PC with Windows: a first one of 48 s when nobody knows, and after it one of 34 s whose first moments took a tenth of the cold ones: it may glide, but never stands still. And one of 17 s after
    // that, with its real steps: the menu is there when the camera is still in a room, and it lands all the same.
    {
        const std::vector<QPair<QByteArray, double>> cold = {{"java Starting Minecraft", .9}, {"java", 2.6}, {"java Loading mods", 6.}, {"java Setting up the game", 21.}, {"window", 29.}, {"game", 35.}, {"game 25", 35.}, {"game 50", 43.}, {"game 75", 45.}, {"game 90", 46.}},
            warm = {{"java Starting Minecraft", .06}, {"java", .37}, {"java Loading mods", .64}, {"java Setting up the game", 8.98}, {"window", 17.35}, {"game", 22.67}, {"game 25", 22.67}, {"game 50", 29.61}, {"game 75", 30.52}, {"game 90", 31.09}};
        StartGuess first({}, "v1", 12, true);
        const Flight f = fly(lobby, first, cold, 48.4);
        for (const auto& step : cold)
            first.reached(step.first, step.second);
        const Flight then = fly(lobby, StartGuess(first.save(48.4), "v1", 12, true), warm, 33.6);
        if (show)
            for (const Flight& each : {f, then})
                QTextStream(stdout) << QStringLiteral("  a busy PC: from %1, speed %2 to %3, wait %4 s").arg(each.begins).arg(each.slowest, 0, 'f', 2).arg(each.fastest, 0, 'f', 2).arg(each.wait, 0, 'f', 1) << Qt::endl;
        StartGuess second({}, "v1", 12, true);
        for (const auto& step : warm)
            second.reached(step.first, step.second);
        const Flight quick = fly(lobby, StartGuess(second.save(33.6), "v1", 12, true), {{"java", .27}, {"java Loading mods", .59}, {"java Setting up the game", 5.89}, {"window", 8.36}, {"game", 11.07}, {"game 25", 11.07},
            {"game 50", 14.69}, {"game 75", 15.34}, {"game 90", 15.86}}, 17.1);
        if (show)
            QTextStream(stdout) << QStringLiteral("  twice as quick as the last one: speed %1 to %2, wait %3 s").arg(quick.slowest, 0, 'f', 2).arg(quick.fastest, 0, 'f', 2).arg(quick.wait, 0, 'f', 1) << Qt::endl;
        CHECK(quick.arrived && !quick.tooFar && quick.fastest < 2.05 && quick.wait < 8);
        CHECK(f.arrived && f.slowest > .03 && f.fastest < 1.55 && f.wait < 5);
        CHECK(then.arrived && then.slowest > .1 && then.fastest < 1.55 && then.wait < 3);
    }
    FilmPlan plan = lobby;
    plan.begin(8.1, true);      // the way to the spawn begins in a room
    CHECK(plan.start < plan.ending);
    plan.begin(8.1, false);
    CHECK(plan.start >= plan.ending);
    // The first moments of a start waver: Java's first word half a second late is no sign of anything.
    {
        StartGuess guess = after(9);
        const double before = guess.left(.6);
        for (const double t : {.7, .9, 1.1, 1.3})
            CHECK(guess.left(t) < before + .3);
    }
    // One slow start among the others does not make the next one slow, and the first one of a new build is remembered apart.
    QByteArray notes;
    for (const double whole : {8., 8.4, 31., 7.9})
        notes = StartGuess(notes, "v1", 16).save(whole);
    CHECK(StartGuess(notes, "v1", 16).whole() < 9);
    notes = StartGuess(notes, "v2", 16).save(19);
    CHECK(StartGuess(notes, "v2", 16).whole() < 9);
    CHECK(StartGuess(notes, "v3", 16).whole() == 19);
    CHECK(StartGuess("rubbish\n\n x\nwhole a b", "v1", 16).whole() == 16);
    // A film with 60 pictures a second everywhere but in its endings is never asked for more in a room.
    FilmPace slow(lobby);
    slow.expect(200);
    for (int i = 0; i < 300; ++i)
        slow.step(1 / 60.);
    CHECK(slow.speed() > .95 && slow.detail() == 0);
    QTextStream(stdout) << failures << " failed" << Qt::endl;
    return failures;
}
