//
// Master password for the saved sign-in (config/account.dat), in the first-run look.
// Create: choose one after a Microsoft sign-in (typed twice).
// Unlock: typed once on a PC, then remembered there unless the player turns that off.
//

#ifndef ATW_AUTH_PASSWORDDIALOG_H
#define ATW_AUTH_PASSWORDDIALOG_H

#include "gui/widgets/setupdialog.h"

class QCheckBox;

class PasswordDialog : public SetupDialog {
Q_OBJECT
public:
    enum class Mode { Create, Unlock };
    // What the user picked when the dialog was accepted.
    enum class Choice { Password, SignInAgain, Offline };

    PasswordDialog(Mode mode, const QString& accountName, const QString& notice = QString(),
                   bool allowOffline = false, QWidget* parent = nullptr);

    QString password() const;
    Choice choice() const { return picked; }
    // Whether ATW may keep the password on this PC.
    bool remember() const;

private:
    void submit();
    void pick(Choice choice);

    Mode mode;
    BlockPasswordEdit* passwordEdit;
    BlockPasswordEdit* confirmEdit = nullptr;
    QCheckBox* rememberBox = nullptr;
    Choice picked = Choice::Password;
};

#endif // ATW_AUTH_PASSWORDDIALOG_H
