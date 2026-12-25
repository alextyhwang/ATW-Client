#include "startguess.h"

#include <algorithm>

namespace {
constexpr int kStarts = 5;          // so many are remembered
constexpr double kFirst = 1.15;     // the first start of a build against a usual one, when nobody knows
constexpr double kTrust = .6;       // how much one step moves the guess
constexpr double kTell = .2;        // a step before this part of a start makes it less short: Java itself begins ten times as fast when its files were read lately, and the rest does not
constexpr double kEarly = .8;       // steps before that say little: they are late by half a second for nothing
constexpr double kGrace = .4;       // so much a step may be late before that means anything
constexpr double kLeast = .4;       // there is always something left before the menu is drawn
// Where the steps of a start usually are between the click and the menu, for a computer that has never started this one. The names are those LaunchShow::watch gives.
struct Usual { const char* name; double part; };
const Usual kClassic[] = {{"java Setting up the game", .27}, {"window", .46}, {"game", .70}, {"game 75", .90}, {"game 90", .91}},
    kNewer[] = {{"java Setting up the game", .54}, {"game", .69}, {"game 75", .73}, {"game 90", .77}, {"window", .92}};
}

// Lines: "build B", "first 21.5", "whole 8.1 8.3 7.9", and "step 2.4 window" for each step of the start that was most like the others.
StartGuess::StartGuess(const QByteArray& earlier, const QByteArray& build, double usual, bool classic) : build(build), expected(usual) {
    QByteArray before;
    for (const QByteArray& line : earlier.split('\n')) {
        const int gap = int(line.indexOf(' '));
        if (gap < 0)
            continue;
        const QByteArray kind = line.left(gap), rest = line.mid(gap + 1).trimmed();
        if (kind == "build")
            before = rest;
        else if (kind == "first")
            firstOne = rest.toDouble();
        else if (kind == "whole") {
            for (const QByteArray& each : rest.split(' '))
                if (each.toDouble() > 0 && wholes.size() < kStarts)
                    wholes << each.toDouble();
        } else if (kind == "step" && rest.contains(' ')) {
            const int second = int(rest.indexOf(' '));
            if (rest.left(second).toDouble() > 0)
                then << Step{rest.mid(second + 1), rest.left(second).toDouble()};
        } else if (kind == "steps")
            thenWhole = rest.toDouble();
    }
    fresh = before != build;
    if (!wholes.isEmpty()) {
        // One slow start among them says nothing about the next.
        QVector<double> sorted = wholes;
        std::sort(sorted.begin(), sorted.end());
        expected = sorted[(sorted.size() - 1) / 2];
        if (fresh)
            expected = std::max(expected, firstOne > 0 ? firstOne : expected * kFirst);
    }
    if (thenWhole <= 0) {
        then.clear();
        thenWhole = expected;
        for (const Usual& each : classic ? kClassic : kNewer)
            then << Step{each.name, each.part * expected};
    }
    std::sort(then.begin(), then.end(), [](const Step& a, const Step& b) { return a.at < b.at; });
    scale = expected / thenWhole;
}

double StartGuess::known(const QByteArray& step) const {
    for (const Step& each : then)
        if (each.name == step)
            return each.at;
    return -1;
}

void StartGuess::reached(const QByteArray& step, double seconds) {
    if (std::any_of(now.begin(), now.end(), [&](const Step& each) { return each.name == step; }))
        return;
    now << Step{step, seconds};
    const double was = known(step);
    if (was <= from || was < kEarly)
        return;
    // How fast it is on the way so far, and on the last part of it.
    const double all = seconds / was, part = was - from > .4 ? (seconds - at) / (was - from) : all;
    const double found = std::min(6., std::max(.4, .5 * all + .5 * part));
    scale += (found - scale) * kTrust * (found < scale ? std::min(1., was / (kTell * thenWhole)) : 1.);
    from = was;
    at = seconds;
}

double StartGuess::left(double seconds) const {
    double slow = scale;
    // The next step has not come although it should have.
    for (const Step& each : then)
        if (each.at > from + .05 && each.at >= kEarly && !std::any_of(now.begin(), now.end(), [&](const Step& one) { return one.name == each.name; })) {
            slow = std::max(slow, (seconds - at - kGrace) / std::max(.8, each.at - from));
            break;
        }
    const double rest = at + (thenWhole - from) * slow - seconds;
    // All steps are over: soon, and a little less soon the longer it takes.
    const double late = seconds - at - (thenWhole - from) * scale;
    return std::max({kLeast, rest, late > 0 ? kLeast + .3 * late : 0.});
}

QByteArray StartGuess::save(double menu) const {
    QVector<double> next = wholes;
    double first = firstOne;
    if (fresh && !wholes.isEmpty())
        first = menu;
    else
        next.prepend(menu);
    next.resize(std::min<int>(kStarts, int(next.size())));
    QByteArray text = "build " + build + "\n";
    if (first > 0)
        text += "first " + QByteArray::number(first, 'f', 2) + "\n";
    text += "whole";
    for (const double each : next)
        text += ' ' + QByteArray::number(each, 'f', 2);
    // The steps of a usual start: not of a build's first one, and not of one that took much longer than the others.
    const bool usual = !(fresh && !wholes.isEmpty()) && (wholes.isEmpty() || menu < 1.5 * expected);
    const QVector<Step>& steps = usual && !now.isEmpty() ? now : then;
    const double whole = usual && !now.isEmpty() ? menu : thenWhole;
    text += "\nsteps " + QByteArray::number(whole, 'f', 2);
    for (const Step& each : steps)
        text += "\nstep " + QByteArray::number(each.at, 'f', 2) + ' ' + each.name;
    return text + "\n";
}
