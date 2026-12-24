//
// What happens between LAUNCH and the game's own window, in a few words for the loading picture. Lunar, Fabric and Weave write into the game's
// log what they are at; the words come from there, so nothing has to be added to the game for them.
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
    // At once.
    void say(const QString& words);
    // Only when what happens now is not over by then. Another call takes its place.
    void sayLater(const QString& words, int ms);
    // Java was started and writes into this file. first: this version has not been started before.
    void follow(const QString& log, bool first);
    // The words for a line of the log, or an empty string.
    static QString of(const QByteArray& line, bool first);

private:
    void read();

    QTimer later, reading;
    QString next, said, path;
    QByteArray rest;
    qint64 at = 0;
    bool first = false, preparing = false;
};

#endif // ATW_LAUNCH_STARTWORDS_H
