//
// The saved account's Minecraft token for the launcher's own pages. Uses the remembered
// master password and refreshes an old token without a window; it only says when the
// player is needed. atw-launch keeps its own check (accountgate.h).
//

#ifndef ATW_AUTH_ACCOUNTSESSION_H
#define ATW_AUTH_ACCOUNTSESSION_H

#include <QObject>

#include "auth/accountstore.h"

class AccountSession : public QObject {
    Q_OBJECT
public:
    explicit AccountSession(const QString& configuredClientId, QObject* parent = nullptr);

    // Answers with one signal. renew asks for a new token even if the saved one looks good.
    void start(bool renew = false);
    // Asks for the master password, then goes on as start() does.
    void unlock(QWidget* parent);

signals:
    void ready(const QString& id, const QString& token);
    void locked();
    void signedOut();
    void failed(const QString& message);

private:
    struct Loaded {
        AccountStore::LoadStatus status;
        AccountStore::SavedAccount saved;
        QString password, error;
    };
    void take(const Loaded& loaded);
    void refresh();
    void finish(const MinecraftAccount& account);

    QString configuredClientId;
    AccountStore::SavedAccount saved;
    QString password;           // kept while the launcher runs, so one unlock is enough
    bool keepPassword = false;
    bool renewing = false;
    bool loading = false;
};

#endif // ATW_AUTH_ACCOUNTSESSION_H
