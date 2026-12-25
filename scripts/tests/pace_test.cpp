// The pace of the flight (launch/film.h) without a film: starts as short and as long as there are, right and wrong guesses. The camera always comes to rest on the
// menu's picture, soon after the menu is ready, never backwards, never still, and never with a jump in its speed.
// And which picture a real package begins with, from the files the last start left.
//   pace_test [trace]
#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QProcess>
#include <QTextStream>

#include <algorithm>
#include <cmath>

#include "core/look/scenes.h"
#include "launch/film.h"
#include "util/fs.h"

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

struct Case { double guess, real, told; };      // how long the last start took, this one, and when the game began to tell

static void fly(const FilmPlan& films, const Case& each, double card, bool trace) {
    FilmPlan plan = films;
    plan.begin(each.guess, false);
    FilmPace pace(plan);
    const double dt = 1 / 60., from = .92;
    const double after = std::max(1., (each.guess) * .3);
    double t = from, fastest = 0, slowest = 9, kink = 0, before = pace.at(), rate = 1, ready = 0, rest = 0;
    int jumps = 0;
    bool tooFar = false;
    while (t < 200 && !pace.arrived()) {
        if (t < each.real) {
            const bool sure = t > each.told;
            pace.expect(sure ? std::max(.4, each.real - t) : std::max(after, each.guess - t), sure);
        } else {
            if (!ready) {
                ready = t;
                rest = plan.end - pace.at();
            }
            pace.hurry(std::min(10., card * .75));
        }
        pace.step(dt);
        tooFar |= pace.tooFar();
        if (pace.jumps() == jumps && !pace.arrived()) {      // the last step is only as long as the rest
            const double now = (pace.at() - before) / dt;
            kink = std::max(kink, std::abs(now - rate));
            rate = now;
            slowest = std::min(slowest, now);
            fastest = std::max(fastest, now);
        }
        jumps = pace.jumps();
        before = pace.at();
        t += dt;
    }
    if (trace)
        QTextStream(stdout) << QStringLiteral("%1: last %2 s, now %3 s: from %4, %5 s of film left when the menu is there, arrived %6 s later, speed %7 to %8, largest step %9").arg(plan.name).arg(each.guess).arg(each.real)
            .arg(plan.start).arg(rest, 0, 'f', 1).arg(t - ready, 0, 'f', 2).arg(slowest, 0, 'f', 3).arg(fastest, 0, 'f', 1).arg(kink, 0, 'f', 2) << Qt::endl;
    CHECK(pace.arrived() && ready > 0 && !tooFar);
    CHECK(t - ready > .5 && t - ready < 3.3);   // it is always seen, and nobody waits long
    CHECK(slowest > .001 && rest > 1);
    CHECK(kink < 1.2);
    // On its last moments the menu's own picture comes over the film's.
    CHECK(pace.settled() > .9);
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
    put(QStringLiteral("branding/film/1.8.9.json"), R"({"starts": [7, 28, 32, 35], "start": 7, "rooms": [0, 14.0], "ending": 28.0, "end": 42.983, "spawn": 43.0, "spawnEnd": 59.983})");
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
    put(last, "30");
    begins(7, "/1.8.9.jpg");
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
    const bool trace = argc > 1 && !qstrcmp(argv[1], "trace");
    FilmPlan lobby, cave;
    lobby.name = QStringLiteral("1.8.9");
    lobby.starts = {7, 28, 32, 35};
    lobby.start = 7;
    lobby.rooms = {0, 14};
    lobby.ending = 28;
    lobby.end = 42.983;
    lobby.spawn = 43;
    lobby.spawnEnd = 59.983;
    cave.name = QStringLiteral("26.4");
    cave.starts = {4.2, 21, 24};
    cave.start = 4.2;
    cave.rooms = {0, 11.4167};
    cave.ending = 22.8333;
    cave.end = 31.816;
    for (const FilmPlan& plan : {lobby, cave}) {
        for (const double real : {4., 6., 8.1, 10., 15., 22., 30., 60.})
            for (const double off : {.8, 1., 1.3})
                fly(plan, {real / off, real, real * .7}, 12, trace && off == 1);
        // A first start, and one that is far from the last.
        fly(plan, {plan.spawn ? 16. : 27., 8, 6}, 12, trace);
        fly(plan, {8, 40, 30}, 12, trace);
        fly(plan, {40, 9, 7}, 12, trace);
    }
    FilmPlan plan = lobby;
    plan.begin(8.1, true);      // the way to the spawn begins in a room
    CHECK(plan.start < plan.ending);
    plan.begin(8.1, false);
    CHECK(plan.start >= plan.ending);
    // A slow card says that it cannot, instead of letting the player wait.
    FilmPace slow(lobby);
    slow.step(.1);
    slow.hurry(1.5);
    CHECK(slow.tooFar());
    QTextStream(stdout) << failures << " failed" << Qt::endl;
    return failures;
}
