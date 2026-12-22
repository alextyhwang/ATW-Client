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
    // The session is saved only under a master password: the one the other accounts have,
    // or one the user chooses now.
    if (masterPassword.isEmpty()) {
        PasswordDialog passwordDialog(PasswordDialog::Mode::Create, account.name, QString(), false, this);
        if (passwordDialog.exec() != QDialog::Accepted) {
            AccountStore::log(QStringLiteral("Sign-in not saved: no master password was chosen."));
            return onFailed(QStringLiteral("Signed in, but not saved: ATW needs a master password to keep the sign-in. "
                                           "Try again and choose one."));
        }
        masterPassword = passwordDialog.password();
        rememberIt = passwordDialog.remember();
    }
    // A failed file write must never sign out an existing account.
    AccountStore::SavedAccount saved{QString(), clientId, account};
    QString error;
    if (!AccountStore::add(saved, masterPassword, &error)) {
        AccountStore::log(QStringLiteral("Sign-in could not be saved: ") + error);
        return onFailed(QStringLiteral("Signed in, but the account could not be saved. ") + error);
    }
    AccountStore::log(QStringLiteral("Signed in as %1.").arg(account.name));
    signedInName = account.name;
    if (!rememberIt || !AccountStore::rememberPassword(saved.localId, masterPassword))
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
    // One master password for all accounts: the one that opens the current account.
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
