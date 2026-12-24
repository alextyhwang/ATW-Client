//
// Makes sure atw-launch has a usable Minecraft account before starting the
// game: opens the saved sign-in, asks for its master password if it has one, reuses a fresh
// token or refreshes it silently, or asks the user to sign in.
//

#ifndef ATW_AUTH_ACCOUNTGATE_H
#define ATW_AUTH_ACCOUNTGATE_H

#include <QObject>

#include "auth/accountstore.h"

class AccountGate : public QObject {
Q_OBJECT
public:
    explicit AccountGate(const QString& configuredClientId, QObject* parent = nullptr);

    void start();
    // Whether start() is likely to open a window before the game can run.
    bool willAsk() const;
    // The master password, if the launcher's window knows it already.
    void setPassword(const QString& typed) { password = typed; }
    // What opened the saved sign-in; empty before ready() and when it needs none.
    QString masterPassword() const { return password; }

signals:
    // A window is about to open; an animation over the screen has to make room.
    void asking();
    // The session is being renewed and these have to answer now: Microsoft, Xbox Live, Minecraft.
    void waiting(const QString& forWhom);
    void ready(bool offline);
    void cancelled();

private:
    void continueWithSaved();
    void refreshSaved();
    void onRefreshFailed(const QString& message, bool needsSignIn);
    void useSaved();
    void askPassword();
    void askSignIn(const QString& notice);

    QString configuredClientId;
    AccountStore::SavedAccount saved;
    QString password;  // master password: typed now, typed in the window, or remembered on this PC
    MsaAuth* auth = nullptr;
};

#endif // ATW_AUTH_ACCOUNTGATE_H
