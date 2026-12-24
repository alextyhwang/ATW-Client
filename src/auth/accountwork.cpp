#include "accountwork.h"

#include <QCoreApplication>
#include <QFile>
#include <QJsonDocument>
#include <QJsonObject>
#include <QPointer>
#include <QProcess>
#include <QThreadPool>
#include <QTimer>

#include <cstdio>

#include "util/fs.h"

namespace {
constexpr int kMostMs = 180000;     // a keyring may ask the player for its own password

QByteArray line(const QJsonObject& object) { return QJsonDocument(object).toJson(QJsonDocument::Compact) + '\n'; }

// Whether atw-launch does the errands of this program.
bool elsewhere() {
#ifdef ATW_CONFIG_ONLY
#ifdef Q_OS_MACOS
    return true;
#elif defined(ATW_TESTING)
    return qEnvironmentVariableIsSet("ATW_ACCOUNT_HELPER");     // the Mac's way, tried on the others
#endif
#endif
    return false;
}
}

AccountWork::AccountWork(const QString& configuredClientId, QObject* parent) : QObject(parent), configuredClientId(configuredClientId) {}

void AccountWork::start(const Order& next) {
    order = next;
    answer = {};
    answer.protects = order.protect;
#ifdef ATW_CONFIG_ONLY
    if (elsewhere())
        return ask();
#endif
    // Turning a password into a key takes a moment on purpose, so not on this thread.
    QPointer<AccountWork> self(this);
    QThreadPool::globalInstance()->start([self, order = order]() {
        Loaded loaded;
        loaded.password = order.password;
        loaded.status = order.typed ? AccountStore::load(loaded.saved, loaded.password, &loaded.error)
                                    : AccountStore::open(loaded.saved, loaded.password, &loaded.error);
        if (loaded.status == AccountStore::LoadStatus::Ok && order.protect
                && !AccountStore::changePassword(loaded.password, order.after, &loaded.error))
            loaded.status = AccountStore::LoadStatus::Unavailable;
        QMetaObject::invokeMethod(QCoreApplication::instance(), [self, loaded]() {
            if (self)
                self->take(loaded);
        }, Qt::QueuedConnection);
    });
}

void AccountWork::take(const Loaded& loaded) {
    using AccountStore::LoadStatus;
    saved = loaded.saved;
    switch (loaded.status) {
    case LoadStatus::Ok:
        answer.password = order.protect ? order.after : loaded.password;
        if (order.protect) {
            AccountStore::log(order.after.isEmpty() ? QStringLiteral("The sign-in is protected by the system.") : QStringLiteral("The sign-in is protected by a master password."));
            if (order.after.isEmpty() || !order.remember)
                AccountStore::forgetPassword();
        }
        if (order.remember && !answer.password.isEmpty())
            answer.kept = AccountStore::rememberPassword(saved.localId, answer.password) ? Kept::Yes : Kept::No;
        // The one that was typed instead of it is not to be kept.
        else if (order.typed)
            AccountStore::forgetPassword();
        if (!order.renew && AccountStore::tokenIsFresh(saved.account))
            return finish(Status::Ready);
        finish(Status::Renewing);
        return refresh();
    case LoadStatus::Locked:
        return finish(Status::Locked);
    case LoadStatus::WrongPassword:
        if (order.typed)
            AccountStore::log(QStringLiteral("Master password did not unlock the saved sign-in."));
        return finish(order.typed ? Status::WrongPassword : Status::Locked);
    default:
        break;
    }
    if (order.protect)
        return finish(Status::Failed, loaded.error);
    // Packages made from a copied Lunar profile have no file of ours.
    MinecraftAccount account;
    if (AccountStore::lunarSession(account)) {
        saved.account = account;
        return finish(Status::Ready);
    }
    finish(loaded.status == LoadStatus::Missing ? Status::SignedOut : loaded.status == LoadStatus::Unreadable ? Status::Foreign : Status::Failed, loaded.error);
}

void AccountWork::refresh() {
    MsaAuth* auth = new MsaAuth(saved.clientId.isEmpty() ? configuredClientId : saved.clientId, this);
    connect(auth, &MsaAuth::succeeded, this, [this, auth](const MinecraftAccount& account) {
        auth->deleteLater();
        saved.account = account;
        QString error;
        if (!AccountStore::renew(saved, answer.password, &error))
            AccountStore::log(QStringLiteral("Refreshed sign-in could not be saved: ") + error);
        finish(Status::Ready);
    });
    connect(auth, &MsaAuth::failed, this, [this, auth](const QString& message, bool needsSignIn) {
        const bool offline = auth->problem() == MsaAuth::Problem::Offline;
        auth->deleteLater();
        AccountStore::log(QStringLiteral("Session refresh for the launcher failed: ") + message);
        if (needsSignIn)
            finish(Status::Expired, message);
        else if (!order.renew && AccountStore::tokenIsFresh(saved.account, 60))
            finish(Status::Ready);
        else
            finish(offline ? Status::Offline : Status::Failed, message);
    });
    auth->refresh(saved.account.refreshToken);
}

void AccountWork::finish(Status status, const QString& why) {
    answer.status = status;
    answer.why = why;
    if (status == Status::Ready) {
        answer.id = saved.account.uuid;
        answer.token = saved.account.accessToken;
    }
    emit done(answer);
}

// ---- Between the launcher's window and atw-launch ----

#ifdef ATW_CONFIG_ONLY
void AccountWork::ask() {
    // Nobody's child: destroying it would end it in the middle of writing. If the window closes first it finishes alone.
    QProcess* helper = new QProcess();
    connect(helper, &QProcess::finished, helper, &QObject::deleteLater);
    helper->setStandardErrorFile(QProcess::nullDevice());
    connect(helper, &QProcess::readyReadStandardOutput, this, [this, helper]() {
        QPointer<AccountWork> self(this);
        while (self && helper->canReadLine()) {
            const QJsonObject said = QJsonDocument::fromJson(helper->readLine()).object();
            if (!said.contains("status"))
                continue;
            answer.status = Status(said["status"].toInt());
            answer.id = said["id"].toString();
            answer.token = said["token"].toString();
            answer.why = said["why"].toString();
            answer.kept = Kept(said["kept"].toInt());
            // Only what this program knows already. A remembered password stays where it is.
            if (answer.opened())
                answer.password = order.protect ? order.after : said["given"].toBool() ? order.password : QString();
            const bool last = answer.last();
            if (last)
                helper->disconnect(this);
            emit done(answer);
            if (last)
                return;     // the next errand may have begun
        }
    });
    auto silent = [this, helper]() {
        helper->disconnect(this);
        finish(Status::Failed, QStringLiteral("atw-launch did not answer. Unpack ATW again if this stays."));
    };
    connect(helper, &QProcess::finished, this, silent);
    connect(helper, &QProcess::errorOccurred, this, [silent, helper](QProcess::ProcessError error) {
        if (error != QProcess::FailedToStart)
            return;
        helper->deleteLater();
        silent();
    });
    QTimer::singleShot(kMostMs, helper, [helper]() { helper->kill(); });
    helper->start(FS::program(QStringLiteral("atw-launch")), {QStringLiteral("--account-work")});
    helper->write(line({{"password", order.password}, {"typed", order.typed}, {"remember", order.remember}, {"renew", order.renew},
                        {"protect", order.protect}, {"after", order.after}}));
    helper->closeWriteChannel();
}
#endif

int AccountWork::serve(const QString& configuredClientId) {
    QFile in, out;
    if (!in.open(stdin, QIODevice::ReadOnly) || !out.open(stdout, QIODevice::WriteOnly))
        return 1;
    const QJsonObject asked = QJsonDocument::fromJson(in.readLine(64 * 1024)).object();
    if (asked.isEmpty())
        return 1;
    Order order;
    order.password = asked["password"].toString();
    order.typed = asked["typed"].toBool();
    order.remember = asked["remember"].toBool();
    order.renew = asked["renew"].toBool();
    order.protect = asked["protect"].toBool();
    order.after = asked["after"].toString();
    AccountWork work(configuredClientId);
    connect(&work, &AccountWork::done, qApp, [&](const Answer& answer) {
        out.write(line({{"status", int(answer.status)}, {"id", answer.id}, {"token", answer.token}, {"why", answer.why}, {"kept", int(answer.kept)},
                        {"given", !answer.password.isEmpty() && answer.password == order.password}}));
        out.flush();
        if (answer.last())
            QCoreApplication::exit(0);
    });
    work.start(order);
    return QCoreApplication::exec();
}
