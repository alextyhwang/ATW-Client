// The launch animation of 1.8.9 without a screen and without a game: Space for Hypixel, the files it and the game leave each other, and every
// way out of a join that nobody sees.
//   show_test toggle|remembers|keys|offline|off|world|other|quit|closed|silent|esc|early|pictures [OUT]
#include <QApplication>
#include <QDir>
#include <QElapsedTimer>
#include <QEventLoop>
#include <QKeyEvent>
#include <QPointer>
#include <QTextStream>
#include <QTimer>

#include <functional>

#include "config/accentsetting.h"
#include "gui/style/atwtheme.h"
#include "launch/launchshow.h"
#include "package.h"

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static void rest(int ms) {
    QEventLoop loop;
    QTimer::singleShot(ms, &loop, &QEventLoop::quit);
    loop.exec();
    QApplication::sendPostedEvents(nullptr, QEvent::DeferredDelete);
}

static bool until(const std::function<bool()>& done, int ms = 4000) {
    QElapsedTimer time;
    time.start();
    while (!done() && time.elapsed() < ms)
        rest(5);
    return done();
}

static QByteArray said(const char* name) {
    QFile file(LaunchShow::file(name));
    return file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray("none");
}

// A start as far as the menu is not there yet. The game is this program once more, doing nothing.
struct Start {
    QProcess game;
    QPointer<LaunchShow> show;
    QElapsedTimer since;

    explicit Start(bool online = true, QSize size = QSize(960, 540)) {
        LaunchShow::clear();
        game.start(QCoreApplication::applicationFilePath(), {QStringLiteral("game")});
        game.waitForStarted();
        LaunchShow::put("pid", QByteArray::number(game.processId()));
        const QRect screen(QPoint(), size);
        show = new LaunchShow(screen, {QRect(100, 40, 400, 460), QRect(140, 380, 320, 62), QImage()}, QStringLiteral("1.8.9"));
        show->open();
        rest(1800);
        if (online)
            LaunchShow::put("online");
        LaunchShow::put("at", "0.6 Loading sounds");
        rest(400);
    }
    ~Start() {
        if (show)
            show->leave();
        until([this]() { return !show; });
        game.kill();
        game.waitForFinished();
    }
    void key(int key, bool held = false) {
        QKeyEvent down(QEvent::KeyPress, key, Qt::NoModifier, QString(), held);
        QApplication::sendEvent(show, &down);
        rest(80);
    }
    // Whatever the last start left.
    void on() {
        if (said("join") != "1")
            key(Qt::Key_Space);
        CHECK(said("join") == "1");
    }
    // The game at the moment its menu would be there: as Show.java and Join.java do it.
    bool menu() {
        const bool joins = said("join") == "1" && !LaunchShow::has("gone");
        LaunchShow::put(joins ? "joining" : "drawn");
        since.start();
        return joins;
    }
    int uncovered(int ms = 4000) {
        until([this]() { return !show; }, ms);
        return show ? -1 : int(since.elapsed());
    }
};

static void toggle() {
    Start start;
    CHECK(said("join") == "none");
    start.key(Qt::Key_Space);
    CHECK(said("join") == "1");
    start.key(Qt::Key_Space, true);         // held down
    CHECK(said("join") == "1");
    start.key(Qt::Key_Space);
    CHECK(said("join") == "0");
    start.key(Qt::Key_Space);
    CHECK(said("join") == "1");
    CHECK(start.menu());
    rest(150);
    start.key(Qt::Key_Space);               // too late
    CHECK(said("join") == "1");
    CHECK(start.show);
}

// The next start begins with the last choice, and nobody has to press anything.
static void remembers() {
    {
        Start start;
        CHECK(said("join") == "none" && !AccentSetting::joinsHypixel());
        start.key(Qt::Key_Space);
        CHECK(until([]() { return AccentSetting::joinsHypixel(); }));
        CHECK(AccentSetting::sounds() == false);        // the other choices in that file stay
        start.key(Qt::Key_Escape);                      // this once
        CHECK(until([]() { return said("join") == "0"; }));
    }
    CHECK(AccentSetting::joinsHypixel());
    {
        Start start(false);                             // not without an account
        CHECK(said("join") == "none");
        CHECK(!start.menu());
    }
    CHECK(AccentSetting::joinsHypixel());
    {
        Start start;
        CHECK(said("join") == "1");
        CHECK(start.menu());
        LaunchShow::put("drawn", "world");
        CHECK(start.uncovered() >= 0);
    }
    {
        Start start;
        CHECK(said("join") == "1");
        start.key(Qt::Key_Space);
        CHECK(said("join") == "0");
        CHECK(!start.menu());
    }
    CHECK(!AccentSetting::joinsHypixel());
    Start start;
    CHECK(said("join") == "none");
}

// The game's window has the keyboard.
static void keys() {
    const QString space = Package::path(QStringLiteral("space"));
    QFile::remove(space);
    qputenv("ATW_TEST_SPACE", space.toLocal8Bit());
    Start start;
    // Still down from before, when ours had it.
    Package::put("space", "");
    rest(100);
    QWidget game;
    game.show();
    game.activateWindow();
    CHECK(until([&]() { return !start.show->isActiveWindow(); }));
    rest(200);
    CHECK(said("join") == "none");
    QFile::remove(space);
    rest(100);
    for (const char* wanted : {"1", "0", "1"}) {
        Package::put("space", "");
        rest(300);
        CHECK(said("join") == wanted);
        QFile::remove(space);
        rest(100);
    }
}

static void offline() {
    Start start(false);
    start.key(Qt::Key_Space);
    CHECK(said("join") == "none");
    CHECK(!start.menu());
    CHECK(start.uncovered() >= 0);
}

static void off() {
    {
        Start start;
        CHECK(!start.menu());
        const int took = start.uncovered();
        CHECK(took > 0 && took < 1200);
        CHECK(said("join") == "none");
        CHECK(!LaunchShow::has("joined-1.8.9") && LaunchShow::has("whole-1.8.9"));
    }
    // Off again before the menu is the same.
    Start start;
    start.key(Qt::Key_Space);
    start.key(Qt::Key_Space);
    CHECK(!start.menu());
    CHECK(start.uncovered() >= 0);
}

static void world() {
    Start start;
    start.on();
    CHECK(start.menu());
    LaunchShow::put("at", "1 Almost there");
    rest(1500);
    CHECK(start.show && !LaunchShow::has("gone"));
    start.since.start();
    LaunchShow::put("drawn", "world");
    const int took = start.uncovered();
    QTextStream(stdout) << "uncovered after " << took << " ms" << Qt::endl;
    CHECK(took > 0 && took < 750);
    CHECK(LaunchShow::has("gone"));
    CHECK(until([]() { return LaunchShow::has("joined-1.8.9"); }));
    CHECK(said("joined-1.8.9").toDouble() > 1.3 && said("joined-1.8.9").toDouble() < 1.9);
    CHECK(said("whole-1.8.9").toDouble() < 3.5);
}

// Refused, kicked, a question about a resource pack, limbo: for this window they are all the same.
static void other() {
    Start start;
    start.on();
    CHECK(start.menu());
    rest(600);
    start.since.start();
    LaunchShow::put("drawn");               // half written
    rest(100);
    CHECK(start.show && !LaunchShow::has("gone"));
    start.since.start();
    LaunchShow::put("drawn", "other");
    const int took = start.uncovered();
    QTextStream(stdout) << "uncovered after " << took << " ms" << Qt::endl;
    CHECK(took > 0 && took < 400);
    rest(100);
    CHECK(!LaunchShow::has("joined-1.8.9"));
}

static void quit() {
    Start start;
    start.on();
    CHECK(start.menu());
    rest(300);
    start.since.start();
    LaunchShow::put("quit");
    const int took = start.uncovered();
    CHECK(took > 0 && took < 400);
}

static void closed() {
    Start start;
    start.on();
    CHECK(start.menu());
    rest(300);
    CHECK(start.show);
    start.since.start();
    start.game.kill();
    start.game.waitForFinished();
    const int took = start.uncovered();
    CHECK(took > 0 && took < 400);
}

static void silent() {
    Start start;
    start.on();
    CHECK(start.menu());
    rest(19000);
    CHECK(start.show && !LaunchShow::has("gone"));
    const int took = start.uncovered();
    CHECK(took > 19900 && took < 20600);
}

static void esc() {
    {
        // While it loads: then the menu comes, not a server.
        Start start;
        start.on();
        start.since.start();
        start.key(Qt::Key_Escape);
        const int took = start.uncovered();
        CHECK(took > 0 && took < 400);
        CHECK(until([]() { return said("join") == "0"; }));
        CHECK(!start.menu());
    }
    // On the way there: the game goes on with its own screens.
    Start start;
    start.on();
    CHECK(start.menu());
    rest(300);
    start.since.start();
    start.key(Qt::Key_Escape);
    const int took = start.uncovered();
    CHECK(took > 0 && took < 400);
    CHECK(said("join") == "1");
}

// Pressed before the game told how far it is. The bar never goes back.
static void early() {
    Start start;
    start.on();
    LaunchShow::put("at", "0.95 Loading sounds");
    rest(700);
    CHECK(start.menu());
    rest(400);
    LaunchShow::put("drawn", "world");
    CHECK(start.uncovered() >= 0);
}

static void pictures(const QString& out) {
    for (const QSize size : {QSize(1440, 810), QSize(854, 480), QSize(504, 283)}) {
        Start start(true, size);
        const QString name = QStringLiteral("%1/squares-%2").arg(out).arg(size.width());
        rest(400);
        if (said("join") == "1")
            start.key(Qt::Key_Space);
        start.show->grab().save(name + "-off.png");
        start.on();
        start.show->grab().save(name + "-on.png");
        CHECK(start.menu());
        rest(900);
        start.show->grab().save(name + "-joining.png");
    }
}

int main(int argc, char* argv[]) {
    const QString part = argc > 1 ? QString::fromLocal8Bit(argv[1]) : QString();
    QApplication app(argc, argv);
    if (part == QLatin1String("game")) {
        QTimer::singleShot(100000, &app, &QApplication::quit);
        return QApplication::exec();
    }
    QApplication::setQuitOnLastWindowClosed(false);
    if (part != QLatin1String("pictures")) {
        const int result = Package::elsewhere(part);
        if (result >= 0)
            return result;
    }
    Package::make();
    AtwTheme::installApplicationTheme(app);
    const std::pair<const char*, void (*)()> parts[] = {{"toggle", toggle}, {"remembers", remembers}, {"keys", keys}, {"offline", offline}, {"off", off}, {"world", world}, {"other", other},
                                                        {"quit", quit}, {"closed", closed}, {"silent", silent}, {"esc", esc}, {"early", early}};
    bool found = part == QLatin1String("pictures") && argc > 2;
    if (found)
        pictures(QString::fromLocal8Bit(argv[2]));
    for (const auto& each : parts)
        if (part == QLatin1String(each.first)) {
            found = true;
            each.second();
        }
    QTextStream(stdout) << (found ? QString::number(failures) + QStringLiteral(" failed") : QStringLiteral("There is no such part")) << Qt::endl;
    return found ? failures : 2;
}
