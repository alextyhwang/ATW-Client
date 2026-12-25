//
// Puts the files of an update in the place of the old ones, and back. Only names change: a file that is here goes to update-files/old, and the new one comes
// from update-files/new. That needs no room on the disk, Windows allows it for programs that run, and what is where says how far it got. So it can be
// finished or taken back from any point, also by the next start after the power went. A file has a second name while it is exchanged, and the Mac
// exchanges two folders in one step, so there is a launcher to start at every moment.
//
// update-files/
//   parts      what was downloaded             new        complete files, checked
//   ready.json what new has to do              old        the files that were here, until the new launcher has started
//   state      one word, see below             bad        the build that did not start
//

#ifndef ATW_UPDATER_SWAP_H
#define ATW_UPDATER_SWAP_H

#include <QByteArray>
#include <QPair>
#include <QString>
#include <QStringList>
#include <QVector>

#include <functional>

class Swap {
public:
    // Swapping, Back: names are being changed. Fresh: done, and the new launcher has not run yet. Tried: it was started. Started: its window was there.
    enum class State { None, Swapping, Back, Fresh, Tried, Started };

    // What is in new, written when all of it is there.
    struct Ready {
        qint64 from = 0, build = 0;
        QString old, version;               // numbers for the player
        QStringList news;
        QStringList put, remove;            // files and, on the Mac, whole programs
        QVector<QPair<QString, QByteArray>> sums;       // of every file in new
        bool big = true;                    // with the whole scene
        QString inner, innerOld;            // our own count of the new one and of the one it was, on the nightly track
        bool valid() const { return build > 0; }
    };

    explicit Swap(const QString& root) : root(root) {}

    static QString folder(const QString& root) { return root + QStringLiteral("/update-files"); }
    QString path(const QString& name) const { return folder(root) + QLatin1Char('/') + name; }

    State state() const;
    bool set(State state) const;
    Ready ready() const;
    bool write(const Ready& ready) const;
    // Whether the files in new are still the ones that were checked. tell gets how much of them is done, up to 1.
    bool whole(const Ready& ready, const std::function<void(double)>& tell = {}) const;

    // Waits for a virus scanner that holds a file. False: something stayed locked, and everything is as it was before.
    bool forward(const Ready& ready, const std::function<void(double)>& tell = {}) const;
    bool back(const Ready& ready) const;
    // Forgets the update, the old files and everything about them.
    bool clean() const;

    // Whether one of the package's other programs runs, such as the game.
    static bool busy(const QString& root);

    // First in main() of both programs.
    enum class Start {
        Go,
        Again,      // the programs are others now: start this one again and end
        Leave       // another launcher is just changing them
    };
    // window: the launcher's own window opens next. updated: the old launcher started this one and waits for it.
    static Start settle(const QString& root, bool window, bool updated = false);

private:
    // Whether the program at this place, a folder on the Mac, is the new one.
    bool isNew(const Ready& ready, const QString& name) const;
    const QString root;
};

#endif // ATW_UPDATER_SWAP_H
