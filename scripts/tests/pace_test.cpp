// The pace of the flight (launch/film.h) without a film: starts as short and as long as there are, right and wrong guesses. The camera always comes to rest on the
// menu's picture, soon after the menu is ready, never backwards, never still, and never with a jump in its speed.
//   pace_test [trace]
#include <QTextStream>

#include <algorithm>
#include <cmath>

#include "launch/film.h"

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

int main(int argc, char* argv[]) {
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
