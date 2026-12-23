//
// Microsoft device-code sign-in dialog shared by atw-launch and atw-config.
// Accepting means an account was saved, or "Play offline" was chosen.
//

#ifndef ATW_AUTH_SIGNINDIALOG_H
#define ATW_AUTH_SIGNINDIALOG_H

#include <QUrl>

#include "gui/widgets/setupdialog.h"

class QLabel;
class QPushButton;
class MsaAuth;
struct MinecraftAccount;

class SignInDialog : public SetupDialog {
Q_OBJECT
public:
    SignInDialog(const QString& clientId, bool allowOffline, const QString& notice = QString(), QWidget* parent = nullptr);

    bool offlineChosen() const { return offline; }
    QString accountName() const { return signedInName; }
    // Seals the new sign-in with this password instead of asking for one.
    void useMasterPassword(const QString& password, bool remember) { masterPassword = password; rememberIt = remember; }
    // The master password chosen for the saved sign-in (empty if offline).
    QString password() const { return masterPassword; }

private:
    void start();
    void onSucceeded(const MinecraftAccount& account);
    void onFailed(const QString& message);

    MsaAuth* auth;
    QString clientId;
    QLabel* codeLabel;
    QPushButton* openButton;
    QPushButton* retryButton;
    QString userCode;
    QUrl verificationUri;
    QString signedInName;
    QString masterPassword;
    bool offline = false;
    bool rememberIt = false;
};

// Signs in one more account under the master password the saved ones have, which is asked for
// if it is not remembered. True when an account was saved.
bool signInAccount(const QString& clientId, QWidget* parent);

#endif // ATW_AUTH_SIGNINDIALOG_H
