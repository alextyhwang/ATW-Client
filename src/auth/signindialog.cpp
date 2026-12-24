//
// Microsoft device-code sign-in dialog. See signindialog.h.
//

#include "signindialog.h"

#include <QClipboard>
#include <QDesktopServices>
#include <QGuiApplication>
#include <QHBoxLayout>
#include <QLabel>
#include <QPushButton>
#include <QVBoxLayout>

#include "auth/accountstore.h"
#include "auth/msaauth.h"
#include "auth/passworddialog.h"

SignInDialog::SignInDialog(const QString& clientId, bool allowOffline, const QString& notice, QWidget* parent)
    : SetupDialog(QStringLiteral("Sign in with Microsoft"),
                  QStringLiteral("Type this code on the page that opens. Use the account that owns Minecraft."), parent),
      auth(new MsaAuth(clientId, this)), clientId(MsaAuth::resolveClientId(clientId)) {
    setWindowTitle(QStringLiteral("ATW Client - Sign in"));
    if (!notice.isEmpty())
        setHeading(QStringLiteral("Sign in again"), notice);

    codeLabel = new QLabel(QStringLiteral("--------"));
    codeLabel->setObjectName(QStringLiteral("setupCode"));
    codeLabel->setAlignment(Qt::AlignCenter);
    codeLabel->setFixedHeight(76);
    codeLabel->setTextInteractionFlags(Qt::TextSelectableByMouse);
    content->addWidget(codeLabel);

    retryButton = button(QStringLiteral("Try again"), false);
    retryButton->hide();
    connect(retryButton, &QPushButton::clicked, this, &SignInDialog::start);
    leading->addWidget(retryButton);
    if (allowOffline) {
        QPushButton* offlineButton = button(QStringLiteral("Play offline"), false);
        offlineButton->setToolTip(QStringLiteral("Start without an account. Online servers will reject you."));
        connect(offlineButton, &QPushButton::clicked, this, [this]() {
            offline = true;
            accept();
        });
        trailing->addWidget(offlineButton);
    }
    openButton = button(QStringLiteral("Copy code and open"), true);
    openButton->setEnabled(false);
    connect(openButton, &QPushButton::clicked, this, [this]() {
        QGuiApplication::clipboard()->setText(userCode);
        QDesktopServices::openUrl(verificationUri);
        setStatus(QStringLiteral("Code copied. Paste it on the Microsoft page, then sign in. This window continues by itself."));
    });
    trailing->addWidget(openButton);

    connect(auth, &MsaAuth::deviceCode, this, [this](const QString& code, const QUrl& uri) {
        userCode = code;
        verificationUri = uri;
        codeLabel->setText(code);
        openButton->setEnabled(true);
        openButton->setToolTip(uri.toString());
    });
    connect(auth, &MsaAuth::progress, this, [this](const QString& message) { setStatus(message); });
    connect(auth, &MsaAuth::succeeded, this, &SignInDialog::onSucceeded);
    connect(auth, &MsaAuth::failed, this, [this](const QString& message, bool) { onFailed(message); });
    connect(this, &QDialog::finished, auth, &MsaAuth::cancel);

    start();
}

void SignInDialog::start() {
    retryButton->hide();
    openButton->setEnabled(false);
    codeLabel->setText(QStringLiteral("--------"));
    auth->startDeviceLogin();
}

void SignInDialog::onSucceeded(const MinecraftAccount& account) {
    // Without a master password the system protects it. A failed file write must never sign out an existing account.
    AccountStore::SavedAccount saved{QString(), clientId, account};
    QString error;
    bool done = AccountStore::add(saved, masterPassword, &error);
    if (!done && masterPassword.isEmpty()) {
        // This computer has no place for secrets, or it is locked. A password of the player's own does without.
        AccountStore::log(QStringLiteral("The system could not protect the sign-in: ") + error);
        PasswordDialog passwordDialog(PasswordDialog::Mode::Create, account.name, QString(), false, this);
        if (passwordDialog.exec() == QDialog::Accepted) {
            masterPassword = passwordDialog.password();
            rememberIt = passwordDialog.remember();
            done = AccountStore::add(saved, masterPassword, &error);
        }
    }
    if (!done) {
        AccountStore::log(QStringLiteral("Sign-in could not be saved: ") + error);
        return onFailed(QStringLiteral("Signed in, but the account could not be saved. ") + error);
    }
    AccountStore::log(QStringLiteral("Signed in as %1.").arg(account.name));
    signedInName = account.name;
    if (masterPassword.isEmpty() || !rememberIt || !AccountStore::rememberPassword(saved.localId, masterPassword))
        AccountStore::forgetPassword();
    accept();
}

void SignInDialog::onFailed(const QString& message) {
    AccountStore::log(QStringLiteral("Sign-in failed: ") + message);
    setStatus(message, true);
    openButton->setEnabled(false);
    codeLabel->setText(QStringLiteral("--------"));
    retryButton->show();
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
