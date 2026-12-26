//
// What atw-launch tells the loading picture. The steps between LAUNCH and the game's own window are for its guess of when the menu comes (startguess.h); no player reads
// them. Lunar, Fabric and Weave write into the game's log what they are at, so nothing has to be added to the game for them. A player reads only why a start takes longer (startlines.h).
//

#ifndef ATW_LAUNCH_STARTWORDS_H
#define ATW_LAUNCH_STARTWORDS_H

#include <QObject>
#include <QString>
#include <QTimer>

class StartWords : public QObject {
    Q_OBJECT
public:
    explicit StartWords(QObject* parent = nullptr);
    // What happens now.
    void step(const QString& name);
    // Why it takes long, for the player. Empty: it does not.
    void explain(const QString& why);
    // Only when that is still so by then. Another explanation takes its place.
    void explainLater(const QString& why, int ms);
    // Java was started and writes into this file. firstOfMany: a newer version that has not been started before, which may take minutes.
    void follow(const QString& log, bool firstOfMany);
    // The step a line of the log stands for, or an empty string.
    static QString of(const QByteArray& line);
    // Lunar keeps the classes of this start for the next ones, which takes several times as long as reading them.
    static bool records(const QByteArray& line);

private:
    void read();

    QTimer later, reading;
    QString next, now, said, path;
    QByteArray rest;
    qint64 at = 0;
    bool first = false;
};

#endif // ATW_LAUNCH_STARTWORDS_H
