#include <QApplication>
#include <QIcon>
#include <QCommandLineParser>
#include <QDateTime>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QFileDialog>
#include <QFileInfo>
#include <QFileSystemWatcher>
#include <QHBoxLayout>
#include <QJsonDocument>
#include <QJsonObject>
#include <QLockFile>
#include <QPointer>
#include <QProcess>
#include <QPushButton>
#include <QScreen>
#include <QStandardPaths>
#include <QTextStream>
#include <QTimer>

#include "auth/accountgate.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "auth/accountstore.h"
#include "auth/accountwork.h"
#include "auth/msaauth.h"
#include "auth/onlinereadiness.h"
#include "auth/othersessions.h"
#include "auth/passworddialog.h"
#include "auth/passwordpipe.h"
#include "auth/signindialog.h"
#include "config/config.h"
#include "core/packs/packversion.h"
#include "core/versions/gameversions.h"
#include "core/versions/versionstore.h"
#include "core/mods/weavemods.h"
#include "core/packs/packbook.h"
#include "core/packs/packservice.h"
#include "core/shaders/shaderfiles.h"
#include "core/shaders/shaderservice.h"
#include "launch/classarchive.h"
#include "launch/preparation.h"
#include "launch/closefade.h"
#include "launch/crashhelp.h"
#include "launch/launchshow.h"
#include "launch/offlinelauncher.h"
#include "launch/speedmods.h"
#include "launch/startwords.h"
#include "gui/widgets/setupdialog.h"
#include "updater/swap.h"
#include "util/fs.h"
#include "util/gamewindow.h"
#include "util/javahost.h"
#include "util/lineservice.h"
#include "util/linuxdesktop.h"
#include "util/macdesktop.h"
#include "util/processes.h"
#include "util/uisounds.h"

#include <functional>

#ifdef Q_OS_WIN
#include <fcntl.h>
#include <io.h>
#include <windows.h>
#include <userenv.h>
#else
#include <csignal>
#endif

namespace {
QString rectText(const QRect& r) {
    return QStringLiteral("%1,%2,%3,%4").arg(r.x()).arg(r.y()).arg(r.width()).arg(r.height());
}

QRect rectFrom(const QString& text) {
    const QStringList n = text.split(QLatin1Char(','));
    return n.size() == 4 ? QRect(n[0].toInt(), n[1].toInt(), n[2].toInt(), n[3].toInt()) : QRect();
}

// The opening for a start without the launcher window. It has a process of its
// own because this one is busy checking files and starting Java.
int runShow(QApplication& app, const Config& config, const QRect& icon, qint64 owner, bool justOpened) {
#ifdef Q_OS_MACOS
    MacDesktop::showInDock(true);       // for as long as this window is there; then the game has the icon
    if (justOpened || MacDesktop::inFront())
        MacDesktop::comeForward();
#else
    Q_UNUSED(justOpened);
#endif
    UiSounds::prepare();
    auto* show = new LaunchShow(LaunchShow::gameArea(config), {icon, QRect(), QImage()}, config.gameVersion);
    // The loading music still has to fade.
    QObject::connect(show, &LaunchShow::finished, &app, [&app]() {
        QTimer::singleShot(UiSounds::kFadeMs, &app, &QCoreApplication::quit);
    });
    show->open();
    UiSounds::playOpening(true);
#ifdef Q_OS_WIN
    const HANDLE process = OpenProcess(SYNCHRONIZE, FALSE, DWORD(owner));
    auto* timer = new QTimer(show);
    QObject::connect(timer, &QTimer::timeout, show, [show, process]() {
        if (process && WaitForSingleObject(process, 0) != WAIT_TIMEOUT)
            show->leave();
    });
    timer->start(250);
#else
    auto* timer = new QTimer(show);
    QObject::connect(timer, &QTimer::timeout, show, [show, owner]() {
        if (::kill(pid_t(owner), 0) != 0)
            show->leave();
    });
    timer->start(250);
#endif
    return QApplication::exec();
}

// The game has its user folder in the package, and what it starts inherits that. A browser or
// the system's file window needs the player's own. On Linux the game leaves it alone.
void leaveGameEnvironment() {
#ifdef Q_OS_WIN
    const QString home = QDir::fromNativeSeparators(qEnvironmentVariable("USERPROFILE"));
    if (!home.startsWith(QDir::fromNativeSeparators(FS::getPackageRoot()) + QLatin1Char('/'), Qt::CaseInsensitive))
        return;
    HANDLE user = nullptr;
    void* block = nullptr;
    if (!OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY | TOKEN_DUPLICATE, &user))
        return;
    if (CreateEnvironmentBlock(&block, user, FALSE)) {
        _wputenv_s(L"HOME", L"");
        for (const wchar_t* entry = static_cast<const wchar_t*>(block); *entry; entry += wcslen(entry) + 1) {
            const QString line = QString::fromWCharArray(entry), name = line.section(QLatin1Char('='), 0, 0);
            for (const char* moved : {"USERPROFILE", "HOME", "APPDATA", "LOCALAPPDATA", "TEMP", "TMP"})
                if (name.compare(QLatin1String(moved), Qt::CaseInsensitive) == 0)
                    _wputenv_s(name.toStdWString().c_str(), line.mid(name.size() + 1).toStdWString().c_str());
        }
        DestroyEnvironmentBlock(block);
    }
    CloseHandle(user);
#endif
}

// An owner that stays on top, or a window the game asks for could open behind a borderless game.
// usual is the size of that window, if it opens at its owner's corner instead of over its middle.
void placeOverGame(QWidget& owner, const QSize& usual = QSize()) {
    owner.setWindowFlags(Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint);
    QRect screen = QGuiApplication::primaryScreen()->geometry();
#ifdef Q_OS_WIN
    MONITORINFO monitor{};
    monitor.cbSize = sizeof(monitor);
    const HWND game = GetForegroundWindow();
    if (game && GetMonitorInfoW(MonitorFromWindow(game, MONITOR_DEFAULTTOPRIMARY), &monitor))
        for (const QScreen* each : QGuiApplication::screens())
            if (each->geometry().topLeft() == QPoint(monitor.rcMonitor.left, monitor.rcMonitor.top))
                screen = each->geometry();
#else
    const QPoint game = GameWindow::area(GameWindow::active()).center();
    for (const QScreen* each : QGuiApplication::screens())
        if (QRectF(each->geometry().topLeft(), QSizeF(each->geometry().size()) * each->devicePixelRatio()).contains(game))
            screen = each->geometry();
#endif
    owner.setGeometry(QRect(screen.center() - QPoint(qMin(usual.width(), screen.width()), qMin(usual.height(), screen.height())) / 2, QSize(1, 1)));
    owner.setWindowOpacity(0);
    owner.show();
    owner.activateWindow();
#ifdef Q_OS_MACOS
    MacDesktop::comeForward();
#endif
}

// The skin page of the newer games asks for the system's file window: Java has none there that
// works beside the game. Prints the path; 1 when nothing was chosen.
int chooseSkin() {
    QWidget owner;
    placeOverGame(owner, QSize(1200, 720));
    const QString file = QFileDialog::getOpenFileName(&owner, QStringLiteral("Choose a skin"),
        QStandardPaths::writableLocation(QStandardPaths::DownloadLocation), QStringLiteral("Skins (*.png)"));
    if (file.isEmpty())
        return 1;
    QString readable = file;
#ifdef Q_OS_MACOS
    // What was chosen here may be read by this program, and macOS would ask about the game. So it gets a copy.
    const QString folder = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp/chosen-skin"));
    QDir(folder).removeRecursively();
    const QString copy = folder + QLatin1Char('/') + QFileInfo(file).fileName();
    if (QDir().mkpath(folder) && QFile::copy(file, copy))
        readable = copy;
#endif
#ifdef Q_OS_WIN
    _setmode(_fileno(stdout), _O_BINARY);
#endif
    const QByteArray path = QDir::toNativeSeparators(readable).toUtf8();
    return fwrite(path.constData(), 1, size_t(path.size()), stdout) == size_t(path.size()) && fflush(stdout) == 0 ? 0 : 1;
}

// The same for the Packs page of all games. Adds what was chosen to the game's folder and prints a line of JSON for each: its name there, or what is wrong.
int choosePacks(const QString& gameDir) {
    QWidget owner;
    placeOverGame(owner, QSize(1200, 720));
    const QStringList files = QFileDialog::getOpenFileNames(&owner, QStringLiteral("Add resource packs"),
        QStandardPaths::writableLocation(QStandardPaths::DownloadLocation), QStringLiteral("Resource packs (*.zip)"));
    for (const QString& file : files) {
        PackInfo pack;
        QString error;
        const QString name = PackSelection::installFile(file, gameDir, PackBook::kIconPixels, pack, &error);
        LineService::send({{"name", name}, {"error", error}});
    }
    return files.isEmpty() ? 1 : 0;
}

void logLine(const QString& line) {
    QDir().mkpath(FS::getLunarLogsPath());
    QFile logFile(FS::combinePaths(FS::getLunarLogsPath(), QStringLiteral("main.log")));
    if (logFile.open(QIODevice::Append | QIODevice::Text))
        QTextStream(&logFile) << line << Qt::endl;
}

// A mod the game needs is gone: say which, and let the player start anyway.
class MissingModsDialog : public SetupDialog {
public:
    explicit MissingModsDialog(const QStringList& names)
        : SetupDialog(names.size() == 1 ? QStringLiteral("A mod is missing") : QStringLiteral("Some mods are missing"),
                      QStringLiteral("Missing: %1. Unpack ATW again to get the files back. Without them the game may run slower or look different.")
                          .arg(names.join(QStringLiteral(", ")))) {
        setWindowTitle(QStringLiteral("ATW Client - Missing mods"));
        QPushButton* start = button(QStringLiteral("Start anyway"), false);
        connect(start, &QPushButton::clicked, this, &QDialog::accept);
        trailing->addWidget(start);
        QPushButton* close = button(QStringLiteral("Close"), true);
        connect(close, &QPushButton::clicked, this, &QDialog::reject);
        trailing->addWidget(close);
    }
};

// Started by its desktop icon, with a version chosen that is not here. Only the launcher window downloads.
class NotHereDialog : public SetupDialog {
public:
    explicit NotHereDialog(const QString& id)
        : SetupDialog(QStringLiteral("Minecraft %1 is missing").arg(id),
                      QStringLiteral("Open ATW Client and press LAUNCH to download it.")) {
        setWindowTitle(QStringLiteral("ATW Client"));
        QPushButton* close = button(QStringLiteral("Close"), false);
        connect(close, &QPushButton::clicked, this, &QDialog::reject);
        trailing->addWidget(close);
        QPushButton* open = button(QStringLiteral("Open ATW Client"), true);
        connect(open, &QPushButton::clicked, this, &QDialog::accept);
        trailing->addWidget(open);
    }
};

// atw-launch --install VERSION..., and --remove, without a window. For scripts/versions/package.py and tests.
int changeVersions(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
    QStringList ids = app.arguments().mid(2);
    const bool removing = app.arguments().value(1) == QLatin1String("--remove");
    QTextStream out(stdout);
    VersionStore store;
    QElapsedTimer time;
    QString said;
    qint64 told = 0;
    std::function<void()> next = [&]() {
        if (ids.isEmpty())
            return app.exit(0);
        time.start();
        told = 0;
        said.clear();
        if (store.state(ids.first()) == (removing ? VersionStore::State::Missing : VersionStore::State::Ready)) {
            out << ids.takeFirst() << (removing ? " is not here" : " is here") << Qt::endl;
            return next();
        }
        removing ? store.remove(ids.first()) : store.install(ids.first());
    };
    QObject::connect(&store, &VersionStore::changed, &app, [&](const QString& id) {
        if (ids.isEmpty() || id != ids.first())
            return;
        if (store.state(id) == VersionStore::State::Loading) {
            const VersionStore::Progress now = store.progress(id);
            if (now.words != said || time.elapsed() - told >= 1000) {
                told = time.elapsed();
                out << QStringLiteral("%1 s  %2  %3 of %4 MB").arg(double(told) / 1000, 0, 'f', 1).arg(said = now.words).arg(double(now.done) / 1e6, 0, 'f', 1).arg(double(now.total) / 1e6, 0, 'f', 1) << Qt::endl;
            }
        } else if ((store.state(id) == VersionStore::State::Ready) != removing) {
            out << id << (removing ? " removed" : " ready") << QStringLiteral(" after %1 s").arg(double(time.elapsed()) / 1000, 0, 'f', 1) << Qt::endl;
            ids.removeFirst();
            QMetaObject::invokeMethod(&app, next, Qt::QueuedConnection);
        }
    });
    QObject::connect(&store, &VersionStore::failed, &app, [&](const QString& id, const QString& why) {
        out << id << ": " << why << Qt::endl;
        app.exit(1);
    });
    QMetaObject::invokeMethod(&app, next, Qt::QueuedConnection);
    return QCoreApplication::exec();
}

// Weave 1.4.1 rarely dies while it loads its first classes; starting again works.
bool stoppedInWeaveStartup() {
    QFile log(FS::combinePaths(FS::getLunarLogsPath(), QStringLiteral("main.log")));
    if (!log.open(QIODevice::ReadOnly))
        return false;
    log.seek(qMax<qint64>(0, log.size() - 64 * 1024));
    return log.readAll().contains("ClassCircularityError: java/lang/Long$LongCache");
}

// The game was ended by a fault in a program library, such as the graphics driver, and not by an error of its own. Java writes hs_err for most of them.
bool stoppedByFault(qint64 code, const QDateTime& since) {
    constexpr quint32 kAccessViolation = 0xC0000005, kHeapDamaged = 0xC0000374;
    if (quint32(code) == kAccessViolation || quint32(code) == kHeapDamaged)
        return true;
    const QDir where(FS::combinePaths(FS::getLunarDirectory(), QStringLiteral("offline/multiver")));
    for (const QFileInfo& report : where.entryInfoList({QStringLiteral("hs_err_pid*.log")}, QDir::Files))
        if (report.lastModified() >= since)
            return true;
    return false;
}

// Every version but 1.8.9: the game says "running" in this note from the moment it uses the class cache until its
// menu is up (modern/start, ClassCache), or ends with this code if the cache no longer fits its mods.
bool stoppedInCachedStart(int code, qint64 sinceStart) {
    constexpr int kAgain = 77;
    if (code == kAgain)
        return true;
    const QDir notes(FS::combinePaths(GameVersions::lunarDirectory(), QStringLiteral("offline/multiver/cache/atw-starts")));
    for (const QFileInfo& note : notes.entryInfoList({QStringLiteral("*.txt")}, QDir::Files)) {
        QFile file(note.filePath());
        if (note.lastModified().msecsTo(QDateTime::currentDateTime()) <= sinceStart && file.open(QIODevice::ReadOnly) && file.readAll().startsWith("running"))
            return true;
    }
    return false;
}

// Explicit one-time transfer between the owner's machines. Consume the private
// input immediately, then obtain a fresh session and protect it on this OS.
int importAccount(QApplication& app, const QString& path) {
    const QFileInfo info(path);
    const auto publicAccess = QFileDevice::ReadGroup | QFileDevice::WriteGroup
        | QFileDevice::ReadOther | QFileDevice::WriteOther;
    if (!info.isFile() || info.isSymLink()
#ifndef Q_OS_WIN
            || (info.permissions() & publicAccess)
#endif
    ) {
        AccountStore::log(QStringLiteral("Account import: expected a private regular file."));
        return 1;
    }
    QFile input(path);
    if (!input.open(QIODevice::ReadOnly) || input.size() > 64 * 1024) {
        AccountStore::log(QStringLiteral("Account import: cannot read private input."));
        return 1;
    }
    const QByteArray bytes = input.readAll();
    input.close();
    if (!input.remove()) {
        AccountStore::log(QStringLiteral("Account import: cannot consume private input."));
        return 1;
    }
    const QJsonObject data = QJsonDocument::fromJson(bytes).object();
    const QString refresh = data["refreshToken"].toString();
    const QString clientId = data["clientId"].toString();
    const QString expectedUuid = data["uuid"].toString();
    if (refresh.isEmpty() || clientId.isEmpty() || expectedUuid.isEmpty()) {
        AccountStore::log(QStringLiteral("Account import: required fields missing."));
        return 1;
    }
    MsaAuth auth(clientId);
    QObject::connect(&auth, &MsaAuth::succeeded, &app, [&](const MinecraftAccount& account) {
        if (account.uuid != expectedUuid) {
            AccountStore::log(QStringLiteral("Account import: profile mismatch; existing sign-in preserved."));
            return app.exit(1);
        }
        AccountStore::SavedAccount saved{
            QString(), clientId, account};
        QString error;
        if (!AccountStore::add(saved, QString(), &error)) {
            AccountStore::log(QStringLiteral("Account import could not save sign-in: ") + error);
            return app.exit(1);
        }
        AccountStore::log(QStringLiteral("Imported and refreshed sign-in for %1.").arg(account.name));
        app.exit(0);
    });
    QObject::connect(&auth, &MsaAuth::failed, &app, [&](const QString& message, bool) {
        AccountStore::log(QStringLiteral("Account import failed: ") + message);
        app.exit(1);
    });
    QTimer::singleShot(0, &auth, [&]() { auth.refresh(refresh); });
    return QApplication::exec();
}

// Sign-in without a desktop session (for example over SSH or from an agent):
// prints the Microsoft device code, then saves the sign-in under the master
// password read from a private file. Prints no tokens or passwords.
int headlessSignIn(QApplication& app, const QString& clientId, const QString& passwordFile) {
    QTextStream out(stdout);
    QFile input(passwordFile);
    if (!input.open(QIODevice::ReadOnly) || input.size() > 4096) {
        out << "FAIL cannot read the master password file." << Qt::endl;
        return 1;
    }
    QString password = QString::fromUtf8(input.readAll());
    input.close();
    while (password.endsWith(QLatin1Char('\n')) || password.endsWith(QLatin1Char('\r')))
        password.chop(1);
    if (password.size() < 4) {
        out << "FAIL the master password must have at least 4 characters." << Qt::endl;
        return 1;
    }
    MsaAuth auth(clientId);
    QObject::connect(&auth, &MsaAuth::deviceCode, &app, [&](const QString& code, const QUrl& uri) {
        out << "CODE " << code << " at " << uri.toString() << Qt::endl;
    });
    QObject::connect(&auth, &MsaAuth::succeeded, &app, [&](const MinecraftAccount& account) {
        AccountStore::SavedAccount saved{QString(),
                                         MsaAuth::resolveClientId(clientId), account};
        QString error;
        if (!AccountStore::add(saved, password, &error)) {
            out << "FAIL signed in, but could not save: " << error << Qt::endl;
            return app.exit(1);
        }
        AccountStore::log(QStringLiteral("Signed in as %1 (headless) with a master password.").arg(account.name));
        out << "PASS signed in as " << account.name << "; saved under the master password." << Qt::endl;
        app.exit(0);
    });
    QObject::connect(&auth, &MsaAuth::failed, &app, [&](const QString& message, bool) {
        out << "FAIL " << message << Qt::endl;
        app.exit(1);
    });
    QTimer::singleShot(0, &auth, [&]() { auth.startDeviceLogin(); });
    return QApplication::exec();
}

// Checks the parts of sign-in that need no user: DPAPI, Lunar's date format,
// device-code issuance and polling, and rejection of a bad refresh token.
// Prints no codes or tokens and never touches account files.
int runAuthSelfTest(QApplication& app, const QString& clientId) {
    QTextStream out(stdout);
    int failures = 0;
    auto check = [&](bool ok, const QString& name) {
        out << (ok ? "PASS " : "FAIL ") << name << Qt::endl;
        failures += ok ? 0 : 1;
    };

    const QByteArray probe("atw-dpapi-probe");
    const QByteArray sealed = AccountStore::protect(probe);
    check(!sealed.isEmpty() && sealed != probe && AccountStore::unprotect(sealed) == probe, "sealing round trip");
    QByteArray tampered = sealed;
    if (!tampered.isEmpty())
        tampered[tampered.size() / 2] = char(tampered[tampered.size() / 2] ^ 0x5A);
    check(AccountStore::unprotect(tampered).isEmpty(), "sealing rejects damaged data");
    check(QDateTime::fromString(QStringLiteral("2026-10-06T12:30:00.123456789Z"), Qt::ISODateWithMs).isValid(),
          "Lunar nanosecond expiry parses");

    MsaAuth auth(clientId);
    out << "Client ID: " << MsaAuth::resolveClientId(clientId) << Qt::endl;
    bool issued = false;
    bool expectRefreshFailure = false;

    QObject::connect(&auth, &MsaAuth::deviceCode, [&](const QString& code, const QUrl& uri) {
        issued = true;
        check(!code.isEmpty(), QStringLiteral("device code issued (%1-character user code, %2)")
                                   .arg(code.size()).arg(uri.toString()));
        // Let polls run; "pending" is the only expected answer without a sign-in.
        QTimer::singleShot(12000, &app, [&]() {
            auth.cancel();
            check(true, "no token poll error within 12 s (authorization pending)");
            expectRefreshFailure = true;
            auth.refresh(QStringLiteral("not-a-real-refresh-token"));
        });
    });
    QObject::connect(&auth, &MsaAuth::failed, [&](const QString& message, bool needsSignIn) {
        if (expectRefreshFailure) {
            check(needsSignIn, "invalid refresh token asks for sign-in: " + message);
        } else {
            check(false, (issued ? "token poll: " : "device code: ") + message);
        }
        app.exit(failures == 0 ? 0 : 1);
    });
    QObject::connect(&auth, &MsaAuth::succeeded, [&](const MinecraftAccount&) {
        check(false, "unexpected sign-in success");
        app.exit(1);
    });

    auth.startDeviceLogin();
    return QApplication::exec();
}

// Saves a fake account, checks both files, then signs out. Refuses to run
// beside real account files, so use it on a scratch copy of the package.
int runAccountStoreSelfTest() {
    QTextStream out(stdout);
    const QString lunarPath = FS::getLunarAccountsPath();
    // The Lunar of the other versions has a file of its own, which has to say the same all along.
    QDir().mkpath(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/lunar")));
    const QString newerPath = FS::getAllLunarAccountsPaths().last();
    if (QFile::exists(AccountStore::accountFilePath()) || QFile::exists(lunarPath) || QFile::exists(newerPath)) {
        out << "Refusing: account files already exist here." << Qt::endl;
        return 2;
    }
    int failures = 0;
    auto check = [&](bool ok, const char* name) {
        out << (ok ? "PASS " : "FAIL ") << name << Qt::endl;
        failures += ok ? 0 : 1;
    };
    auto readAll = [](const QString& path) {
        QFile file(path);
        return file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray();
    };

    auto alike = [&]() {
        const QJsonObject one = QJsonDocument::fromJson(readAll(lunarPath)).object(), two = QJsonDocument::fromJson(readAll(newerPath)).object();
        QJsonObject rest = two["accounts"].toObject();
        bool empty = true;     // the newer versions need the key, but never get what belongs in it
        for (const QString& id : rest.keys()) {
            QJsonObject entry = rest[id].toObject();
            const QJsonValue key = entry.take(QStringLiteral("refreshToken"));
            empty = empty && key.isString() && key.toString().isEmpty();
            rest[id] = entry;
        }
        return newerPath != lunarPath && !two.isEmpty() && empty && one["accounts"] == rest && one["activeAccountLocalId"] == two["activeAccountLocalId"];
    };

    // Shaped like a real Minecraft token: Lunar reads its exp and iat claims.
    const QDateTime expiry = QDateTime::currentDateTimeUtc().addSecs(3600);
    auto base64Url = [](const QByteArray& data) {
        return data.toBase64(QByteArray::Base64UrlEncoding | QByteArray::OmitTrailingEquals);
    };
    const QString fakeToken = QString::fromLatin1(
        base64Url(R"({"alg":"none"})") + '.'
        + base64Url(QJsonDocument(QJsonObject{{"exp", expiry.toSecsSinceEpoch()},
                                              {"iat", QDateTime::currentSecsSinceEpoch()},
                                              {"fake-minecraft-token", true}})
                        .toJson(QJsonDocument::Compact))
        + ".unsigned");

    AccountStore::SavedAccount saved{QStringLiteral("11111111-2222-3333-4444-555555555555"), QString(), {}};
    saved.account = {QStringLiteral("AtwTest"), QStringLiteral("0123456789abcdef0123456789abcdef"),
                     QStringLiteral("2535400000000000"), fakeToken, expiry, QStringLiteral("fake-refresh-token")};
    const QString password = QStringLiteral("correct horse battery");
    QElapsedTimer timer;
    timer.start();
    check(AccountStore::save(saved, password), "save account with master password");
    out << "INFO key derivation and save took " << timer.elapsed() << " ms" << Qt::endl;
    check(!AccountStore::save(saved, QString()), "an account with a master password is not saved without it");
    check(AccountStore::isPasswordProtected(), "account.dat is a master-password file");

    AccountStore::SavedAccount loaded;
    check(AccountStore::load(loaded) == AccountStore::LoadStatus::Locked && loaded.account.name == "AtwTest",
          "load without password is Locked but shows the name");
    check(AccountStore::load(loaded, QStringLiteral("wrong password")) == AccountStore::LoadStatus::WrongPassword,
          "wrong master password is rejected");
    check(AccountStore::load(loaded, password) == AccountStore::LoadStatus::Ok
              && loaded.account.refreshToken == saved.account.refreshToken
              && loaded.account.uuid == saved.account.uuid && loaded.localId == saved.localId,
          "master password unlocks the account");
    QString metadataName;
    check(AccountStore::savedAccountMetadata(&metadataName) && metadataName == "AtwTest",
          "settings window reads the name without the password");
    const QByteArray sealed = readAll(AccountStore::accountFilePath());
    check(!sealed.contains("fake-refresh-token") && !sealed.contains(fakeToken.toLatin1()),
          "account.dat holds no plain tokens");

    const QByteArray lunar = readAll(lunarPath);
    const QJsonObject root = QJsonDocument::fromJson(lunar).object();
    const QJsonObject entry = root["accounts"].toObject()[saved.localId].toObject();
    check(root["activeAccountLocalId"].toString() == saved.localId
              && entry["accessToken"].toString() == saved.account.accessToken
              && entry["minecraftProfile"].toObject()["name"].toString() == saved.account.name,
          "accounts.json has the active Minecraft token");
    check(!lunar.contains("fake-refresh-token"), "accounts.json holds no refresh token");
    // Lunar refreshes any account whose refreshToken is non-null, even "", and
    // wipes it when that refresh fails. The key must be absent.
    check(!entry.contains(QStringLiteral("refreshToken")), "accounts.json entry has no refreshToken key");
    check(AccountStore::hasUsableLunarAccount(), "accounts.json expiry reads back as fresh");
    check(alike(), "the other versions' accounts.json says the same");

    // The Lunar contract test loads this file with Lunar's own account classes.
    // It holds only the fake tokens above.
    const QString fixture = qEnvironmentVariable("ATW_LUNAR_ACCOUNT_FIXTURE");
    if (!fixture.isEmpty()) {
        QFile::remove(fixture);
        check(QFile::copy(lunarPath, fixture), "copy accounts.json fixture");
    }

    if (AccountStore::canRememberPassword()) {
        check(AccountStore::rememberedPassword().isEmpty(), "no password is remembered at first");
        check(AccountStore::rememberPassword(saved.localId, password)
                  && AccountStore::rememberedPassword() == password,
              "remembered master password reads back");
        const QByteArray kept = readAll(AccountStore::rememberedPasswordPath());
        check(!kept.contains(password.toUtf8()) && !QByteArray::fromBase64(
                  QJsonDocument::fromJson(kept).object()["secret"].toString().toLatin1()).contains(password.toUtf8()),
              "unlock.dat holds no plain password");
        QString found, wrong = QStringLiteral("wrong password");
        check(AccountStore::open(loaded, found) == AccountStore::LoadStatus::Ok && found == password
                  && AccountStore::open(loaded, wrong) == AccountStore::LoadStatus::Ok && wrong == password,
              "the remembered password opens the account, also after a wrong one");
        QJsonObject broken = QJsonDocument::fromJson(kept).object();
        QByteArray bytes = QByteArray::fromBase64(broken["secret"].toString().toLatin1());
        bytes[bytes.size() - 20] = char(bytes[bytes.size() - 20] ^ 0x5A);
        broken["secret"] = QString::fromLatin1(bytes.toBase64());
        QFile unlock(AccountStore::rememberedPasswordPath());
        if (unlock.open(QIODevice::WriteOnly))
            unlock.write(QJsonDocument(broken).toJson());
        unlock.close();
        check(AccountStore::rememberedPassword().isEmpty(), "damaged unlock.dat is ignored");
        AccountStore::rememberPassword(saved.localId, password);
    }

    // A second account: the first one steps aside, and each keeps its own sealed file.
    AccountStore::SavedAccount second{QString(), QStringLiteral("client-b"), saved.account};
    second.account.name = QStringLiteral("AtwSecond");
    second.account.uuid = QStringLiteral("1123456789abcdef0123456789abcdef");
    second.account.refreshToken = QStringLiteral("second-refresh-token");
    check(AccountStore::add(second, password) && second.localId != saved.localId, "add a second account");
    auto names = []() {
        QStringList result;
        for (const AccountStore::AccountInfo& account : AccountStore::accounts())
            result << account.name + (account.current ? QStringLiteral("*") : QString());
        return result.join(QLatin1Char(' '));
    };
    const QString shelf = QFileInfo(AccountStore::accountFilePath()).path() + QStringLiteral("/accounts/");
    check(names() == "AtwSecond* AtwTest", "the new account is current and the first one stays in the list");
    check(AccountStore::accounts()[1].uuid == saved.account.uuid, "the list knows the player ids");
    check(readAll(shelf + saved.localId + "/account.dat") == sealed, "the first account's file moved unchanged");
    check(QJsonDocument::fromJson(readAll(lunarPath)).object()["accounts"].toObject().size() == 2, "the game knows both accounts");
    if (AccountStore::canRememberPassword())
        AccountStore::rememberPassword(second.localId, password);
    check(alike(), "the other versions know both too");
    check(AccountStore::makeCurrent(saved.localId) && names() == "AtwTest* AtwSecond", "switch back");
    check(alike(), "the switch reaches the other versions");
    check(AccountStore::load(loaded, password) == AccountStore::LoadStatus::Ok && loaded.account.refreshToken == "fake-refresh-token",
          "the switched account opens with the master password");
    check(!AccountStore::canRememberPassword() || AccountStore::rememberedPassword() == password,
          "the remembered password follows the switch");
    check(QJsonDocument::fromJson(readAll(lunarPath)).object()["activeAccountLocalId"].toString() == saved.localId
              && !AccountStore::followGame(), "the game starts with the switched account");
    QJsonObject switched = QJsonDocument::fromJson(readAll(lunarPath)).object();
    switched["activeAccountLocalId"] = second.localId;
    QFile inGame(lunarPath);
    if (inGame.open(QIODevice::WriteOnly))
        inGame.write(QJsonDocument(switched).toJson());
    inGame.close();
    check(AccountStore::followGame() && names() == "AtwSecond* AtwTest", "a switch made in the game is taken over");
    check(AccountStore::makeCurrent(saved.localId) && !AccountStore::followGame(), "and back again");
    switched = QJsonDocument::fromJson(readAll(newerPath)).object();
    switched["activeAccountLocalId"] = second.localId;
    QFile inNewer(newerPath);
    if (inNewer.open(QIODevice::WriteOnly))
        inNewer.write(QJsonDocument(switched).toJson());
    inNewer.close();
    check(AccountStore::followGame() && names() == "AtwSecond* AtwTest" && alike(), "a switch made in another version is taken over too");
    AccountStore::SavedAccount renewed;
    check(AccountStore::loadOther(saved.localId, renewed, password) == AccountStore::LoadStatus::Ok, "the other account opens too");
    renewed.account.refreshToken = QStringLiteral("renewed-refresh-token");
    check(AccountStore::renew(renewed, password) && names() == "AtwSecond* AtwTest", "renewing it changes nothing else");
    // Somebody switched, changed the password or removed the account while the new session was on its way.
    const QByteArray untouched = readAll(AccountStore::accountFilePath());
    check(AccountStore::loadOther(saved.localId, renewed, password) == AccountStore::LoadStatus::Ok && renewed.account.refreshToken == "renewed-refresh-token"
              && readAll(AccountStore::accountFilePath()) == untouched, "a renewed session goes to its own account, not to the current one");
    check(!AccountStore::renew(renewed, QStringLiteral("wrong password")) && !AccountStore::renew(renewed, QString())
              && AccountStore::loadOther(saved.localId, renewed, password) == AccountStore::LoadStatus::Ok, "an older password does not come back with it");
    AccountStore::SavedAccount gone = renewed;
    gone.localId = QStringLiteral("99999999-2222-3333-4444-555555555555");
    check(!AccountStore::renew(gone, password) && names() == "AtwSecond* AtwTest", "a removed account does not come back with it");
    AccountStore::SavedAccount again{QString(), QStringLiteral("client-b"), saved.account};
    check(AccountStore::add(again, password) && again.localId == saved.localId && names() == "AtwTest* AtwSecond",
          "signing in again replaces the entry instead of adding one");
    check(!AccountStore::makeCurrent(QStringLiteral("../..")) && !AccountStore::makeCurrent(QStringLiteral("unknown"))
              && names() == "AtwTest* AtwSecond", "unknown accounts are refused");
    check(AccountStore::remove(saved.localId) && names() == "AtwSecond*", "removing the current account leaves the other in charge");
    check(!QJsonDocument::fromJson(readAll(lunarPath)).object()["accounts"].toObject().contains(saved.localId), "and the game forgets it");
    check(!readAll(lunarPath).contains("refresh-token") && !readAll(newerPath).contains("refresh-token"), "accounts.json still holds no refresh token");
    check(alike(), "the removed account is gone from the other versions too");
    AccountStore::add(again, password);
    check(AccountStore::accounts().size() == 2, "two accounts before signing out");

    // A damaged ciphertext fails the authentication tag instead of decrypting.
    QJsonObject damaged = QJsonDocument::fromJson(sealed).object();
    QByteArray secret = QByteArray::fromBase64(damaged["secret"].toString().toLatin1());
    secret[secret.size() / 2] = char(secret[secret.size() / 2] ^ 0x5A);
    damaged["secret"] = QString::fromLatin1(secret.toBase64());
    QFile file(AccountStore::accountFilePath());
    if (file.open(QIODevice::WriteOnly))
        file.write(QJsonDocument(damaged).toJson());
    file.close();
    check(AccountStore::load(loaded, password) != AccountStore::LoadStatus::Ok, "damaged account.dat is rejected");

    // Without a master password: the system seals it, and nobody is asked for anything.
    AccountStore::signOut();
    AccountStore::SavedAccount plain{QString(), QStringLiteral("client-c"), saved.account};
    QString why;
    check(AccountStore::add(plain, QString(), &why) && !AccountStore::isPasswordProtected(), "sign in without a master password");
    if (!why.isEmpty())
        out << "INFO " << why << Qt::endl;
    check(AccountStore::load(loaded) == AccountStore::LoadStatus::Ok && loaded.account.refreshToken == saved.account.refreshToken
              && loaded.account.uuid == saved.account.uuid && loaded.clientId == plain.clientId, "it opens by itself");
    const QByteArray bySystem = readAll(AccountStore::accountFilePath());
    const QByteArray systemSecret = QByteArray::fromBase64(QJsonDocument::fromJson(bySystem).object()["secret"].toString().toLatin1());
    check(!systemSecret.isEmpty() && !systemSecret.contains("fake-refresh-token") && !systemSecret.contains(fakeToken.toLatin1()) && !bySystem.contains("fake-refresh-token"),
          "account.dat still holds no plain tokens");
    loaded.account.refreshToken = QStringLiteral("renewed-refresh-token");
    check(AccountStore::save(loaded, QString()) && AccountStore::load(loaded) == AccountStore::LoadStatus::Ok
              && loaded.account.refreshToken == "renewed-refresh-token", "a renewed session is saved the same way");
    AccountStore::SavedAccount more{QString(), QStringLiteral("client-b"), second.account};
    check(AccountStore::add(more, QString()) && names() == "AtwSecond* AtwTest", "a second account without one");
    check(AccountStore::loadOther(plain.localId, renewed, password) == AccountStore::LoadStatus::Ok && AccountStore::renew(renewed, password)
              && AccountStore::loadOther(plain.localId, renewed, QString()) == AccountStore::LoadStatus::Ok, "the first one keeps its own protection");
    check(AccountStore::changePassword(QString(), password) && AccountStore::isPasswordProtected()
              && AccountStore::load(loaded) == AccountStore::LoadStatus::Locked && AccountStore::load(loaded, password) == AccountStore::LoadStatus::Ok
              && AccountStore::loadOther(plain.localId, renewed, password) == AccountStore::LoadStatus::Ok
              && AccountStore::loadOther(plain.localId, renewed, QString()) == AccountStore::LoadStatus::Locked, "a master password can be set for all of them");
    check(!AccountStore::changePassword(QStringLiteral("wrong password"), QString()) && AccountStore::isPasswordProtected(), "it does not come off with a wrong one");
    check(AccountStore::changePassword(password, QString()) && AccountStore::load(loaded) == AccountStore::LoadStatus::Ok
              && loaded.account.refreshToken == "second-refresh-token"
              && AccountStore::loadOther(plain.localId, renewed, QString()) == AccountStore::LoadStatus::Ok
              && renewed.account.refreshToken == "renewed-refresh-token", "and can be taken away again, with every sign-in still there");

    AccountStore::signOut();
    check(!QFile::exists(AccountStore::accountFilePath()) && !QFileInfo::exists(shelf) && AccountStore::accounts().isEmpty(),
          "sign-out deletes every saved account");
    check(!QFile::exists(AccountStore::rememberedPasswordPath()), "sign-out forgets the master password");
    const QByteArray cleared = readAll(lunarPath);
    check(!cleared.contains(fakeToken.toLatin1()) && !AccountStore::hasUsableLunarAccount(),
          "sign-out strips accounts.json");
    check(alike() && !readAll(newerPath).contains(fakeToken.toLatin1()), "and that of the other versions");
    QFile::remove(lunarPath);
    QFile::remove(newerPath);
    return failures == 0 ? 0 : 1;
}
}

int main(int argc, char *argv[]) {
    // The game's Packs and Shaders pages. No window, so none of what follows.
    if (argc > 1 && qstrcmp(argv[1], "--packs") == 0)
        return PackService::run(argc, argv);
    if (argc > 1 && qstrcmp(argv[1], "--shaders") == 0)
        return ShaderService::run(argc, argv);
    if (argc > 2 && (qstrcmp(argv[1], "--install") == 0 || qstrcmp(argv[1], "--remove") == 0))
        return changeVersions(argc, argv);
    if (argc > 2 && qstrcmp(argv[1], "--archive") == 0)
        return ClassArchive::run(argc, argv);
    if (argc > 2 && qstrcmp(argv[1], "--prepare") == 0) {
        QCoreApplication app(argc, argv);
        Config config = Config::load();
        config.gameVersion = app.arguments().value(2);
        config.modLoader = QStringLiteral("Optifine");
        config.keepMemorySame = config.useWeave = true;
        return Preparation::run(config);
    }
    // The launcher's window has something to do with the saved sign-in (accountwork.h).
    if (argc > 1 && qstrcmp(argv[1], "--account-work") == 0) {
        QCoreApplication app(argc, argv);
        return AccountWork::serve(Config::load().msaClientId);
    }
#ifdef Q_OS_MACOS
    // For scripts/create_mac_package.py: Java's home gets the program 1.8.9 is started with.
    if (argc > 2 && qstrcmp(argv[1], "--java-host") == 0) {
        QCoreApplication app(argc, argv);
        const QString why = JavaHost::make(app.arguments().value(2) + QStringLiteral("/bin"), FS::combinePaths(FS::getPackageRoot(), QStringLiteral("branding/atw.icns")));
        QTextStream(stderr) << why;
        return why.isEmpty() ? 0 : 1;
    }
#endif
#ifdef Q_OS_LINUX
    LinuxDesktop::beforeApplication();
#endif
#ifdef Q_OS_MACOS
    MacDesktop::waitToBeAsked(true);
#endif
    QApplication app(argc, argv);
#ifdef Q_OS_LINUX
    LinuxDesktop::afterApplication();
#endif
    // An update that was cut off by a crash or the power leaves files of two versions behind.
    if (Swap::settle(FS::getPackageRoot(), false) == Swap::Start::Again) {
        QProcess::startDetached(FS::program(QStringLiteral("atw-launch")), QCoreApplication::arguments().mid(1), FS::getPackageRoot());
        return 0;
    }
    QApplication::setApplicationName(QStringLiteral("atw-launch"));
    QApplication::setApplicationDisplayName(QStringLiteral("ATW Client"));
    QApplication::setWindowIcon(AtwTheme::appIcon());
    AtwTheme::installApplicationTheme(app);
    // The sign-in dialog closes before the game starts; keep running for it.
    app.setQuitOnLastWindowClosed(false);

    QCommandLineParser parser;
    parser.addHelpOption();
    parser.addVersionOption();

    QCommandLineOption assetIndexOption("assetIndex",
        QCoreApplication::translate("assetIndexOverride", "Override the asset index version"),
        QCoreApplication::translate("assetIndexOverride", "e.g. 1.8 for Minecraft 1.8.9"));
    parser.addOption(assetIndexOption);

    QCommandLineOption xmsOption("xms",
        QCoreApplication::translate("xmsOverride", "Override initial memory"),
        QCoreApplication::translate("xmsOverride", "memory in megabytes"));
    parser.addOption(xmsOption);

    QCommandLineOption xmxOption("xmx",
        QCoreApplication::translate("xmxOverride", "Override maximum memory"),
        QCoreApplication::translate("xmxOverride", "memory in megabytes"));
    parser.addOption(xmxOption);

    QCommandLineOption versionOption("game-version",
        QCoreApplication::translate("gameVersion", "Start this Minecraft version instead of the chosen one"),
        QStringLiteral("version"));
    parser.addOption(versionOption);

    QCommandLineOption offlineOption("offline",
        QCoreApplication::translate("offline", "Start offline without signing in"));
    parser.addOption(offlineOption);

    QCommandLineOption authSelfTestOption("auth-selftest",
        QCoreApplication::translate("authSelfTest", "Check Microsoft sign-in endpoints and exit"));
    parser.addOption(authSelfTestOption);

    QCommandLineOption storeSelfTestOption("account-store-selftest",
        QCoreApplication::translate("storeSelfTest", "Check account storage in an empty package copy and exit"));
    parser.addOption(storeSelfTestOption);

    QCommandLineOption readinessOption("online-readiness",
        QCoreApplication::translate("onlineReadiness", "Check the saved sign-in for online play (redacted) and exit"));
    parser.addOption(readinessOption);

    QCommandLineOption importOption("import-account",
        QCoreApplication::translate("importAccount", "Consume a private account-transfer file and save a fresh sign-in"),
        QStringLiteral("file"));
    parser.addOption(importOption);

    QCommandLineOption signInOption("sign-in", QStringLiteral("Manage Microsoft sign-in without launching the game"));
    QCommandLineOption signInAnewOption("sign-in-anew", QStringLiteral("The same when the master password is forgotten"));
    signInAnewOption.setFlags(QCommandLineOption::HiddenFromHelp);
    parser.addOption(signInAnewOption);
    QCommandLineOption signOutOption("sign-out", QStringLiteral("Sign out of this ATW installation without launching the game"));
    QCommandLineOption passwordOption("master-password", QStringLiteral("Give the saved sign-in a master password, or take it away again"));
    parser.addOption(passwordOption);
    parser.addOption(signInOption);
    parser.addOption(signOutOption);

    QCommandLineOption headlessSignInOption("headless-sign-in",
        QStringLiteral("Sign in with a printed device code; save under the master password in this file"),
        QStringLiteral("password-file"));
    parser.addOption(headlessSignInOption);

    QCommandLineOption showOption("show", QStringLiteral("Only play the opening animation from this rectangle"), QStringLiteral("x,y,w,h"));
    QCommandLineOption ownerOption("owner", QStringLiteral("Process the animation belongs to"), QStringLiteral("pid"));
    QCommandLineOption originOption("origin", QStringLiteral("The launcher that plays the animation: its frame"), QStringLiteral("x,y,w,h"));
    QCommandLineOption windowOption("launcher-window", QStringLiteral("The launcher that plays the animation: its window"), QStringLiteral("handle"));
    QCommandLineOption openedOption("just-opened", QStringLiteral("The player opened atw-launch itself a moment ago"));
    for (QCommandLineOption option : {showOption, ownerOption, originOption, windowOption, openedOption}) {
        option.setFlags(QCommandLineOption::HiddenFromHelp);
        parser.addOption(option);
    }

    QCommandLineOption passwordFromOption("password-from", QStringLiteral("Where the launcher's window says its master password"), QStringLiteral("name"));
    passwordFromOption.setFlags(QCommandLineOption::HiddenFromHelp);
    parser.addOption(passwordFromOption);
    QCommandLineOption chooseSkinOption("choose-skin", QStringLiteral("Show the system's file window for a skin and print the chosen path"));
    chooseSkinOption.setFlags(QCommandLineOption::HiddenFromHelp);
    parser.addOption(chooseSkinOption);
    QCommandLineOption choosePacksOption("choose-packs", QStringLiteral("Show the system's file window for resource packs and add them to a game folder"), QStringLiteral("folder"));
    choosePacksOption.setFlags(QCommandLineOption::HiddenFromHelp);
    parser.addOption(choosePacksOption);
    QCommandLineOption fromGameOption("from-game", QStringLiteral("Show the sign-in window over the running game"));
    fromGameOption.setFlags(QCommandLineOption::HiddenFromHelp);
    parser.addOption(fromGameOption);

    parser.process(app);

    if (parser.isSet(chooseSkinOption) || parser.isSet(choosePacksOption) || parser.isSet(fromGameOption))
        leaveGameEnvironment();
    if (parser.isSet(chooseSkinOption))
        return chooseSkin();
    if (parser.isSet(choosePacksOption))
        return choosePacks(parser.value(choosePacksOption));

    if (parser.isSet(importOption))
        return importAccount(app, parser.value(importOption));

    Config config = Config::load();
    if (parser.isSet(headlessSignInOption))
        return headlessSignIn(app, config.msaClientId, parser.value(headlessSignInOption));
    if (parser.isSet(signOutOption)) {
        AccountStore::signOut();
        return QFile::exists(AccountStore::accountFilePath()) ? 1 : 0;
    }
    if (parser.isSet(signInAnewOption))
        return signInAnew(config.msaClientId, nullptr) ? 0 : 1;
    const QString known = parser.isSet(passwordFromOption) ? PasswordPipe::read(parser.value(passwordFromOption)) : QString();
    if (parser.isSet(signInOption)) {
        QWidget owner;
        const bool fromGame = parser.isSet(fromGameOption);
        if (fromGame)
            placeOverGame(owner);
        return signInAccount(config.msaClientId, fromGame ? &owner : nullptr, known) ? 0 : 1;
    }
    if (parser.isSet(passwordOption))
        return changeMasterPassword(nullptr) ? 0 : 1;
    if (parser.isSet(authSelfTestOption))
        return runAuthSelfTest(app, config.msaClientId);
    if (parser.isSet(storeSelfTestOption))
        return runAccountStoreSelfTest();
    if (parser.isSet(readinessOption))
        return runOnlineReadiness();

    if (parser.isSet(versionOption))
        config.gameVersion = parser.value(versionOption);
    if (parser.isSet(showOption))
        return runShow(app, config, rectFrom(parser.value(showOption)), parser.value(ownerOption).toLongLong(), parser.isSet(openedOption));

    // The Weave checks belong to 1.8.9, the speed mods to every other version.
    const GameVersions::Version& version = GameVersions::find(config.gameVersion);
    const bool classic = version.classic();
    PackVersion::setCurrent(config.gameVersion);
    config.modLoader = QStringLiteral("Optifine");
    config.keepMemorySame = true;
    // The game needs its mods, so Weave is not a choice.
    config.useWeave = true;

    if (parser.isSet(xmsOption))
        config.initialMemory = parser.value(xmsOption).toInt();
    if (parser.isSet(xmxOption))
        config.maximumMemory = parser.value(xmxOption).toInt();
    if (config.keepMemorySame)
        config.initialMemory = config.maximumMemory;

    // The icon pressed twice is one wish: until the menu is there, or a minute has passed, a second start of the same version ends here.
    QDir().mkpath(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp")));
    QLockFile starting(FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp/starting-") + version.id + QStringLiteral(".lock")));
    starting.setStaleLockTime(0);
    if (!starting.tryLock(0) && starting.error() == QLockFile::LockFailedError)
        return 0;

    OfflineLauncher launcher(config, parser.isSet(assetIndexOption), parser.value(assetIndexOption), &app);
    QObject::connect(&launcher, &OfflineLauncher::error, [&app](const QString& message) {
        logLine(QStringLiteral("[Launcher Error] ") + message);
        app.quit();
    });

    // The launcher window plays the opening itself; a desktop start gets a helper, and so does a second
    // start when that window is closed by then.
    const bool shows = LaunchShow::supported();
    const bool fromLauncher = parser.isSet(originOption);
#ifdef Q_OS_MACOS
    // The player opened this program itself. macOS leaves one without an icon behind, and lets it come forward only with its first window: a question here, or the loading window
    // of the other process.
    if (!fromLauncher)
        MacDesktop::comeForward();
    QElapsedTimer sinceOpened;
    sinceOpened.start();
#endif
    auto launcherOpen = [&]() {
#ifdef Q_OS_WIN
        return fromLauncher && IsWindow(HWND(quintptr(parser.value(windowOption).toULongLong())));
#else
        return fromLauncher && Processes::runs(FS::getPackageRoot(), {QStringLiteral("atw-config")});
#endif
    };
    const QRect origin = fromLauncher ? rectFrom(parser.value(originOption)) : LaunchShow::iconAtPointer().frame;
    QProcess helper;
    auto startShow = [&]() {
        if (!shows || launcherOpen() || helper.state() != QProcess::NotRunning)
            return;
        QStringList arguments{QStringLiteral("--show"), rectText(origin), QStringLiteral("--game-version"), config.gameVersion,
                              QStringLiteral("--owner"), QString::number(QCoreApplication::applicationPid())};
#ifdef Q_OS_MACOS
        // After a longer sign-in the player may be somewhere else.
        if (!fromLauncher && sinceOpened.elapsed() < 2500)
            arguments << QStringLiteral("--just-opened");
#endif
        helper.start(QCoreApplication::applicationFilePath(), arguments);
    };
    if (shows) {
        if (!fromLauncher)
            LaunchShow::clear();
        launcher.setShow(LaunchShow::folder(), LaunchShow::reducedMotion());
    }

    QPointer<CloseFade> folding;
    // The closing sound outlasts its picture, and ends with this program.
    QElapsedTimer sinceClosing;
    auto lastNote = [&sinceClosing]() {
        return sinceClosing.isValid() ? int(qMax<qint64>(0, UiSounds::kClosingMs - sinceClosing.elapsed())) : 0;
    };
    bool gameEnded = false, retried = false;
    QElapsedTimer running;
    AccountGate gate(config.msaClientId);
    gate.setPassword(known);
    OtherSessions others(config.msaClientId);
    QStringList notes;
    bool offlineNow = false, onlyOurs = false, modsSpoke = false;
    qint64 gamePid = 0;
    QDateTime startedAt;
    StartWords words;
    QTimer startingOver;
    startingOver.setInterval(500);
    QObject::connect(&startingOver, &QTimer::timeout, &app, [&]() {
        if (!gameEnded && !(shows && LaunchShow::has("drawn")) && running.elapsed() < 60000)
            return;
        startingOver.stop();
        starting.unlock();
    });
    auto launch = [&](bool offline) {
        launcher.setOfflineMode(offlineNow = offline);
        launcher.setOnlyOurs(onlyOurs);
        launcher.setNotes(notes);
        const bool first = LaunchShow::neverStarted(config.gameVersion);
        Preparation::await(version, [&words, first]() {
            words.say(first ? QStringLiteral("Preparing Minecraft for the first start") : QStringLiteral("Preparing Minecraft with your mods"));
        });
        // What the speed mods said about the internet stays until the game itself has something to say.
        if (!modsSpoke)
            words.say(QStringLiteral("Starting Minecraft"));
#ifdef Q_OS_MACOS
        MacDesktop::openGamesStill();
#endif
        startedAt = QDateTime::currentDateTime();
        running.start();
        startingOver.start();
        if (!launcher.launch())
            return app.exit(1);
        gamePid = launcher.pid();
        if (shows) {
            LaunchShow::put("pid", QByteArray::number(gamePid));
            bool online = launcher.signedIn();
#ifdef ATW_TESTING
            online |= qEnvironmentVariableIsSet("ATW_TEST_ONLINE");
#endif
            // Space on the loading screen joins Hypixel, unless this start goes to a server anyway.
            if (classic && online && !config.joinServerOnLaunch)
                LaunchShow::put("online");
            words.follow(FS::combinePaths(FS::getLunarLogsPath(), QStringLiteral("renderer.log")), first);
        }
        if (!offline)
            others.start(gate.masterPassword());
    };
    auto startGame = [&](bool offline) {
        if (shows) {
            QFile::remove(LaunchShow::file("stop"));
            LaunchShow::put("go");
            startShow();
        }
        notes.clear();
        modsSpoke = false;
        words.say(classic ? QStringLiteral("Starting Minecraft") : QStringLiteral("Checking your mods"));
        if (onlyOurs)
            notes << QStringLiteral("[Mods] This start leaves out every mod but ATW's own.");
        if (classic || onlyOurs)
            return launch(offline);
        auto* speedMods = new SpeedMods(version, FS::combinePaths(GameVersions::gameDirectory(config), QStringLiteral("mods")), &app);
        speedMods->ownRenderer = ShaderFiles(version.id, GameVersions::gameDirectory(config)).renderer() == QLatin1String(ShaderFiles::kMetal);
        QObject::connect(speedMods, &SpeedMods::doing, &app, [&](const QString& said) {
            modsSpoke = !said.isEmpty();
            words.say(modsSpoke ? said : QStringLiteral("Starting Minecraft"));
        });
        QObject::connect(speedMods, &SpeedMods::finished, &app, [&notes, launch, offline, speedMods]() {
            notes = speedMods->notes;
            speedMods->deleteLater();
            launch(offline);
        });
        speedMods->start();
    };
    // The player's answer to a crash. False when the game stays closed.
    auto helpAfterCrash = [&](CrashHelp& help, const CrashReport::Ended& ended) {
        logLine(QStringLiteral("[Launcher] The game stopped with code 0x%1. Said: %2").arg(ended.code, 8, 16, QLatin1Char('0')).arg(help.why().sentence));
        if (shows) {
            // The opening may still cover the screen. It comes back with the next "go".
            QFile::remove(LaunchShow::file("go"));
            LaunchShow::put("stop");
            QElapsedTimer waiting;
            for (waiting.start(); !LaunchShow::has("gone") && waiting.elapsed() < 1500;)
                QCoreApplication::processEvents(QEventLoop::WaitForMoreEvents | QEventLoop::AllEvents, 50);
        }
        const CrashDialog::Answer answer = help.ask();
        if (answer == CrashDialog::Answer::Close)
            return false;
        onlyOurs = answer == CrashDialog::Answer::OnlyOurs;
        gameEnded = retried = false;
        if (shows)
            LaunchShow::clear();
        // Hours later the sign-in may have to be renewed first.
        if (offlineNow)
            startGame(true);
        else
            gate.start();
        return true;
    };
    QObject::connect(&launcher, &OfflineLauncher::processFinished, &app, [&]() {
        if (!retried && classic && running.elapsed() < 30000 && stoppedInWeaveStartup()) {
            retried = true;
            QFile::remove(LaunchShow::file("pid"));
            if (launcher.launch()) {
                gamePid = launcher.pid();
                logLine(QStringLiteral("[Launcher] The game stopped in Weave's startup (ClassCircularityError); started it again."));
                if (shows)
                    LaunchShow::put("pid", QByteArray::number(launcher.pid()));
                return;
            }
        }
        // Rare, and gone the next time. Twice in a row is a real problem, and then the player hears of it.
        if (!retried && classic && !LaunchShow::has("quit") && running.elapsed() < 60000 && launcher.exitCode() != 0 && stoppedByFault(launcher.code(), startedAt)) {
            retried = true;
            QFile::remove(LaunchShow::file("pid"));
            const QString code = QString::number(quint32(launcher.code()), 16);
            if (launcher.launch()) {
                gamePid = launcher.pid();
                logLine(QStringLiteral("[Launcher] The game stopped with code 0x%1 while starting; started it again.").arg(code));
                if (shows)
                    LaunchShow::put("pid", QByteArray::number(launcher.pid()));
                return;
            }
        }
        // A start from the class cache that ends before the menu goes on without it the second time.
        if (!retried && !classic && !LaunchShow::has("quit") && launcher.exitCode() != 0 && stoppedInCachedStart(launcher.exitCode(), running.elapsed())) {
            retried = true;
            QFile::remove(LaunchShow::file("pid"));
            const int code = launcher.exitCode();
            if (launcher.launch()) {
                gamePid = launcher.pid();
                logLine(QStringLiteral("[Launcher] The game stopped with code %1 while starting from its class cache; started it again.").arg(code));
                if (shows)
                    LaunchShow::put("pid", QByteArray::number(launcher.pid()));
                return;
            }
        }
        gameEnded = true;
        const CrashReport::Ended ended{launcher.code(), gamePid, shows && LaunchShow::has("quit"), CrashHelp::shuttingDown(), startedAt, QDateTime::currentDateTime()};
        // Not from here: the launcher is still putting the ended game away.
        QTimer::singleShot(0, &app, [&, ended]() {
            CrashHelp help(config, ended);
            if (help.crashed() && helpAfterCrash(help, ended))
                return;
            if (!classic && !help.crashed())
                ClassArchive::makeLater(version);
            if (!folding)
                QTimer::singleShot(lastNote(), &app, &QCoreApplication::quit);
        });
    });

    // The game asked to end, by Quit, Alt+F4 or its X.
    QFileSystemWatcher watcher;
    if (shows) {
        LaunchShow::put("over");    // creates the folder
        QFile::remove(LaunchShow::file("over"));
        watcher.addPath(LaunchShow::folder());
        const quintptr window = parser.value(windowOption).toULongLong();
        QObject::connect(&watcher, &QFileSystemWatcher::directoryChanged, &app, [&, window]() {
            if (sinceClosing.isValid() || !LaunchShow::has("quit"))
                return;
#ifdef Q_OS_WIN
            HWND target = HWND(window);
            if (!window || !IsWindow(target) || !IsWindowVisible(target) || IsIconic(target))
                target = nullptr;
#else
            const quintptr target = QGuiApplication::platformName() == QLatin1String("xcb") && GameWindow::exists(window) ? window : 0;
#endif
            const quintptr game = CloseFade::find(launcher.pid());
            if (game) {
#ifdef Q_OS_WIN
                if (target)
                    SetWindowPos(target, HWND(game), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
#endif
                folding = new CloseFade(game, quintptr(target));
                QObject::connect(folding, &CloseFade::finished, &app, [&]() {
                    folding = nullptr;
                    if (gameEnded)
                        QTimer::singleShot(lastNote(), &app, &QCoreApplication::quit);
                });
                if (!folding->start())
                    delete folding;
            }
            UiSounds::playClosing();
            sinceClosing.start();
            LaunchShow::put("over");
        });
    }

    QObject::connect(&gate, &AccountGate::ready, &app, startGame);
    // Usually a second or two. Whoever does not answer is named, and later that it is the connection.
    QTimer slowSignIn;
    slowSignIn.setSingleShot(true);
    QString asked;
    QObject::connect(&gate, &AccountGate::waiting, &app, [&](const QString& forWhom) {
        asked = forWhom;
        words.say(QStringLiteral("Renewing your sign-in"));
        words.sayLater(QStringLiteral("Waiting for ") + forWhom, 2000);
        slowSignIn.start(8000);
    });
    QObject::connect(&slowSignIn, &QTimer::timeout, &app, [&]() { words.say(QStringLiteral("Slow internet, waiting for ") + asked); });
    QObject::connect(&gate, &AccountGate::ready, &slowSignIn, &QTimer::stop);
    QObject::connect(&gate, &AccountGate::cancelled, &slowSignIn, &QTimer::stop);
    QObject::connect(&gate, &AccountGate::asking, &slowSignIn, [&]() {
        slowSignIn.stop();
        words.say(QString());
    });
    QObject::connect(&gate, &AccountGate::asking, &app, [shows]() {
        if (shows)
            LaunchShow::put("stop");
    });
    QObject::connect(&gate, &AccountGate::cancelled, &app, &QCoreApplication::quit);
    QTimer::singleShot(0, &app, [&]() {
        if (!GameVersions::installed(version)) {
            logLine(QStringLiteral("[Launcher] ") + GameVersions::problem(version));
            if (shows)
                LaunchShow::put("stop");
            if (NotHereDialog(version.id).exec() == QDialog::Accepted)
                QProcess::startDetached(FS::program(QStringLiteral("atw-config")), {}, FS::getPackageRoot());
            return app.quit();
        }
        const QStringList missing = classic ? Atw::Core::WeaveMods::missing(Atw::Core::WeaveMods::list()) : QStringList();
        if (!missing.isEmpty()) {
            if (shows)
                LaunchShow::put("stop");
            if (MissingModsDialog(missing).exec() != QDialog::Accepted)
                return app.quit();
        }
        if (parser.isSet(offlineOption))
            return startGame(true);
        // The account played last, if it was switched in the game.
        AccountStore::followGame();
        if (!gate.willAsk())
            startShow();
        gate.start();
    });

    return QApplication::exec();
}
