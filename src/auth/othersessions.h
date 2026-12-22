//
// Renews the saved accounts that are not playing, while the game starts, so that switching
// to one of them inside the game works. Silent: an account that fails keeps its old token
// and the game marks it as signed out.
//

#ifndef ATW_AUTH_OTHERSESSIONS_H
#define ATW_AUTH_OTHERSESSIONS_H

#include <QElapsedTimer>
#include <QObject>
#include <QStringList>

class OtherSessions : public QObject {
    Q_OBJECT
public:
    explicit OtherSessions(const QString& configuredClientId, QObject* parent = nullptr);
    void start(const QString& password);

private:
    void next();

    QString configuredClientId, password;
    QStringList waiting;
    QElapsedTimer sinceStart;
};

#endif // ATW_AUTH_OTHERSESSIONS_H
