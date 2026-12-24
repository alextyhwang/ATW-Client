// The launcher's own window without a screen, clicked through: what the setup offers, and the launcher that hides for the game.
//   setup_test packs|played|fast|hide|crash|open|settings
#include <QAbstractButton>
#include <QApplication>
#include <QElapsedTimer>
#include <QEventLoop>
#include <QTextStream>
#include <QTimer>

#include <functional>

#include "config/config.h"
#include "gui/mainwindow.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/launchbutton.h"
#include "gui/widgets/segmentswitch.h"
#include "gui/widgets/setupcards.h"
#include "package.h"
#include "shop.h"
#include "store.h"

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static void rest(int ms) {
    QEventLoop loop;
    QTimer::singleShot(ms, &loop, &QEventLoop::quit);
    loop.exec();
    QApplication::sendPostedEvents(nullptr, QEvent::DeferredDelete);
}

static bool until(const std::function<bool()>& done, int ms = 6000) {
    QElapsedTimer time;
    time.start();
    while (!done() && time.elapsed() < ms)
        rest(20);
    return done();
}

struct Setup {
    MainWindow window;
    MadeUpShop& shop;

    explicit Setup(MadeUpShop& shop) : shop(shop) {
        window.show();
        rest(600);
    }

    QAbstractButton* find(const QString& text) {
        for (QAbstractButton* button : window.findChildren<QAbstractButton*>())
            if (button->isVisible() && button->isEnabled() && (button->text() == text || button->accessibleName().startsWith(text)))
                return button;
        return nullptr;
    }
    bool press(const QString& text) {
        QAbstractButton* button = nullptr;
        until([&]() { return (button = find(text)) != nullptr; }, 2000);
        if (button)
            button->click();
        else
            QTextStream(stdout) << "There is no button " << text << Qt::endl;
        rest(30);       // in the middle of the movement: nobody has to wait for it
        return button;
    }
    SegmentSwitch* tabs() {
        for (SegmentSwitch* each : window.findChildren<SegmentSwitch*>(QStringLiteral("packVersions")))
            if (each->isVisible())
                return each;
        return nullptr;
    }
    void tab(int index) {
        tabs()->setCurrent(index);
        emit tabs()->picked(index);
    }
    QStringList packs() {
        QStringList names;
        for (PackCard* card : window.findChildren<PackCard*>())
            if (card->isVisible())
                names << card->accessibleName();
        return names;
    }
    int soon() {
        int count = 0;
        for (QWidget* each : window.findChildren<QWidget*>(QStringLiteral("packSoon")))
            count += each->isVisible();
        return count;
    }
    // Every pack that shows is one for this version, and there are some.
    bool only(const QString& version) {
        const QStringList names = packs();
        return !names.isEmpty() && std::all_of(names.begin(), names.end(), [&](const QString& name) { return name.endsWith(QStringLiteral(" of ") + version); });
    }
};

static QString startsWith() { return Config::load().gameVersion; }

// Going back and picking others.
static void packs(MadeUpShop& shop) {
    Setup setup(shop);
    CHECK(setup.press("Continue"));
    CHECK(setup.press("Minecraft 1.21.11"));
    CHECK(setup.press("Continue"));
    // Ahead of the page they are for.
    CHECK(until([&]() { return shop.asked().size() == 3; }));
    QStringList asked = shop.asked();
    asked.sort();
    CHECK(asked == QStringList({"1.21.11", "1.8.9", "26.4.1"}));
    CHECK(setup.press("Later"));
    CHECK(until([&]() { return setup.tabs() && setup.only("1.8.9"); }));
    CHECK(setup.tabs()->choices() == QStringList({"1.8.9", "26.4.1", "1.21.11"}));
    CHECK(startsWith() == "1.8.9");
    setup.tab(1);
    CHECK(until([&]() { return setup.only("26.4.1"); }));
    CHECK(setup.press("Look 2 of 26.4.1"));

    CHECK(setup.press("Back"));
    CHECK(setup.press("Back"));
    shop.delay("1.16.5", 1200);
    CHECK(setup.press("Minecraft 26.4.1"));     // not this one
    CHECK(setup.press("Minecraft 1.16.5"));
    CHECK(setup.press("Continue"));
    CHECK(until([&]() { return shop.asked().contains("1.16.5"); }, 300));
    CHECK(setup.press("Later"));
    CHECK(setup.tabs() && setup.tabs()->choices() == QStringList({"1.8.9", "1.21.11", "1.16.5"}));
    CHECK(setup.tabs()->current() == 0);
    CHECK(until([&]() { return setup.only("1.8.9"); }));
    setup.tab(2);
    // Not here yet: places for them, and nothing of another version.
    CHECK(setup.packs().isEmpty());
    CHECK(setup.soon() > 0);
    CHECK(until([&]() { return setup.only("1.16.5"); }));
    CHECK(setup.soon() == 0);
    setup.tab(1);
    CHECK(until([&]() { return setup.only("1.21.11"); }));
    // Nothing was asked for twice.
    CHECK(shop.asked().size() == 4);

    // What was picked for a version that is not wanted any more is not downloaded.
    CHECK(setup.press("Look 3 of 1.21.11"));
    CHECK(setup.press("Finish"));
    CHECK(until([&]() { return QFile::exists(Package::path("data/games/1.21.11/resourcepacks/p1d21d11x3.zip")); }));
    rest(300);
    CHECK(QDir(Package::path("data/games/26.4.1/resourcepacks")).entryList({"*.zip"}).isEmpty());
}

// The version played last comes first, and the player's own packs only where they fit.
static void played(MadeUpShop& shop) {
    Package::minecraft();
    const QString own = PackPlaces::home().minecraft.mid(Package::path(QString()).size()) + "/resourcepacks/";
    Package::put(own + "Old look/pack.mcmeta", "{\"pack\": {\"pack_format\": 1, \"description\": \"\"}}");
    Package::put(own + "Old look/assets/minecraft/textures/blocks/dirt.png", "x");
    Package::put(own + "New look/pack.mcmeta", "{\"pack\": {\"pack_format\": 75, \"description\": \"\"}}");
    Package::put(own + "New look/assets/minecraft/textures/block/dirt.png", "x");
    Setup setup(shop);
    CHECK(setup.press("Continue"));
    CHECK(setup.press("Skip"));
    CHECK(setup.press("Continue"));
    CHECK(setup.press("Later"));
    CHECK(until([&]() { return setup.tabs() && setup.packs().contains("New look"); }));
    const QString first = setup.tabs()->choices().value(0);
    CHECK(first.startsWith("1.21"));
    CHECK(startsWith() == first);
    CHECK(until([&]() { return setup.packs().contains("Look 1 of " + first); }));
    CHECK(!setup.packs().contains("Old look"));
    setup.tab(int(setup.tabs()->choices().indexOf("1.8.9")));
    CHECK(until([&]() { return setup.packs().contains("Old look") && setup.packs().contains("Look 1 of 1.8.9"); }));
    CHECK(!setup.packs().contains("New look") && !setup.packs().contains("Look 1 of " + first));

    // A card that was there before the list grew is still the same one.
    CHECK(setup.press("Back"));
    CHECK(setup.press("Back"));
    shop.delay("26.3", 900);
    CHECK(setup.press("Minecraft 26.3"));
    CHECK(setup.press("Minecraft " + first));       // the one that was first
    CHECK(setup.press("Continue"));
    CHECK(startsWith() == setup.window.findChildren<VersionCard*>().first()->version());
    CHECK(setup.press("Later"));
    CHECK(until([&]() { return setup.tabs() && setup.tabs()->choices() == QStringList({"1.8.9", "26.3"}); }));
    CHECK(startsWith() == "1.8.9");
}

// Pressing faster than anything moves.
static void fast(MadeUpShop& shop) {
    Setup setup(shop);
    for (int i = 0; i < 12; ++i) {
        QAbstractButton* button = setup.find(i % 3 == 2 ? "Back" : "Continue");
        if (!button)
            button = setup.find("Later");
        if (!button)
            button = setup.find("Back");        // the last page
        CHECK(button);
        if (button)
            button->click();
        rest(i % 4 * 15);
    }
    rest(600);
    // Everything is still, and the real page can be clicked.
    CHECK(setup.find("Continue") || setup.find("Finish") || setup.find("Later"));
}

static LaunchButton* launch(MainWindow& window) { return window.findChild<LaunchButton*>(); }

static void ready() {
    MadeUpStore::here << "1.8.9";
    Package::put("config/theme.json", "{\"version\": 1, \"accent\": \"blue\", \"sounds\": false}");
}

// Hidden while the game runs, back for its last picture, and again for the next start.
static void hide() {
    ready();
    MainWindow window;
    window.show();
    rest(300);
    for (int i = 0; i < 2; ++i) {
        Package::put("game.txt", "pid\ngo\n2600\ndrawn\n1500\nquit\n900\n");
        launch(window)->click();
        CHECK(window.isVisible());
        CHECK(until([&]() { return !window.isVisible(); }));
        CHECK(!QFile::exists(Package::path("data/tmp/launch-show/quit")));
        rest(300);
        CHECK(!window.isVisible());
        CHECK(until([&]() { return window.isVisible(); }));
        // Before the game's program is over, because its last picture fades over this window.
        CHECK(QFile::exists(Package::path("data/tmp/launch-show/quit")));
        CHECK(window.windowOpacity() == 1);
        rest(1800);
        CHECK(window.isVisible());
    }
}

// Back for the question after a crash, away again when it was answered with another start, and back when that ends without a word.
static void crash() {
    ready();
    Package::put("game.txt", "go\n2600\ndrawn\n1200\n-go\nstop\n1500\n-stop\n-drawn\n-gone\ngo\n2600\ndrawn\n1500\n");
    MainWindow window;
    window.show();
    rest(300);
    launch(window)->click();
    CHECK(until([&]() { return !window.isVisible(); }));
    CHECK(until([&]() { return window.isVisible(); }));
    CHECK(QFile::exists(Package::path("data/tmp/launch-show/stop")));
    CHECK(window.windowOpacity() == 1);
    CHECK(until([&]() { return !window.isVisible(); }, 9000));
    CHECK(until([&]() { return window.isVisible(); }));
    CHECK(window.windowOpacity() == 1);
    // Started again by hand while the game runs, it stays.
    Package::put("game.txt", "go\n2600\ndrawn\n2500\n");
    rest(300);
    launch(window)->click();
    CHECK(until([&]() { return !window.isVisible(); }));
    window.bringForward();
    rest(1200);
    CHECK(window.isVisible());
    rest(2500);
    CHECK(window.isVisible());
}

// Whoever wants it open has it open.
static void open() {
    ready();
    Package::put("config/settings.json", "{\"settingsVersion\": 2, \"closeOnLaunch\": false}");
    Package::put("game.txt", "go\n2600\ndrawn\n1500\nquit\n300\n");
    MainWindow window;
    window.show();
    rest(300);
    launch(window)->click();
    CHECK(until([]() { return QFile::exists(Package::path("data/tmp/launch-show/drawn")); }));
    rest(1000);
    CHECK(window.isVisible() && window.windowOpacity() == 1);
    CHECK(until([]() { return QFile::exists(Package::path("data/tmp/launch-show/quit")); }));
    rest(800);
    CHECK(window.isVisible());
}

// Hiding is the default, also where the old default was written down. A choice stays.
static void settings() {
    const auto hides = [](const QByteArray& file) {
        if (!file.isEmpty())
            Package::put("config/settings.json", file);
        return Config::load().closeOnLaunch;
    };
    CHECK(hides({}));
    CHECK(hides("{}"));
    CHECK(hides("{\"closeOnLaunch\": false}"));
    CHECK(hides("{\"closeOnLaunch\": true}"));
    CHECK(!hides("{\"settingsVersion\": 2, \"closeOnLaunch\": false}"));
    CHECK(hides("{\"settingsVersion\": 2}"));
    CHECK(hides("{\"closeOnLaunch\": false}"));
    Config config = Config::load();
    config.save();
    CHECK(Config::load().closeOnLaunch);
    config.closeOnLaunch = false;
    config.save();
    CHECK(!Config::load().closeOnLaunch);
    Config::load().save();
    CHECK(!Config::load().closeOnLaunch);
}

int main(int argc, char* argv[]) {
    QApplication app(argc, argv);
    QApplication::setApplicationName(QStringLiteral("atw-config"));
    if (const int done = Package::elsewhere(QString::fromLocal8Bit(argv[1])); done >= 0)
        return done;
    MadeUpShop shop;
    qputenv("ATW_PACKS_TEST", shop.address.toUtf8());
    const QString part = QString::fromLocal8Bit(argv[1]);
    Package::make();
    MadeUpStore::megabytesPerSecond = 0;
    AtwTheme::installApplicationTheme(app);
    if (part == QLatin1String("packs"))
        packs(shop);
    else if (part == QLatin1String("played"))
        played(shop);
    else if (part == QLatin1String("fast"))
        fast(shop);
    else if (part == QLatin1String("hide"))
        hide();
    else if (part == QLatin1String("crash"))
        crash();
    else if (part == QLatin1String("open"))
        open();
    else if (part == QLatin1String("settings"))
        settings();
    else
        ++failures;
    QTextStream(stdout) << part << ": " << (failures ? QStringLiteral("%1 failed").arg(failures) : QStringLiteral("ok")) << Qt::endl;
    return failures ? 1 : 0;
}
