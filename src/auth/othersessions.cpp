#include "othersessions.h"

#include "auth/accountstore.h"

namespace {
// Lunar reads accounts.json about ten seconds after the start and writes it from then on.
constexpr int kGameReadsMs = 8000;
// Minecraft's tokens last a day; this one should outlive the evening.
constexpr int kEnoughSeconds = 8 * 3600;
}

OtherSessions::OtherSessions(const QString& configuredClientId, QObject* parent)
    : QObject(parent), configuredClientId(configuredClientId) {}

void OtherSessions::start(const QString& masterPassword) {
    password = masterPassword;
    waiting.clear();
    if (password.isEmpty())
        return;
    for (const AccountStore::AccountInfo& account : AccountStore::accounts())
        if (!account.current)
            waiting << account.localId;
    sinceStart.start();
    next();
}

void OtherSessions::next() {
    if (waiting.isEmpty())
        return;
    AccountStore::SavedAccount saved;
    if (AccountStore::loadOther(waiting.takeFirst(), saved, password) != AccountStore::LoadStatus::Ok)
        return next();
    auto tellGame = [this](const AccountStore::SavedAccount& account) {
        if (sinceStart.elapsed() < kGameReadsMs)
            AccountStore::writeLunarAccount(account, nullptr, false);
    };
    if (AccountStore::tokenIsFresh(saved.account, kEnoughSeconds)) {
        tellGame(saved);
        return next();
    }
    MsaAuth* auth = new MsaAuth(saved.clientId.isEmpty() ? configuredClientId : saved.clientId, this);
    connect(auth, &MsaAuth::succeeded, this, [this, auth, saved, tellGame](const MinecraftAccount& account) mutable {
        auth->deleteLater();
        saved.account = account;
        AccountStore::saveOther(saved, password);
        tellGame(saved);
        next();
    });
    connect(auth, &MsaAuth::failed, this, [this, auth, saved](const QString& message, bool) {
        auth->deleteLater();
        AccountStore::log(QStringLiteral("Could not renew the sign-in of %1: %2").arg(saved.account.name, message));
        next();
    });
    auth->refresh(saved.account.refreshToken);
}
