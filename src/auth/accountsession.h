//
// The saved sign-in while the launcher's window is open: one for the whole window, so that a password is typed once and
// everybody who waits for the account hears of it. The skin pages use its Minecraft token, LAUNCH hands its password on.
// The work itself is in accountwork.h; atw-launch keeps its own check (accountgate.h).
//

#ifndef ATW_AUTH_ACCOUNTSESSION_H
#define ATW_AUTH_ACCOUNTSESSION_H

#include <QList>
#include <QObject>

#include "auth/accountwork.h"

class AccountSession : public QObject {
    Q_OBJECT
public:
    using Status = AccountWork::Status;
    explicit AccountSession(const QString& configuredClientId, QObject* parent = nullptr);

    // Each of these ends with changed(), after a first one when a new token has to be fetched. Nothing opens a window.
    void open(bool renew = false);
    void unlock(const QString& password, bool remember);
    void protect(const QString& after, bool remember);
    // Another account is the current one, or the same one signed in again. What is known of the password stays: they often
    // have the same.
    void reset(const QString& password = QString());

    // False until the first answer about the current account.
    bool known() const { return answered; }
    const AccountWork::Answer& last() const { return answer; }
    Status status() const { return answer.status; }
    // Whether the player has to type the master password before anything goes on. Cheap, and works before the first answer.
    bool needsPassword() const;
    // The master password if it was typed since the launcher opened, otherwise empty.
    QString password() const { return secret; }

signals:
    void changed();

private:
    void add(const AccountWork::Order& order);
    void next();

    QString configuredClientId, secret;
    AccountWork* work;
    AccountWork::Answer answer;
    QList<AccountWork::Order> waiting;
    bool answered = false, busy = false, outdated = false;
};

#endif // ATW_AUTH_ACCOUNTSESSION_H
