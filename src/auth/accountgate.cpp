//
// Pre-launch account check for atw-launch. See accountgate.h.
//

#include "accountgate.h"

#include <QHBoxLayout>
#include <QPushButton>
#include <QVBoxLayout>

#include "auth/passworddialog.h"
#include "auth/signindialog.h"

namespace {
// One question in the look of the setup. The last answer is the blue button; -1 when the window was closed.
class Question : public SetupDialog {
public:
    Question(const QString& title, const QString& text, const QStringList& answers) : SetupDialog(title, text) {
        setWindowTitle(QStringLiteral("ATW Client"));
        for (int i = 0; i < answers.size(); ++i) {
            QPushButton* one = button(answers[i], i == answers.size() - 1);
            connect(one, &QPushButton::clicked, this, [this, i]() {
                picked = i;
                accept();
            });
            trailing->addWidget(one);
        }
    }
    void explain(const QString& why) { setStatus(why); }
    int ask() { return exec() == QDialog::Accepted ? picked : -1; }

private:
    int picked = -1;
};

int ask(const QString& title, const QString& text, const QString& why, const QStringList& answers) {
    Question question(title, text, answers);
    question.explain(why);
    return question.ask();
}
}

AccountGate::AccountGate(const QString& configuredClientId, QObject* parent)
    : QObject(parent), configuredClientId(configuredClientId) {}

bool AccountGate::willAsk() const {
    AccountStore::SavedAccount account;
    switch (AccountStore::load(account)) {
    case AccountStore::LoadStatus::Locked:
        return password.isEmpty() && !AccountStore::remembersPassword();
    case AccountStore::LoadStatus::Ok:
        return false;
    default:
        return !AccountStore::hasUsableLunarAccount();
    }
}

void AccountGate::start() {
    QString error;
    switch (AccountStore::open(saved, password, &error)) {
    case AccountStore::LoadStatus::Ok:
        return continueWithSaved();
    case AccountStore::LoadStatus::Locked:
    case AccountStore::LoadStatus::WrongPassword:
        return askPassword();
    case AccountStore::LoadStatus::Unreadable:
        AccountStore::log(QStringLiteral("Saved sign-in could not be read; preserved it."));
        if (AccountStore::hasUsableLunarAccount())
            return emit ready(false);
        return askSignIn(QStringLiteral("Your sign-in only opens on the computer it was made on. Sign in once more here."));
    case AccountStore::LoadStatus::Unavailable:
        AccountStore::log(QStringLiteral("Saved sign-in is temporarily unavailable: ") + error);
        if (AccountStore::hasUsableLunarAccount())
            return emit ready(false);
        emit asking();
        switch (ask(QStringLiteral("Your sign-in can't be opened now"), QStringLiteral("It is still there. Try again, or sign in again."), error,
                    {QStringLiteral("Sign in again"), QStringLiteral("Play offline"), QStringLiteral("Try again")})) {
        case 0: return askSignIn(QString());
        case 1: return emit ready(true);
        case 2: return start();
        default: return emit cancelled();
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

void AccountGate::askPassword() {
    emit asking();
    PasswordDialog dialog(PasswordDialog::Mode::Unlock, true);
    dialog.checkWith([](const QString& typed) {
        AccountStore::SavedAccount account;
        return AccountStore::load(account, typed) == AccountStore::LoadStatus::Ok;
    });
    if (dialog.exec() != QDialog::Accepted)
        return emit cancelled();
    switch (dialog.choice()) {
    case PasswordDialog::Choice::SignInAgain:
        password.clear();
        return askSignIn(QString());
    case PasswordDialog::Choice::Offline:
        return emit ready(true);
    case PasswordDialog::Choice::Password:
        password = dialog.password();
        return start();
    }
}

void AccountGate::refreshSaved() {
    if (!auth) {
        auth = new MsaAuth(saved.clientId.isEmpty() ? configuredClientId : saved.clientId, this);
        connect(auth, &MsaAuth::succeeded, this, [this](const MinecraftAccount& account) {
            saved.account = account;
            QString error;
            // The game can start all the same, and the next start asks Microsoft again.
            if (!AccountStore::renew(saved, password, &error))
                AccountStore::log(QStringLiteral("Refreshed sign-in could not be saved: ") + error);
            AccountStore::log(QStringLiteral("Refreshed Minecraft session for %1.").arg(account.name));
            // Saving can fail before writing Lunar's token. Always publish the
            // refreshed session and confirm that write before starting Minecraft.
            useSaved();
        });
        connect(auth, &MsaAuth::failed, this, &AccountGate::onRefreshFailed);
        connect(auth, &MsaAuth::progress, this, [this](const QString& step) {
            emit waiting(step.contains(QLatin1String("Xbox")) ? QStringLiteral("Xbox Live") : step.contains(QLatin1String("Signing in to Minecraft")) ? QStringLiteral("Minecraft's sign-in")
                                                                                            : QStringLiteral("Microsoft"));
        });
    }
    auth->refresh(saved.account.refreshToken);
}

void AccountGate::onRefreshFailed(const QString& message, bool needsSignIn) {
    AccountStore::log(QStringLiteral("Session refresh failed: ") + message);
    if (needsSignIn)
        return askSignIn(message);
    // A short network outage should not block a token that still works.
    if (AccountStore::tokenIsFresh(saved.account, 60))
        return useSaved();

    emit asking();
    const bool offline = auth->problem() == MsaAuth::Problem::Offline;
    switch (ask(offline ? QStringLiteral("No internet") : QStringLiteral("Minecraft doesn't answer"),
                offline ? QStringLiteral("Microsoft can't be reached to renew your sign-in. Check your connection.") : QStringLiteral("Your sign-in could not be renewed."),
                offline ? QString() : message, {QStringLiteral("Play offline"), QStringLiteral("Try again")})) {
    case 0: return emit ready(true);
    case 1: return refreshSaved();
    default: return emit cancelled();
    }
}

void AccountGate::useSaved() {
    QString error;
    if (!AccountStore::writeLunarAccount(saved, &error)) {
        AccountStore::log(QStringLiteral("Could not update accounts.json: ") + error);
        emit asking();
        if (ask(QStringLiteral("Your sign-in can't reach the game"), QStringLiteral("ATW can't write into its own folder. Check that there is room and that nothing locks it."),
                error, {QStringLiteral("Close"), QStringLiteral("Try again")}) == 1)
            return useSaved();
        return emit cancelled();
    }
    emit ready(false);
}

void AccountGate::askSignIn(const QString& notice) {
    emit asking();
    SignInDialog dialog(configuredClientId, true, notice);
    // The password opened the old sign-in, so the new one gets the same.
    if (!password.isEmpty() && AccountStore::isPasswordProtected())
        dialog.useMasterPassword(password, AccountStore::remembersPassword());
    if (dialog.exec() != QDialog::Accepted)
        return emit cancelled();
    password = dialog.password();
    emit ready(dialog.offlineChosen());
}
