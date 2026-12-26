//
// Microsoft sign-in dialog. See signindialog.h.
//

#include "signindialog.h"

#include <QHBoxLayout>
#include <QPushButton>
#include <QVBoxLayout>

#include "auth/accountstore.h"
#include "auth/passworddialog.h"
#include "auth/signinpanel.h"

SignInDialog::SignInDialog(const QString& clientId, bool allowOffline, const QString& notice, QWidget* parent)
    : SetupDialog(notice.isEmpty() ? QStringLiteral("Sign in to play online") : QStringLiteral("Sign in again"),
                  notice.isEmpty() ? QStringLiteral("Use the Microsoft account that owns Minecraft.") : notice, parent),
      panel(new SignInPanel(clientId)) {
    setWindowTitle(QStringLiteral("ATW Client - Sign in"));
    content->addSpacing(24);
    content->addWidget(panel);
    if (allowOffline) {
        QPushButton* offlineButton = button(QStringLiteral("Play offline"), false);
        offlineButton->setToolTip(QStringLiteral("Online servers will reject you"));
        connect(offlineButton, &QPushButton::clicked, this, [this]() {
            panel->cancel();
            offline = true;
            accept();
        });
        trailing->addWidget(offlineButton);
    }
    QPushButton* close = button(QStringLiteral("Close"), false);
    connect(close, &QPushButton::clicked, this, &SignInDialog::reject);
    trailing->addWidget(close);
    connect(panel, &SignInPanel::saved, this, [this]() { done = true; });
    connect(panel, &SignInPanel::finished, this, &QDialog::accept);
}

QString SignInDialog::accountName() const {
    return panel->accountName();
}

QString SignInDialog::password() const {
    return panel->masterPassword();
}

void SignInDialog::useMasterPassword(const QString& password, bool remember) {
    panel->useMasterPassword(password, remember);
}

void SignInDialog::reject() {
    if (done)
        return accept();
    panel->cancel();
    SetupDialog::reject();
}

// Opens the saved sign-in for this program, asking for its master password if nobody knows it. False when that was cancelled;
// password is empty afterwards when it was forgotten.
static bool openSaved(QString& password, bool& keep, QWidget* parent) {
    AccountStore::SavedAccount saved;
    if (AccountStore::open(saved, password) == AccountStore::LoadStatus::Ok) {
        keep = AccountStore::remembersPassword();
        return true;
    }
    if (!AccountStore::isPasswordProtected())
        return true;
    PasswordDialog dialog(PasswordDialog::Mode::Unlock, false, parent);
    dialog.checkWith([](const QString& typed) {
        AccountStore::SavedAccount account;
        return AccountStore::load(account, typed) == AccountStore::LoadStatus::Ok;
    });
    if (dialog.exec() != QDialog::Accepted)
        return false;
    keep = dialog.remember();
    password = dialog.choice() == PasswordDialog::Choice::Password ? dialog.password() : QString();
    return true;
}

bool signInAccount(const QString& clientId, QWidget* parent, const QString& known, const QString& notice) {
    // An account with a master password is followed by more under the same one. If it was forgotten, the system protects the new one, and also if
    // nobody knows it here and nothing says that the player ever wanted one: then there is no question about it.
    QString password = known;
    bool keep = false;
    AccountStore::SavedAccount saved;
    if (AccountStore::isPasswordProtected() && (AccountStore::choseMasterPassword() || AccountStore::open(saved, password) == AccountStore::LoadStatus::Ok)
            && !openSaved(password, keep, parent))
        return false;
    SignInDialog dialog(clientId, false, notice, parent);
    if (AccountStore::isPasswordProtected() && !password.isEmpty())
        dialog.useMasterPassword(password, keep);
    return dialog.exec() == QDialog::Accepted;
}

bool signInAnew(const QString& clientId, QWidget* parent) {
    return SignInDialog(clientId, false, QStringLiteral("You can set a new master password in the Game tab."), parent).exec() == QDialog::Accepted;
}

bool changeMasterPassword(QWidget* parent) {
    const bool has = AccountStore::isPasswordProtected();
    QString before, after;
    bool keep = false;
    if (!openSaved(before, keep, parent) || (has && before.isEmpty()))
        return false;
    AccountStore::SavedAccount saved;
    if (AccountStore::load(saved, before) != AccountStore::LoadStatus::Ok)
        return false;
    if (!has) {
        PasswordDialog dialog(PasswordDialog::Mode::Create, false, parent);
        if (dialog.exec() != QDialog::Accepted)
            return false;
        after = dialog.password();
        keep = dialog.remember();
    }
    QString error;
    if (!AccountStore::changePassword(before, after, &error)) {
        AccountStore::log(QStringLiteral("The protection of the sign-in could not be changed: ") + error);
        return false;
    }
    if (after.isEmpty() || !keep || !AccountStore::rememberPassword(saved.localId, after))
        AccountStore::forgetPassword();
    AccountStore::log(after.isEmpty() ? QStringLiteral("The sign-in is protected by the system.") : QStringLiteral("The sign-in is protected by a master password."));
    return true;
}
