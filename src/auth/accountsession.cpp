#include "accountsession.h"

AccountSession::AccountSession(const QString& configuredClientId, QObject* parent)
    : QObject(parent), configuredClientId(configuredClientId), work(new AccountWork(configuredClientId, this)) {
    connect(work, &AccountWork::done, this, [this](const AccountWork::Answer& news) {
        busy = !news.last();
        if (outdated) {
            if (busy)
                return;
            // About the account before. Whoever waits hears of the one there is now.
            outdated = false;
            if (waiting.isEmpty())
                waiting << AccountWork::Order{};
            return next();
        }
        answered = true;
        answer = news;
        if (news.opened())
            secret = news.password;
        // A typed one that was wrong says nothing about the one that was right before.
        else if (news.status == Status::Locked)
            secret.clear();
        // The next errand may begin in one of these calls.
        emit changed();
        if (!busy)
            next();
    });
}

void AccountSession::open(bool renew) {
    AccountWork::Order order;
    order.renew = renew;
    add(order);
}

void AccountSession::unlock(const QString& password, bool remember) {
    AccountWork::Order order;
    order.password = password;
    order.typed = true;
    order.remember = remember;
    add(order);
}

void AccountSession::protect(const QString& after, bool remember) {
    AccountWork::Order order;
    order.protect = true;
    order.after = after;
    order.remember = remember;
    add(order);
}

void AccountSession::reset(const QString& password) {
    if (!password.isEmpty())
        secret = password;
    answered = false;
    answer = {};
    outdated = busy;
}

bool AccountSession::needsPassword() const {
    if (!AccountStore::isPasswordProtected() || (answered && answer.opened()))
        return false;
    return (answered && (answer.status == Status::Locked || answer.status == Status::WrongPassword)) || (secret.isEmpty() && !AccountStore::remembersPassword());
}

void AccountSession::add(const AccountWork::Order& order) {
    // Two that only want to look are one.
    const bool looks = !order.typed && !order.protect;
    if (looks && !waiting.isEmpty() && !waiting.last().typed && !waiting.last().protect)
        waiting.last().renew |= order.renew;
    else if (!looks || !busy || outdated || order.renew)
        waiting << order;
    if (!busy)
        next();
}

void AccountSession::next() {
    if (waiting.isEmpty())
        return;
    AccountWork::Order order = waiting.takeFirst();
    if (!order.typed)
        order.password = secret;
    busy = true;
    work->start(order);
}
