// The launch animation of 1.8.9 without a screen and without a game: Space for Hypixel, the files it and the game leave each other, and every
// way out of a join that nobody sees.
//   show_test toggle|remembers|keys|offline|off|late|landing|unanswered|quick|world|other|quit|closed|silent|esc|bar|pictures [OUT]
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

    explicit Start(bool online = true, QSize size = QSize(960, 540), bool quick = false) {
        LaunchShow::clear();
        game.start(QCoreApplication::applicationFilePath(), {QStringLiteral("game")});
        game.waitForStarted();
        LaunchShow::put("pid", QByteArray::number(game.processId()));
        const QRect screen(QPoint(), size);
        show = new LaunchShow(screen, {QRect(100, 40, 400, 460), QRect(140, 380, 320, 62), QImage()}, QStringLiteral("1.8.9"));
        show->open();
        if (quick) {
            LaunchShow::put("online");
            rest(900);
            LaunchShow::put("at", "1 Almost there");
            CHECK(!menu());
            return;
        }
        rest(1800);
        if (online)
            LaunchShow::put("online");
        LaunchShow::put("at", "0.6 Loading sounds");
        rest(700);
    }
    ~Start() {
        if (show)
            show->leave();
        until([this]() { return !show; });
        game.kill();
        game.waitForFinished();
    }
    // Files are written by another thread, and this computer may be busy.
    static bool says(const char* wanted) { return until([wanted]() { return said("join") == wanted; }, 2000); }
    void key(int key, bool held = false) {
        QKeyEvent down(QEvent::KeyPress, key, Qt::NoModifier, QString(), held);
        QApplication::sendEvent(show, &down);
        rest(80);
    }
    // Whatever the last start left.
    void on() {
        if (said("join") != "1")
            key(Qt::Key_Space);
        CHECK(says("1"));
    }
    // How full the bar is, from its picture.
    double bar() {
        const QImage image = show->grab().toImage().convertToFormat(QImage::Format_RGB32);
        const double s = LaunchShow::cell(image.width(), image.height(), 1) / 2., left = image.width() / 2 - 284 * s, wide = 568 * s;
        const int y = int(image.height() / 2. + (481 - 405) * s);
        int full = 0;
        while (full < int(wide) && qBlue(image.pixel(int(left) + full + 1, y)) > 120)
            ++full;
        return full / wide;
    }
    // The game at the moment its menu would be there: as Show.java and Join.java do it.
    bool menu() {
        const bool joins = said("join") == "1" && !LaunchShow::has("gone");
        LaunchShow::put(joins ? "joining" : "drawn");
        since.start();
        return joins;
    }
    // Its menu is there, and it still looks for a yes until the launcher is gone. True when it joins.
    static bool looks(int ms = 3000) {
        QElapsedTimer time;
        for (time.start(); time.elapsed() < ms && !LaunchShow::has("gone"); rest(80))
            if (said("join") == "1") {
                LaunchShow::put("joining");
                return true;
            }
        return false;
    }
    void arrives() {        // in the world, and the window gives way to it
        rest(600);
        CHECK(show && !LaunchShow::has("gone"));
        since.start();
        LaunchShow::put("drawn", "world");
        const int took = uncovered();
        CHECK(took > 400 && took < 1050);
        CHECK(until([]() { return LaunchShow::has("joined-1.8.9"); }));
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
    CHECK(Start::says("1"));
    start.key(Qt::Key_Space, true);         // held down
    CHECK(Start::says("1"));
    start.key(Qt::Key_Space);
    CHECK(Start::says("0"));
    start.key(Qt::Key_Space);
    CHECK(Start::says("1"));
    CHECK(start.menu());
    rest(150);
    start.key(Qt::Key_Space);               // too late
    CHECK(Start::says("1"));
    CHECK(start.show);
}

// The next start begins with the last choice, and nobody has to press anything.
static void remembers() {
    {
        Start start;
        CHECK(said("join") == "none" && !AccentSetting::joinsHypixel());
        start.key(Qt::Key_Space);
        start.key(Qt::Key_Escape);                      // this once
        CHECK(until([]() { return AccentSetting::joinsHypixel(); }));
        CHECK(AccentSetting::sounds() == false);        // the other choices in that file stay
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
        CHECK(Start::says("1"));
        CHECK(start.menu());
        LaunchShow::put("drawn", "world");
        CHECK(start.uncovered() >= 0);
    }
    {
        Start start;
        CHECK(Start::says("1"));
        start.key(Qt::Key_Space);
        CHECK(Start::says("0"));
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
    Package::put("space", "game");
    rest(200);
    CHECK(said("join") == "none");
    QFile::remove(space);
    rest(100);
    for (const char* wanted : {"1", "0", "1"}) {
        Package::put("space", "game");
        rest(300);
        CHECK(Start::says(wanted));
        QFile::remove(space);
        rest(100);
    }
    // On the Mac the game counts them.
    LaunchShow::put("space", "1");
    CHECK(Start::says("0"));
    LaunchShow::put("space", "");           // half written
    LaunchShow::put("space", "2");
    CHECK(Start::says("1"));
    rest(200);
    CHECK(said("join") == "1");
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

// Space when the menu is there already, but the launcher still over it.
static void late() {
    Start start;
    CHECK(!start.menu());
    rest(100);
    start.key(Qt::Key_Space);
    CHECK(Start::looks());
    start.arrives();
    CHECK(until([]() { return AccentSetting::joinsHypixel(); }));
    CHECK(said("whole-1.8.9").toDouble() < 3.2);        // when the menu was there, not the world
}

// On, off and on again in the last moments, then Esc.
static void landing() {
    {
        Start start;
        CHECK(!start.menu());
        rest(100);
        for (int i = 0; i < 3; ++i)
            start.key(Qt::Key_Space);
        CHECK(Start::says("1"));
        CHECK(Start::looks());
        rest(150);
        start.key(Qt::Key_Space);           // too late
        CHECK(Start::says("1"));
        start.arrives();
    }
    {
        Start start;                        // begins with yes
        CHECK(Start::says("1"));
        start.key(Qt::Key_Space);
        CHECK(Start::says("0"));
        CHECK(!start.menu());
        rest(60);
        start.key(Qt::Key_Space);
        start.key(Qt::Key_Space);
        CHECK(!Start::looks());
        CHECK(said("join") == "0");
    }
    Start start;
    CHECK(!start.menu());
    rest(60);
    start.key(Qt::Key_Space);
    start.since.start();
    start.key(Qt::Key_Escape);
    const int took = start.uncovered();
    CHECK(took > 0 && took < 400);
    CHECK(until([]() { return said("join") == "0"; }));
}

// A game that does not answer a late yes: its menu, a second later.
static void unanswered() {
    Start start;
    CHECK(!start.menu());
    rest(100);
    start.since.start();
    start.key(Qt::Key_Space);
    const int took = start.uncovered();
    QTextStream(stdout) << "uncovered after " << took << " ms" << Qt::endl;
    CHECK(took > 1000 && took < 1600);
    CHECK(until([]() { return said("join") == "0"; }));
    CHECK(until([]() { return AccentSetting::joinsHypixel(); }));       // the next start does
}

// The menu is there before the letters are at home, and Space was on the last time: nobody has to press anything.
static void quick() {
    AccentSetting::saveJoinsHypixel(true);
    Start start(true, QSize(960, 540), true);
    CHECK(Start::looks());
    start.arrives();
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
    CHECK(took > 400 && took < 1050);       // half a second, and the fade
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
    CHECK(Start::says("1"));
}

// The bar keeps room for the way into the world, never goes back and is never full before the end.
static void bar() {
    for (int round = 0; round < 2; ++round) {       // the second begins with Space on
        Start start;
        rest(600);
        CHECK(start.bar() > .55 && start.bar() < .66);
        double last = 0;
        auto goesOn = [&](int ms) {
            QElapsedTimer time;
            for (time.start(); time.elapsed() < ms; rest(40)) {
                const double now = start.bar();
                CHECK(now >= last - .01 && now < .995);
                last = std::max(last, now);
            }
        };
        goesOn(100);
        start.on();
        LaunchShow::put("at", "0.8 Loading sounds");
        goesOn(800);
        const double with = last;
        CHECK(with > .6 && with < .79);
        start.key(Qt::Key_Space);
        CHECK(Start::says("0"));
        goesOn(200);
        start.on();
        LaunchShow::put("at", "1 Almost there");
        goesOn(800);
        CHECK(last < .97);
        CHECK(start.menu());
        const double before = last;
        goesOn(1500);
        CHECK(last > before);
        LaunchShow::put("drawn", "world");
        CHECK(start.uncovered() >= 0);
    }
}

static void pictures(const QString& out) {
    for (const QSize size : {QSize(1280, 720), QSize(1920, 1080), QSize(2560, 1440), QSize(3840, 2160), QSize(2400, 1560), QSize(854, 480), QSize(504, 283)}) {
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
    const std::pair<const char*, void (*)()> parts[] = {{"toggle", toggle}, {"remembers", remembers}, {"keys", keys}, {"offline", offline}, {"off", off}, {"late", late}, {"landing", landing}, {"unanswered", unanswered}, {"quick", quick},
                                                        {"world", world}, {"other", other},
                                                        {"quit", quit}, {"closed", closed}, {"silent", silent}, {"esc", esc}, {"bar", bar}};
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
