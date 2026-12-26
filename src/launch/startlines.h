//
// The words of the loading picture, all of them. A start says one thing about ATW that helps the player, and says nothing about its own steps. Only what takes
// unusually long is explained. Why: docs/MOTION.md, "The words of a start". The game draws the same words, which the launcher leaves for it (LaunchShow, "line").
//

#ifndef ATW_LAUNCH_STARTLINES_H
#define ATW_LAUNCH_STARTLINES_H

#include <QString>
#include <QStringList>
#include <QVector>

namespace StartLines {

// ---- Why it takes long ----

extern const char* const kFirst;        // a newer version that is prepared now, for minutes
extern const char* const kOnce;         // something changed, and what is made now stays
extern const char* const kSlow;         // much longer than the last starts
extern const char* const kLong;         // long, and nobody knows how long the last ones took
QString signIn(const QString& whom);    // no answer yet from "Microsoft", "Xbox Live" or "Minecraft's sign-in"
extern const char* const kSlowSignIn;
// All that can stand there, for the test of their length.
QStringList reasons();

// ---- Something about ATW ----

struct Line {
    QString id, text;
};
// Those that are true for this version as the player has set it up, in their order. package: the folder with all of it. Reads a few small files.
QVector<Line> of(const QString& version, const QString& package);

// Which one comes next: one nobody has seen, then the one seen longest ago.
class Turn {
public:
    // seen: what save() gave after earlier starts.
    explicit Turn(const QVector<Line>& lines = {}, const QByteArray& seen = {});
    // The next one. Asked again without shown() it is another one, but the start after this begins with those that nobody had time to read.
    Line next();
    // It stood long enough to be read.
    void shown(const QString& id);
    bool changed() const { return news; }
    QByteArray save() const { return seen.join('\n').toUtf8(); }

private:
    QVector<Line> lines;
    QStringList seen, given;    // ids: the one seen last stands last; what this start has had
    bool news = false;
};

} // namespace StartLines

#endif // ATW_LAUNCH_STARTLINES_H
