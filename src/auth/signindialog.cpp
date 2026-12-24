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
        offlineButton->setToolTip(QStringLiteral("Start without an account. Online servers will reject you."));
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

bool signInAccount(const QString& clientId, QWidget* parent) {
    // An account with a master password is followed by more under the same one.
    QString password;
    bool keep = false;
    AccountStore::SavedAccount saved;
    if (AccountStore::load(saved) == AccountStore::LoadStatus::Locked) {
        password = AccountStore::rememberedPassword(saved.localId);
        keep = !password.isEmpty();
        QString notice;
        while (AccountStore::load(saved, password) != AccountStore::LoadStatus::Ok) {
            PasswordDialog dialog(PasswordDialog::Mode::Unlock, saved.account.name, notice, false, parent);
            if (dialog.exec() != QDialog::Accepted)
                return false;
            if (dialog.choice() != PasswordDialog::Choice::Password) {
                // Forgotten: the new sign-in gets a password of its own.
                password.clear();
                break;
            }
            password = dialog.password();
            keep = dialog.remember();
            notice = QStringLiteral("That password didn't unlock the saved sign-in. Try again.");
        }
    }
    SignInDialog dialog(clientId, false, QString(), parent);
    if (!password.isEmpty())
        dialog.useMasterPassword(password, keep);
    return dialog.exec() == QDialog::Accepted;
}

bool changeMasterPassword(QWidget* parent) {
    AccountStore::SavedAccount saved;
    const bool has = AccountStore::isPasswordProtected();
    QString before, after, notice;
    bool keep = false;
    if (has) {
        before = AccountStore::load(saved) == AccountStore::LoadStatus::Locked ? AccountStore::rememberedPassword(saved.localId) : QString();
        while (AccountStore::load(saved, before) != AccountStore::LoadStatus::Ok) {
            PasswordDialog dialog(PasswordDialog::Mode::Unlock, saved.account.name, notice, false, parent);
            if (dialog.exec() != QDialog::Accepted || dialog.choice() != PasswordDialog::Choice::Password)
                return false;
            before = dialog.password();
            notice = QStringLiteral("That password didn't unlock the saved sign-in. Try again.");
        }
    } else {
        if (AccountStore::load(saved) != AccountStore::LoadStatus::Ok)
            return false;
        PasswordDialog dialog(PasswordDialog::Mode::Create, saved.account.name, QString(), false, parent);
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
