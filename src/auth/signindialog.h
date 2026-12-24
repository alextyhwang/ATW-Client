//
// Microsoft sign-in in a window of its own, for the launcher and atw-launch. The steps are in signinpanel.h.
// Accepting means an account was saved, or "Play offline" was chosen.
//

#ifndef ATW_AUTH_SIGNINDIALOG_H
#define ATW_AUTH_SIGNINDIALOG_H

#include "gui/widgets/setupdialog.h"

class SignInPanel;

class SignInDialog : public SetupDialog {
Q_OBJECT
public:
    SignInDialog(const QString& clientId, bool allowOffline, const QString& notice = QString(), QWidget* parent = nullptr);

    bool offlineChosen() const { return offline; }
    QString accountName() const;
    // Seals the new sign-in with this password instead of leaving it to the system.
    void useMasterPassword(const QString& password, bool remember);
    // The master password of the saved sign-in, empty when it has none.
    QString password() const;

    // Closing the window after the account was saved is no cancelling.
    void reject() override;

private:
    SignInPanel* panel;
    bool offline = false, done = false;
};

// Signs in one more account. If the saved ones have a master password, it gets the same one, which is asked for if it is not
// remembered; known is what this program knows of it. notice says why somebody has to sign in again. True when an account was saved.
bool signInAccount(const QString& clientId, QWidget* parent, const QString& known = QString(), const QString& notice = QString());
// The master password is forgotten: a new sign-in takes the place of the saved one and is protected by the system.
bool signInAnew(const QString& clientId, QWidget* parent);

// Gives the saved sign-ins a master password, which it asks for, or takes it away again. True when that was done.
bool changeMasterPassword(QWidget* parent);

#endif // ATW_AUTH_SIGNINDIALOG_H
