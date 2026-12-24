#include "accountsession.h"

#include <QCoreApplication>
#include <QPointer>
#include <QThreadPool>

#include "auth/passworddialog.h"
#include "auth/signindialog.h"

AccountSession::AccountSession(const QString& configuredClientId, QObject* parent)
    : QObject(parent), configuredClientId(configuredClientId) {}

void AccountSession::start(bool renew) {
    renewing = renewing || renew;
    if (loading)
        return;
    loading = true;
    // Turning a password into a key takes a moment on purpose, so not on this thread.
    QPointer<AccountSession> self(this);
    QThreadPool::globalInstance()->start([self, password = password]() {
        Loaded loaded;
        loaded.password = password;
        loaded.status = AccountStore::load(loaded.saved, loaded.password, &loaded.error);
        if (loaded.status == AccountStore::LoadStatus::Locked) {
            loaded.password = AccountStore::rememberedPassword(loaded.saved.localId);
            if (!loaded.password.isEmpty())
                loaded.status = AccountStore::load(loaded.saved, loaded.password);
        }
        QMetaObject::invokeMethod(QCoreApplication::instance(), [self, loaded]() {
            if (self)
                self->take(loaded);
        }, Qt::QueuedConnection);
    });
}

void AccountSession::take(const Loaded& loaded) {
    loading = false;
    const bool renew = renewing;
    renewing = false;
    saved = loaded.saved;
    switch (loaded.status) {
    case AccountStore::LoadStatus::Ok:
        password = loaded.password;
        if (keepPassword)
            AccountStore::rememberPassword(saved.localId, password);
        keepPassword = false;
        if (!renew && AccountStore::tokenIsFresh(saved.account))
            return finish(saved.account);
        return refresh();
    case AccountStore::LoadStatus::Locked:
    case AccountStore::LoadStatus::WrongPassword:
        password.clear();
        keepPassword = false;
        emit locked();
        return;
    default: {
        // Packages made from a copied Lunar profile have no file of ours.
        MinecraftAccount account;
        if (AccountStore::lunarSession(account))
            return finish(account);
        if (loaded.status == AccountStore::LoadStatus::Unavailable)
            emit failed(loaded.error);
        else
            emit signedOut();
    }
    }
}

void AccountSession::refresh() {
    MsaAuth* auth = new MsaAuth(saved.clientId.isEmpty() ? configuredClientId : saved.clientId, this);
    connect(auth, &MsaAuth::succeeded, this, [this, auth](const MinecraftAccount& account) {
        auth->deleteLater();
        saved.account = account;
        QString error;
        if (!AccountStore::save(saved, password, &error))
            AccountStore::log(QStringLiteral("Refreshed sign-in could not be saved: ") + error);
        finish(account);
    });
    connect(auth, &MsaAuth::failed, this, [this, auth](const QString& message, bool needsSignIn) {
        auth->deleteLater();
        AccountStore::log(QStringLiteral("Session refresh for the Skin tab failed: ") + message);
        if (needsSignIn)
            emit signedOut();
        else if (AccountStore::tokenIsFresh(saved.account, 60))
            finish(saved.account);
        else
            emit failed(QStringLiteral("Microsoft's sign-in could not be reached. Check your internet connection."));
    });
    auth->refresh(saved.account.refreshToken);
}

void AccountSession::finish(const MinecraftAccount& account) {
    emit ready(account.uuid, account.accessToken);
}

void AccountSession::unlock(QWidget* parent) {
    PasswordDialog dialog(PasswordDialog::Mode::Unlock, saved.account.name, QString(), false, parent);
    if (dialog.exec() != QDialog::Accepted) {
        emit locked();
        return;
    }
    if (dialog.choice() == PasswordDialog::Choice::SignInAgain) {
        SignInDialog signIn(configuredClientId, false, QString(), parent);
        signIn.exec();
        password = signIn.password();
        return start();
    }
    password = dialog.password();
    keepPassword = dialog.remember();
    start();
}
