//
// Makes sure atw-launch has a usable Minecraft account before starting the
// game: unlocks the saved sign-in with the master password, reuses a fresh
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
    static bool willAsk();
    // What opened the saved sign-in; empty before ready() and without a saved one.
    QString masterPassword() const { return password; }

signals:
    // A window is about to open; an animation over the screen has to make room.
    void asking();
    void ready(bool offline);
    void cancelled();

private:
    void continueWithSaved();
    void refreshSaved();
    void onRefreshFailed(const QString& message, bool needsSignIn);
    void useSaved();
    void askPassword(const QString& notice);
    bool upgradeLegacy();
    void askSignIn(const QString& notice);

    QString configuredClientId;
    AccountStore::SavedAccount saved;
    QString password;  // master password, typed now or remembered on this PC
    bool usingRemembered = false;
    bool triedRemembered = false;
    bool keepPassword = false;  // the user typed it and wants it remembered
    MsaAuth* auth = nullptr;
};

#endif // ATW_AUTH_ACCOUNTGATE_H
