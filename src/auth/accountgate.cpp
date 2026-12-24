//
// Pre-launch account check for atw-launch. See accountgate.h.
//

#include "accountgate.h"

#include <QMessageBox>
#include <QPushButton>

#include "auth/passworddialog.h"
#include "auth/signindialog.h"

AccountGate::AccountGate(const QString& configuredClientId, QObject* parent)
    : QObject(parent), configuredClientId(configuredClientId) {}

bool AccountGate::willAsk() {
    AccountStore::SavedAccount account;
    switch (AccountStore::load(account)) {
    case AccountStore::LoadStatus::Locked:
        return AccountStore::rememberedPassword(account.localId).isEmpty();
    case AccountStore::LoadStatus::Ok:
        return false;
    default:
        return !AccountStore::hasUsableLunarAccount();
    }
}

void AccountGate::start() {
    QString error;
    switch (AccountStore::load(saved, password, &error)) {
    case AccountStore::LoadStatus::Ok:
        if (keepPassword)
            AccountStore::rememberPassword(saved.localId, password);
        keepPassword = false;
        return continueWithSaved();
    case AccountStore::LoadStatus::Locked:
        if (!triedRemembered) {
            triedRemembered = true;
            password = AccountStore::rememberedPassword(saved.localId);
            usingRemembered = !password.isEmpty();
            if (usingRemembered)
                return start();
        }
        return askPassword(QString());
    case AccountStore::LoadStatus::WrongPassword:
        if (usingRemembered) {
            // The saved sign-in came from elsewhere with another password.
            usingRemembered = false;
            password.clear();
            AccountStore::forgetPassword();
            return askPassword(QString());
        }
        AccountStore::log(QStringLiteral("Master password did not unlock the saved sign-in."));
        password.clear();
        return askPassword(QStringLiteral("That password didn't unlock the saved sign-in. Try again."));
    case AccountStore::LoadStatus::Unreadable:
        AccountStore::log(QStringLiteral("Saved sign-in could not be read; preserved it."));
        if (AccountStore::hasUsableLunarAccount())
            return emit ready(false);
        return askSignIn(QStringLiteral(
            "Your sign-in only opens on the computer it was made on. Sign in once more here."));
    case AccountStore::LoadStatus::Unavailable: {
        AccountStore::log(QStringLiteral("Saved sign-in is temporarily unavailable: ") + error);
        if (AccountStore::hasUsableLunarAccount())
            return emit ready(false);
        emit asking();
        QMessageBox box(QMessageBox::Warning, QStringLiteral("ATW Client"),
                        QStringLiteral("Your saved sign-in is temporarily unavailable. It has been preserved.\n\n") + error);
        QPushButton* retry = box.addButton(QStringLiteral("Try again"), QMessageBox::AcceptRole);
        QPushButton* offline = box.addButton(QStringLiteral("Play offline"), QMessageBox::DestructiveRole);
        QPushButton* anew = box.addButton(QStringLiteral("Sign in again"), QMessageBox::ActionRole);
        box.addButton(QMessageBox::Cancel);
        box.exec();
        if (box.clickedButton() == retry)
            return start();
        if (box.clickedButton() == anew)
            return askSignIn(QString());
        if (box.clickedButton() == offline)
            return emit ready(true);
        return emit cancelled();
    }
    case AccountStore::LoadStatus::Missing:
        // Packages made from a copied Lunar profile keep working until expiry.
        if (AccountStore::hasUsableLunarAccount())
            return emit ready(false);
        return askSignIn(QString());
    }
}

void AccountGate::continueWithSaved() {
    if (AccountStore::tokenIsFresh(saved.account))
        return useSaved();
    refreshSaved();
}

void AccountGate::askPassword(const QString& notice) {
    emit asking();
    PasswordDialog dialog(PasswordDialog::Mode::Unlock, saved.account.name, notice, true);
    if (dialog.exec() != QDialog::Accepted)
        return emit cancelled();
    switch (dialog.choice()) {
    case PasswordDialog::Choice::SignInAgain:
        return askSignIn(QString());
    case PasswordDialog::Choice::Offline:
        return emit ready(true);
    case PasswordDialog::Choice::Password:
        password = dialog.password();
        keepPassword = dialog.remember();
        if (!keepPassword)
            AccountStore::forgetPassword();
        return start();
    }
}

void AccountGate::refreshSaved() {
    if (!auth) {
        auth = new MsaAuth(saved.clientId.isEmpty() ? configuredClientId : saved.clientId, this);
        connect(auth, &MsaAuth::succeeded, this, [this](const MinecraftAccount& account) {
            saved.account = account;
            QString error;
            if (!AccountStore::save(saved, password, &error)) {
                AccountStore::log(QStringLiteral("Refreshed sign-in could not be saved: ") + error);
                emit asking();
                QMessageBox::warning(nullptr, QStringLiteral("ATW Client"),
                    QStringLiteral("Your Minecraft session was refreshed, but the saved sign-in could not be updated. "
                                   "You may need to sign in again next time.\n\n") + error);
            }
            AccountStore::log(QStringLiteral("Refreshed Minecraft session for %1.").arg(account.name));
            // Saving can fail before writing Lunar's token. Always publish the
            // refreshed session and confirm that write before starting Minecraft.
            useSaved();
        });
        connect(auth, &MsaAuth::failed, this, &AccountGate::onRefreshFailed);
    }
    auth->refresh(saved.account.refreshToken);
}

void AccountGate::onRefreshFailed(const QString& message, bool needsSignIn) {
    AccountStore::log(QStringLiteral("Session refresh failed: ") + message);
    if (needsSignIn) {
        return askSignIn(message);
    }
    // A short network outage should not block a token that still works.
    if (AccountStore::tokenIsFresh(saved.account, 60))
        return useSaved();

    emit asking();
    QMessageBox box(QMessageBox::Warning, QStringLiteral("ATW Client"),
                    QStringLiteral("Could not refresh your Minecraft sign-in.\n\n") + message);
    QPushButton* retry = box.addButton(QStringLiteral("Try again"), QMessageBox::AcceptRole);
    QPushButton* offline = box.addButton(QStringLiteral("Play offline"), QMessageBox::DestructiveRole);
    box.addButton(QMessageBox::Cancel);
    box.exec();
    if (box.clickedButton() == retry)
        return refreshSaved();
    if (box.clickedButton() == offline)
        return emit ready(true);
    emit cancelled();
}

void AccountGate::useSaved() {
    QString error;
    if (!AccountStore::writeLunarAccount(saved, &error)) {
        AccountStore::log(QStringLiteral("Could not update accounts.json: ") + error);
        emit asking();
        QMessageBox box(QMessageBox::Warning, QStringLiteral("ATW Client"),
                        QStringLiteral("Could not give Minecraft your signed-in session.\n\n") + error);
        QPushButton* retry = box.addButton(QStringLiteral("Try again"), QMessageBox::AcceptRole);
        box.addButton(QMessageBox::Cancel);
        box.exec();
        if (box.clickedButton() == retry)
            return useSaved();
        return emit cancelled();
    }
    emit ready(false);
}

void AccountGate::askSignIn(const QString& notice) {
    emit asking();
    SignInDialog dialog(configuredClientId, true, notice);
    if (dialog.exec() != QDialog::Accepted)
        return emit cancelled();
    password = dialog.password();
    emit ready(dialog.offlineChosen());
}
