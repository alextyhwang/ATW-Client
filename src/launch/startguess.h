//
// When the menu of a starting game will be there. The last starts of a version tell how long it takes and when each step on the way came: Java, the game's
// window, what it loads. Each step that comes sooner or later than then moves the guess, and so does one that is overdue, so a start that is faster or slower than usual is known
// long before its end. Without a last start there are usual steps.
//

#ifndef ATW_LAUNCH_STARTGUESS_H
#define ATW_LAUNCH_STARTGUESS_H

#include <QByteArray>
#include <QPair>
#include <QString>
#include <QVector>

class StartGuess {
public:
    // What save() wrote after earlier starts; empty before the first. build: which one of ours this is, because the first start of a new one takes much longer.
    // classic: 1.8.9, whose steps come in another order than those of the newer versions.
    StartGuess(const QByteArray& earlier, const QByteArray& build, double usual, bool classic = true);

    // Before anything has happened: seconds from the click to the menu.
    double whole() const { return expected; }
    // The same when earlier starts say it, otherwise 0.
    double usual() const { return wholes.isEmpty() ? 0 : expected; }
    // This step is reached. Counts once for each name.
    void reached(const QByteArray& step, double at);
    // Seconds from now until the menu; never quite nothing.
    double left(double now) const;
    // For the next starts, once the menu was there.
    QByteArray save(double menu) const;

private:
    struct Step { QByteArray name; double at; };
    double known(const QByteArray& step) const;

    QByteArray build;
    QVector<double> wholes;         // of the last starts, the newest first
    double firstOne = 0;            // of the last build's first start
    bool fresh = false;             // the first start of this build
    double expected = 0, scale = 1;
    double from = 0, at = 0;        // the last known step that was reached: when it came then, and now
    double thenWhole = 0;           // how long the start took whose steps are known
    QVector<Step> then, now;
};

#endif // ATW_LAUNCH_STARTGUESS_H
