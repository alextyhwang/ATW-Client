// Standalone test of the saved sign-in and its master password: src/auth with a made-up account, made-up Microsoft and
// Minecraft on this computer, and the real dialogs without a screen. It copies itself into a temporary folder first, which
// is the package then, so it never meets a player's own files. Every name, token and password in here is invented.
//   accounts_test old|store|session|gate|dialog|pipe
#include "auth/accountgate.h"
#include "auth/accountsession.h"
#include "auth/passworddialog.h"
#include "auth/passwordpipe.h"
#include "auth/signindialog.h"
#include "util/fs.h"

#include <QApplication>
#include <QDesktopServices>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QKeyEvent>
#include <QLabel>
#include <QProcess>
#include <QPushButton>
#include <QTcpServer>
#include <QTcpSocket>
#include <QTemporaryDir>
#include <QTextStream>
#include <QThread>
#include <QThreadPool>
#include <QTimer>

#include <functional>

using Status = AccountSession::Status;
using Load = AccountStore::LoadStatus;

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static const QString kPassword = QStringLiteral("Horse & Cheese 7"), kId = QStringLiteral("0123456789abcdef0123456789abcdef");

// config/account.dat as ATW 1.0.0 wrote it for the password above.
static const char kOld[] = R"({"clientId": "", "iterations": 200000, "kdf": "pbkdf2-sha256", "localId": "28835032-f427-4a3e-bbd9-ba445ac1bba5",
"name": "MadeUpPlayer", "nonce": "gNoBRUOu0rOV9JU32IUUlw==", "salt": "QaWBA+hBtaVTtMaItVKlHg==",
"secret": "xdzkSliWIsLBIzZSkzptz0SuusMzc+Tz1oArlDDFbLmnoh0eTTRhpObG5+AzBEVDIK9aXbvKFqv5Sa8qHd/LMUSiJ4sK61yfTS83JvXAKIBpZxnCI7XTesehJQbqLJRI5wXUZV/wQM/ddEZJlsEAnCsu5blZDtSna94vvZ/qAtk2uKffzkpbOLa+Aqhn+K3mq9wmN22b3jLVaSXg4Vi4TFNT",
"tag": "9njKtuTfxKxX1Uf+ACUKYuXmZo0oEIXdBGsX9m0oVt4=", "uuid": "0123456789abcdef0123456789abcdef", "version": 2})";

// In place of the player's browser.
class Browser : public QObject {
    Q_OBJECT
public slots:
    void open(const QUrl&) {}
};

static QByteArray get(const QString& path) { QFile f(path); return f.open(QIODevice::ReadOnly) ? f.readAll() : QByteArray(); }
static void put(const QString& path, const QByteArray& data) { QDir().mkpath(QFileInfo(path).path()); QFile f(path); f.open(QIODevice::WriteOnly); f.write(data); }
static QString config(const QString& name) { return QFileInfo(AccountStore::accountFilePath()).dir().filePath(name); }
static bool until(const std::function<bool()>& done, int ms = 15000) {
    QElapsedTimer t;
    for (t.start(); !done() && t.elapsed() < ms;)
        QCoreApplication::processEvents(QEventLoop::AllEvents | QEventLoop::WaitForMoreEvents, 20);
    return done();
}
static void rest(int ms) { until([]() { return false; }, ms); }

// Microsoft, Xbox and Minecraft in one. Takes any refresh token until it forgets them.
class World : public QTcpServer {
public:
    bool down = false, forgets = false;
    int renewals = 0, wait = 0;

    World() {
        listen(QHostAddress::LocalHost);
        qputenv("ATW_SIGNIN_TEST", "http://127.0.0.1:" + QByteArray::number(serverPort()));
    }

protected:
    void incomingConnection(qintptr handle) override {
        auto* socket = new QTcpSocket(this);
        socket->setSocketDescriptor(handle);
        connect(socket, &QTcpSocket::disconnected, socket, &QObject::deleteLater);
        if (down)
            return socket->abort();
        connect(socket, &QTcpSocket::readyRead, this, [this, socket]() {
            const QByteArray all = socket->property("in").toByteArray() + socket->readAll();
            socket->setProperty("in", all);
            const int head = int(all.indexOf("\r\n\r\n")), at = int(all.toLower().indexOf("content-length:"));
            const int size = at < 0 ? 0 : all.mid(at + 15, all.indexOf('\r', at) - at - 15).trimmed().toInt();
            if (head < 0 || all.size() < head + 4 + size)
                return;
            const QByteArray path = all.split(' ').value(1);
            QTimer::singleShot(path.contains("oauth20") ? wait : 0, socket, [this, socket, path]() { answer(socket, path); });
        });
    }

private:
    void answer(QTcpSocket* socket, const QByteArray& path) {
        int status = 200;
        QJsonObject body;
        if (path.endsWith("oauth20_connect.srf")) {
            body = {{"device_code", "made-up"}, {"user_code", "ABCD1234"}, {"interval", 1}, {"expires_in", 900}, {"verification_uri", "https://www.microsoft.com/link"}};
        } else if (path.endsWith("oauth20_token.srf")) {
            if (forgets) {
                status = 400;
                body = {{"error", "invalid_grant"}};
            } else {
                ++renewals;
                body = {{"access_token", "made-up"}, {"refresh_token", QStringLiteral("refresh-%1").arg(renewals)}};
            }
        } else if (path.endsWith("/user/authenticate")) {
            body = {{"Token", "made-up"}};
        } else if (path.endsWith("/xsts/authorize")) {
            body = {{"Token", "made-up"}, {"DisplayClaims", QJsonObject{{"xui", QJsonArray{QJsonObject{{"uhs", "1"}}}}}}};
        } else if (path.endsWith("/login_with_xbox")) {
            body = {{"access_token", QStringLiteral("new-token-%1").arg(renewals)}, {"expires_in", 86400}};
        } else {
            body = {{"id", kId}, {"name", "MadeUpPlayer"}};
        }
        const QByteArray data = QJsonDocument(body).toJson(QJsonDocument::Compact);
        socket->write("HTTP/1.1 " + QByteArray::number(status) + " Said\r\nContent-Type: application/json\r\nConnection: close\r\nContent-Length: " + QByteArray::number(data.size()) + "\r\n\r\n" + data);
        socket->disconnectFromHost();
    }
};

static AccountStore::SavedAccount player(int minutes, bool second = false) {
    AccountStore::SavedAccount saved;
    saved.account = {second ? "SecondPlayer" : "MadeUpPlayer", second ? "1" + kId.mid(1) : kId, "2535400000000000", second ? "second-token" : "first-token",
                     QDateTime::currentDateTimeUtc().addSecs(60 * minutes), second ? "second-refresh" : "first-refresh"};
    return saved;
}

static void fresh() {
    AccountStore::signOut();
    QDir(config("unlock.dat")).removeRecursively();
}

static void old() {
    fresh();
    put(AccountStore::accountFilePath(), kOld);
    AccountStore::SavedAccount saved;
    CHECK(AccountStore::isPasswordProtected() && AccountStore::accounts().size() == 1 && AccountStore::accounts().first().name == "MadeUpPlayer");
    CHECK(AccountStore::load(saved) == Load::Locked && AccountStore::load(saved, "horse & cheese 7") == Load::WrongPassword);
    CHECK(AccountStore::load(saved, kPassword) == Load::Ok && saved.account.uuid == kId && !saved.account.refreshToken.isEmpty());
    CHECK(get(AccountStore::accountFilePath()) == kOld);        // reading changes nothing
    saved.account.refreshToken = "another";
    CHECK(AccountStore::renew(saved, kPassword));
    const QJsonObject now = QJsonDocument::fromJson(get(AccountStore::accountFilePath())).object();
    CHECK(now["version"].toInt() == 2 && now["kdf"].toString() == "pbkdf2-sha256" && now["iterations"].toInt() >= 200000);
}

static void store() {
    fresh();
    AccountStore::SavedAccount first = player(600), second = player(600, true), read;
    CHECK(AccountStore::add(first, kPassword) && AccountStore::add(second, kPassword));
    // While a new session for the first one was on its way, the second one became the current one, and is not touched.
    const QByteArray current = get(AccountStore::accountFilePath());
    first.account.refreshToken = "late";
    CHECK(AccountStore::renew(first, kPassword) && get(AccountStore::accountFilePath()) == current);
    CHECK(AccountStore::loadOther(first.localId, read, kPassword) == Load::Ok && read.account.refreshToken == "late");
    // The password was changed meanwhile: the old one does not come back.
    CHECK(AccountStore::changePassword(kPassword, "a new one") && !AccountStore::renew(second, kPassword) && !AccountStore::renew(second, QString()));
    CHECK(AccountStore::load(read, "a new one") == Load::Ok && AccountStore::load(read, kPassword) == Load::WrongPassword);
    // It was taken away meanwhile: the account is saved the way it is now.
    CHECK(AccountStore::changePassword("a new one", QString()) && AccountStore::renew(second, kPassword) && !AccountStore::isPasswordProtected());
    // It was removed meanwhile.
    CHECK(AccountStore::remove(first.localId) && !AccountStore::renew(first, kPassword) && AccountStore::accounts().size() == 1);
    AccountStore::signOut();
    CHECK(!AccountStore::renew(second, QString()) && !QFile::exists(AccountStore::accountFilePath()));

    // Many at once, as from two programs: no change gets lost, and the lock is gone afterwards.
    first = player(600);
    CHECK(AccountStore::add(first, QString()));
    QThreadPool pool;
    for (int i = 0; i < 6; ++i)
        pool.start([i, first]() mutable {
            if (i == 3) {
                AccountStore::changePassword(QString(), kPassword);
                return;
            }
            first.account.refreshToken = QString("at once %1").arg(i);
            AccountStore::renew(first, kPassword);
        });
    pool.waitForDone();
    CHECK(AccountStore::isPasswordProtected() && AccountStore::load(read, kPassword) == Load::Ok && !QFile::exists(config("account.lock")));

    // The remembered one opens whatever it fits, and one that does not fit is no reason to forget it.
    QString password;
    CHECK(AccountStore::rememberPassword(first.localId, kPassword) && AccountStore::open(read, password) == Load::Ok && password == kPassword);
    second = player(600, true);
    CHECK(AccountStore::add(second, "its own"));
    password.clear();
    CHECK(AccountStore::open(read, password) == Load::Locked && password.isEmpty() && AccountStore::remembersPassword());
    CHECK(AccountStore::makeCurrent(first.localId) && AccountStore::open(read, password) == Load::Ok);
    CHECK(!get(config("unlock.dat")).contains("Horse") && !get(FS::getLunarAccountsPath()).contains("refresh"));
}

static void session() {
    World world;
    fresh();
    AccountStore::SavedAccount first = player(-60);
    CHECK(AccountStore::add(first, kPassword));
    QList<Status> heard;
    const auto listen = [&heard](AccountSession& to) { QObject::connect(&to, &AccountSession::changed, qApp, [&heard, &to]() { heard << to.status(); }); };
    const auto ends = [&heard](Status with) { const bool did = until([&]() { return !heard.isEmpty() && heard.last() == with; }); heard.clear(); return did; };
    {
        AccountSession session({});
        listen(session);
        CHECK(session.needsPassword());
        session.open();
        CHECK(ends(Status::Locked) && session.needsPassword());
        session.unlock("nonsense", true);
        CHECK(ends(Status::WrongPassword) && session.needsPassword() && !AccountStore::remembersPassword());
        // A day old, so the right one leads to a new token. Nobody has to wait for that to go on.
        session.unlock(kPassword, false);
        CHECK(until([&]() { return heard.contains(Status::Renewing); }) && !session.needsPassword());
        CHECK(ends(Status::Ready) && session.last().token == "new-token-1" && session.last().id == kId && world.renewals == 1);
        CHECK(session.password() == kPassword && !AccountStore::remembersPassword());
        session.open();
        CHECK(ends(Status::Ready) && world.renewals == 1);
        // Refused by Minecraft although it looks good.
        session.open(true);
        CHECK(ends(Status::Ready) && session.last().token == "new-token-2");
        // Changed, and still open. Then dropped.
        session.protect("a new one", true);
        CHECK(ends(Status::Ready) && session.last().protects && session.password() == "a new one" && AccountStore::rememberedPassword() == "a new one");
        session.protect(QString(), false);
        CHECK(ends(Status::Ready) && !AccountStore::isPasswordProtected() && !AccountStore::remembersPassword());
        session.protect(kPassword, true);
        CHECK(ends(Status::Ready) && session.last().kept == AccountWork::Kept::Yes);
        // Switched while a token was on its way: the answer about the account before is nobody's.
        AccountStore::SavedAccount second = player(600, true);
        world.wait = 400;
        session.open(true);
        CHECK(until([&]() { return heard.contains(Status::Renewing); }));
        CHECK(AccountStore::add(second, kPassword));
        session.reset();
        heard.clear();
        session.open();
        CHECK(until([&]() { return !heard.isEmpty() && heard.last() == Status::Ready; }) && heard.size() == 1 && session.last().token == "second-token");
        heard.clear();
        world.wait = 0;
        CHECK(AccountStore::accounts().first().name == "SecondPlayer" && AccountStore::remove(second.localId));
    }
    {
        // The next start finds the remembered one, also after somebody typed something else elsewhere.
        AccountSession session({});
        listen(session);
        CHECK(!session.needsPassword());
        session.open(true);
        CHECK(ends(Status::Ready) && !session.password().isEmpty());
        world.down = true;
        session.open(true);
        CHECK(ends(Status::Offline) && !session.needsPassword());
        world.down = false;
        world.forgets = true;
        session.open(true);
        CHECK(ends(Status::Expired) && !session.needsPassword() && session.password() == kPassword);
        world.forgets = false;
    }
    {
        // A computer that cannot keep it: everything works, and it is said.
        fresh();
        CHECK(AccountStore::add(first = player(600), kPassword));
        put(config("unlock.dat") + "/in-the-way", {});
        AccountSession session({});
        listen(session);
        session.unlock(kPassword, true);
        CHECK(ends(Status::Ready) && session.last().kept == AccountWork::Kept::No && !session.needsPassword());
        QDir(config("unlock.dat")).removeRecursively();
        // Typed at LAUNCH in atw-launch instead, and remembered there.
        AccountSession other({});
        QObject::disconnect(&session, nullptr, nullptr, nullptr);
        listen(other);
        other.open();
        CHECK(ends(Status::Locked) && AccountStore::rememberPassword(first.localId, kPassword));
        other.open();
        CHECK(ends(Status::Ready) && !other.needsPassword());
    }
    {
        // Sealed by the system of another computer.
        fresh();
        put(AccountStore::accountFilePath(), R"({"version": 1, "localId": "a", "name": "MadeUpPlayer", "uuid": "0123456789abcdef0123456789abcdef", "secret": "bm90aGluZyBvZiBvdXJz"})");
        AccountSession session({});
        listen(session);
        session.open();
#ifdef Q_OS_WIN
        CHECK(ends(Status::Foreign) && !session.needsPassword());
#else
        CHECK(until([&]() { return !heard.isEmpty(); }) && !session.last().opened() && !session.needsPassword());
        heard.clear();
#endif
        fresh();
        session.reset();
        session.open();
        CHECK(ends(Status::SignedOut));
    }
}

// ---- Dialogs, answered while they wait ----

static QWidget* dialog() { return QApplication::activeModalWidget(); }
static QString words(QWidget* in) {
    QStringList all;
    for (const QLabel* label : in ? in->findChildren<QLabel*>() : QList<QLabel*>())
        if (label->isVisible())
            all << label->text();
    return all.join(" | ");
}
static QPushButton* button(const QString& text) {
    for (QPushButton* each : dialog() ? dialog()->findChildren<QPushButton*>() : QList<QPushButton*>())
        if (each->isVisible() && each->isEnabled() && each->text() == text)
            return each;
    return nullptr;
}
static BlockPasswordEdit* field() { return dialog() ? dialog()->findChild<BlockPasswordEdit*>() : nullptr; }
static void press(QWidget* to, int key, const QString& text, Qt::KeyboardModifiers with = {}) {
    QKeyEvent down(QEvent::KeyPress, key, with, text);
    QApplication::sendEvent(to, &down);
}
static void type(const QString& text) {
    field()->clear();
    for (const QChar c : text)
        press(field(), c.toUpper().unicode(), c, c.isUpper() ? Qt::ShiftModifier : Qt::NoModifier);
}
// Does it as soon as it can be done. Does not wait here: the dialog has to open in the event loop of whoever asks for it.
static void when(const std::function<bool()>& ready, const std::function<void()>& act) {
    auto* look = new QTimer(qApp);
    QObject::connect(look, &QTimer::timeout, qApp, [look, ready, act, tries = 0]() mutable {
        if (!ready() && ++tries < 750)
            return;
        look->stop();
        look->deleteLater();
        CHECK(ready());
        if (ready())
            act();
        else if (dialog())
            static_cast<QDialog*>(dialog())->reject();
    });
    look->start(20);
}
static std::function<bool()> shown(const char* text) { return [text]() { return button(text) != nullptr; }; }

struct Gate {
    AccountGate gate{{}};
    int asked = 0;
    QString end;
    Gate() {
        QObject::connect(&gate, &AccountGate::asking, qApp, [this]() { ++asked; });
        QObject::connect(&gate, &AccountGate::ready, qApp, [this](bool offline) { end = offline ? "offline" : "ready"; });
        QObject::connect(&gate, &AccountGate::cancelled, qApp, [this]() { end = "cancelled"; });
    }
    bool ends(const QString& how) { return until([this]() { return !end.isEmpty(); }) && end == how; }
};

static void gate() {
    World world;
    const auto token = []() { MinecraftAccount now; AccountStore::lunarSession(now); return now.accessToken; };
    AccountStore::SavedAccount first;
    fresh();
    CHECK(AccountStore::add(first = player(-60), kPassword));
    {
        // Typed in the launcher's window: no question here.
        Gate g;
        g.gate.setPassword(kPassword);
        CHECK(!g.gate.willAsk());
        g.gate.start();
        CHECK(g.ends("ready") && g.asked == 0 && token() == "new-token-1" && g.gate.masterPassword() == kPassword);
    }
    {
        // Wrong, then right and remembered. The window stays, and says it at the field.
        Gate g;
        CHECK(g.gate.willAsk());
        when(shown("Unlock"), []() {
            type("nonsense");
            QWidget* const same = dialog();
            press(field(), Qt::Key_Return, "\r");
            CHECK(until([]() { return words(dialog()).contains("Wrong password"); }) && dialog() == same && field()->selectedText().size() == 8);
            type(kPassword);
            CHECK(!words(dialog()).contains("Wrong password"));
            button("Unlock")->click();
        });
        g.gate.start();
        CHECK(g.ends("ready") && g.asked == 1 && AccountStore::rememberedPassword() == kPassword);
    }
    {
        // The next start. An old password from somewhere else is no obstacle.
        Gate g;
        g.gate.setPassword("an old one");
        g.gate.start();
        CHECK(g.ends("ready") && g.asked == 0);
    }
    {
        // After 90 days: a new sign-in, under the same password.
        CHECK(AccountStore::add(first = player(-60), kPassword));
        world.forgets = true;
        Gate g;
        when(shown("Sign in with Microsoft"), [&world]() {
            CHECK(words(dialog()).contains("Sign in again"));
            world.forgets = false;
            button("Sign in with Microsoft")->click();
        });
        g.gate.start();
        CHECK(g.ends("ready") && AccountStore::isPasswordProtected() && AccountStore::rememberedPassword() == kPassword);
        AccountStore::SavedAccount read;
        CHECK(AccountStore::load(read, kPassword) == Load::Ok && AccountStore::accounts().size() == 1);
    }
    {
        // No internet: a question in our own look, and playing offline is one of the answers.
        CHECK(AccountStore::add(first = player(-60), kPassword));
        world.down = true;
        Gate g;
        when(shown("Try again"), []() {
            CHECK(words(dialog()).contains("No internet"));
            button("Play offline")->click();
        });
        g.gate.start();
        CHECK(g.ends("offline"));
        world.down = false;
    }
    {
        // Closed, and forgotten.
        AccountStore::forgetPassword();
        Gate g;
        when(shown("Sign in instead"), []() {
            CHECK(button("Play offline"));
            static_cast<QDialog*>(dialog())->reject();
        });
        g.gate.start();
        CHECK(g.ends("cancelled") && AccountStore::accounts().size() == 1);
        Gate again;
        when(shown("Sign in instead"), []() {
            when(shown("Sign in with Microsoft"), []() { button("Sign in with Microsoft")->click(); });
            button("Sign in instead")->click();
        });
        again.gate.start();
        CHECK(again.ends("ready") && !AccountStore::isPasswordProtected() && AccountStore::accounts().size() == 1);
    }
}

// "Sign in", in both programs: who never wanted a master password is not asked for one.
static void anew() {
    World world;
    AccountStore::SavedAccount read;
    const auto microsoft = []() {
        when([]() { return button("Sign in with Microsoft") || button("Unlock"); }, []() {
            CHECK(!field() && button("Sign in with Microsoft"));
            if (QPushButton* go = button("Sign in with Microsoft")) go->click();
            else static_cast<QDialog*>(dialog())->reject();
        });
    };
    // A file of the time when everybody had to have one, and nobody knows it here.
    fresh();
    put(AccountStore::accountFilePath(), kOld);
    CHECK(!AccountStore::choseMasterPassword());
    microsoft();
    CHECK(signInAccount({}, nullptr) && !AccountStore::isPasswordProtected() && AccountStore::accounts().size() == 1);
    CHECK(AccountStore::load(read) == Load::Ok);
    // Known, so whoever wants it keeps it.
    fresh();
    put(AccountStore::accountFilePath(), kOld);
    microsoft();
    CHECK(signInAccount({}, nullptr, kPassword) && AccountStore::load(read, kPassword) == Load::Ok && AccountStore::isPasswordProtected());
    // Chosen: it says so in every file from then on, and a new sign-in asks for it.
    fresh();
    AccountStore::SavedAccount first = player(600), second = player(600, true);
    CHECK(AccountStore::add(first, QString()) && AccountStore::changePassword(QString(), kPassword) && AccountStore::choseMasterPassword());
    CHECK(AccountStore::renew(first, kPassword) && AccountStore::choseMasterPassword());
    CHECK(AccountStore::add(second, kPassword) && AccountStore::choseMasterPassword());
    when(shown("Unlock"), []() { static_cast<QDialog*>(dialog())->reject(); });
    CHECK(!signInAccount({}, nullptr) && AccountStore::isPasswordProtected());
    CHECK(AccountStore::changePassword(kPassword, QString()) && !AccountStore::choseMasterPassword());
    // It cannot be written down. That is said, nobody has to invent a password, and once more does not lead to Microsoft again.
    fresh();
    put(AccountStore::accountFilePath() + "/in-the-way", {});
    microsoft();
    int signIns = 0;
    when(shown("Try again"), [&]() {
        CHECK(!field() && words(dialog()).contains("could not be saved"));
        signIns = world.renewals;
        QDir(AccountStore::accountFilePath()).removeRecursively();
        button("Try again")->click();
    });
    CHECK(signInAccount({}, nullptr) && world.renewals == signIns && AccountStore::load(read) == Load::Ok);
}

#ifdef Q_OS_MACOS
// Another build of ATW is another program for macOS, but the key belongs to the helper, which stays the same. Needs an open login Keychain, so a desktop session.
static void keychain() {
    fresh();
    const QString folder = QCoreApplication::applicationDirPath(), helper = qEnvironmentVariable("ATW_KEYCHAIN_HELPER");
    AccountStore::SavedAccount first = player(600), read;
    CHECK(AccountStore::add(first, QString()) && AccountStore::load(read) == Load::Ok && !AccountStore::isPasswordProtected());
    CHECK(!get(AccountStore::accountFilePath()).contains("refresh") && !get(AccountStore::accountFilePath()).contains("token"));
    const auto build = [&](const QString& name, const QString& from) {
        CHECK(QFile::copy(from, folder + '/' + name) && QProcess::execute("/usr/bin/codesign", {"--force", "--sign", "-", "--identifier", name, folder + '/' + name}) == 0);
        return folder + '/' + name;
    };
    const auto opens = [&](const QString& program, const QString& with) {
        QProcess child;
        QProcessEnvironment about = QProcessEnvironment::systemEnvironment();
        about.insert("ATW_KEYCHAIN_HELPER", with);
        child.setProcessEnvironment(about);
        child.start(program, {"--load"});
        CHECK(child.waitForFinished(20000));
        return Load(child.readAllStandardOutput().trimmed().toInt());
    };
    const QString next = build("next.build", QCoreApplication::applicationFilePath()), after = build("after.that", QCoreApplication::applicationFilePath());
    CHECK(opens(next, helper) == Load::Ok && opens(after, helper) == Load::Ok);
    // Another helper gets nothing, and one that finds the Keychain locked says so: then nothing is lost.
    CHECK(opens(next, build("another-helper", helper)) == Load::Unreadable);
    put(folder + "/locked", "#!/bin/sh\nexit 2\n");
    QFile::setPermissions(folder + "/locked", QFile::ReadOwner | QFile::WriteOwner | QFile::ExeOwner);
    CHECK(opens(next, folder + "/locked") == Load::Unavailable && opens(next, folder + "/gone") == Load::Unavailable);
    // As builds before v16 wrote it.
    QJsonObject old = QJsonDocument::fromJson(get(AccountStore::accountFilePath())).object();
    old["secret"] = QString::fromLatin1(QByteArray("keychain-v2:0123456789abcdef0123456789abcdef").toBase64());
    put(AccountStore::accountFilePath(), QJsonDocument(old).toJson());
    CHECK(AccountStore::accounts().size() == 1 && AccountStore::load(read) == Load::Unreadable);
}
#endif

static void dialogs() {
    fresh();
    AccountStore::SavedAccount first = player(600);
    CHECK(AccountStore::add(first, QString()));
    const auto caps = []() { return words(dialog()).contains("Caps Lock"); };
    {
        PasswordDialog create(PasswordDialog::Mode::Create);
        when(shown("Save"), [&]() {
            CHECK(dialog()->findChildren<BlockPasswordEdit*>().size() == 1);
            CHECK(field()->echoMode() == QLineEdit::Normal && words(dialog()).contains("Set a master password"));     // typed once, so it shows
            button("Save")->click();
            CHECK(words(dialog()).contains("Type your password first"));
            type("abc");
            button("Save")->click();
            CHECK(words(dialog()).contains("at least 4"));
            type("ab");
            CHECK(!caps());
            press(field(), Qt::Key_C, "C");
            CHECK(caps());
            press(field(), Qt::Key_1, "1");
            CHECK(caps());
            press(field(), Qt::Key_D, "d", Qt::ShiftModifier);
            CHECK(caps());
            press(field(), Qt::Key_D, "D", Qt::ShiftModifier);
            CHECK(!caps());
            type("abcd");
            press(field(), Qt::Key_Return, "\r");
        });
        CHECK(create.exec() == QDialog::Accepted);
        CHECK(create.password() == "abcd" && create.remember());
    }
    {
        CHECK(AccountStore::changePassword(QString(), kPassword));
        put(config("unlock.dat") + "/in-the-way", {});
        PasswordDialog unlock(PasswordDialog::Mode::Unlock);
        unlock.checkWith([](const QString& typed) { AccountStore::SavedAccount a; return AccountStore::load(a, typed) == Load::Ok; });
        when(shown("Unlock"), [&]() {
            CHECK(field()->echoMode() == QLineEdit::Password && words(dialog()).contains("MadeUpPlayer"));
            type(kPassword);
            button("Unlock")->click();
            CHECK(until([]() { return button("Continue") != nullptr; }) && words(dialog()).contains("can't remember your password") && !field()->isVisible());
            button("Continue")->click();
        });
        CHECK(unlock.exec() == QDialog::Accepted);
        CHECK(unlock.choice() == PasswordDialog::Choice::Password && unlock.password() == kPassword);
        QDir(config("unlock.dat")).removeRecursively();
    }
}

static void pipe() {
    const auto reader = [](const QString& name) {
        auto* child = new QProcess(qApp);
        child->start(QCoreApplication::applicationFilePath(), {"--read", name});
        CHECK(child->waitForStarted());
        return child;
    };
    const auto said = [](QProcess* child) { until([child]() { return child->state() == QProcess::NotRunning; }); return QString::fromUtf8(child->readAllStandardOutput()).trimmed(); };
    QPointer<PasswordPipe> one = new PasswordPipe(QString::fromUtf8("K\xC3\xA4se & Brot"), qApp);
    CHECK(one->name().size() > 30);
    // Somebody else read the name off the command line and was first.
    QProcess* thief = reader(one->name());
    rest(300);
    QProcess* right = reader(one->name());
    one->answer(right->processId());
    CHECK(said(right) == QString::fromUtf8("[K\xC3\xA4se & Brot]"));
    CHECK(said(thief) == "[]");
    CHECK(until([&]() { return !one; }, 3000));        // it answers once
    CHECK(PasswordPipe::read("atw-nobody").isEmpty());
}

int main(int argc, char* argv[]) {
    if (argc > 2 && !qstrcmp(argv[1], "--read")) {
        QCoreApplication app(argc, argv);
        const QByteArray said = '[' + PasswordPipe::read(app.arguments()[2]).toUtf8() + ']';
        fwrite(said.constData(), 1, size_t(said.size()), stdout);
        return 0;
    }
    if (argc > 1 && !qstrcmp(argv[1], "--load")) {
        QCoreApplication app(argc, argv);
        AccountStore::SavedAccount saved;
        QTextStream(stdout) << int(AccountStore::load(saved)) << Qt::endl;
        return 0;
    }
    if (qEnvironmentVariableIsEmpty("ATW_ACCOUNTS_HERE")) {
        QCoreApplication app(argc, argv);
        QTemporaryDir folder;
        const QString there = folder.filePath(QFileInfo(app.applicationFilePath()).fileName()), here = QDir::toNativeSeparators(app.applicationDirPath());
        CHECK(QFile::copy(app.applicationFilePath(), there) && QDir(folder.path()).mkpath("data/lunar"));
        qputenv("ATW_ACCOUNTS_HERE", "1");
#ifdef Q_OS_MACOS
        const QString helper = folder.filePath("atw-keychain");
        CHECK(QFile::copy(ATW_KEYCHAIN, helper) && QFile::setPermissions(helper, QFile::ReadOwner | QFile::WriteOwner | QFile::ExeOwner));
        qputenv("ATW_KEYCHAIN_HELPER", helper.toLocal8Bit());
#endif
        qputenv("ATW_KEYCHAIN_SERVICE", "atw.accounts-test." + QByteArray::number(app.applicationPid()));       // apart from a player's own
        qputenv("PATH", here.toLocal8Bit() + QDir::listSeparator().toLatin1() + qgetenv("PATH"));     // Windows finds Qt there
        qputenv("XDG_DATA_HOME", folder.path().toLocal8Bit());                                        // and Linux keeps its key here
        const int code = QProcess::execute(there, app.arguments().mid(1));
#ifdef Q_OS_MACOS
        QProcess clean;
        clean.start("/usr/bin/security", {"delete-generic-password", "-s", qEnvironmentVariable("ATW_KEYCHAIN_SERVICE")});
        clean.waitForFinished();
#endif
        return failures || code ? 1 : 0;
    }
    QApplication app(argc, argv);
    QApplication::setQuitOnLastWindowClosed(false);
    Browser browser;
    QDesktopServices::setUrlHandler("https", &browser, "open");
    CHECK(AccountStore::accountFilePath().startsWith(FS::getPackageRoot()) && !QFile::exists(AccountStore::accountFilePath()));
    if (failures)
        return 1;
    const QString part = argc > 1 ? QString::fromLocal8Bit(argv[1]) : QString();
    const QList<QPair<QString, void (*)()>> parts{{"old", old}, {"store", store}, {"session", session}, {"gate", gate}, {"anew", anew}, {"dialog", dialogs}, {"pipe", pipe},
#ifdef Q_OS_MACOS
        {"keychain", keychain},
#endif
    };
    for (const auto& [name, run] : parts)
        if (part.isEmpty() || part == name)
            run();
    AccountStore::signOut();        // what lies in a keyring too
    QTextStream(stdout) << (failures ? "FAILED" : "ok") << Qt::endl;
    return failures ? 1 : 0;
}

#include "accounts_test.moc"
