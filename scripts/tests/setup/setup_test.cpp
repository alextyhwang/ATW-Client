// The launcher's own window without a screen, clicked through: what the setup offers, and the launcher that hides for the game.
//   setup_test packs|played|line|fast|hide|crash|open|settings|mods|dropped|tiles|crown|looks|fetch|skeleton [OUT]
// hide, crash and open work on a real screen too, with QT_QPA_PLATFORM=windows, xcb, wayland or cocoa: then the made-up game's window takes the keyboard.
#include <QAbstractButton>
#include <QBuffer>
#include <QApplication>
#include <QElapsedTimer>
#include <QDropEvent>
#include <QKeyEvent>
#include <QMimeData>
#include <QMouseEvent>
#include <QPainter>
#include <QPushButton>
#include <QTabBar>
#include <QEventLoop>
#include <QFile>
#include <QScrollBar>
#include <QLabel>
#include <QLineEdit>
#include <QTextStream>
#include <QTimer>

#include <functional>
#include <utility>

#include "config/config.h"
#include "gui/mainwindow.h"
#include "gui/mods/modabout.h"
#include "core/packs/packselection.h"
#include "core/shaders/shaderlooks.h"
#include "core/versions/gameversions.h"
#include "gui/pages/packlist.h"
#include "gui/pages/packspage.h"
#include "gui/pages/skinpage.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/fetchbutton.h"
#include "gui/widgets/launchbutton.h"
#include "core/look/facestore.h"
#include "core/mods/weavemods.h"
#include "core/look/lookclient.h"
#include "gui/widgets/crown.h"
#include "gui/widgets/looktiles.h"
#include "gui/widgets/playerview.h"
#include "gui/widgets/segmentswitch.h"
#include "gui/widgets/setupcards.h"
#include "gui/widgets/skeleton.h"
#include "gui/widgets/valuefield.h"
#include "util/fs.h"
#include "package.h"
#include "person.h"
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
    CHECK(until([&]() { return shop.asked().contains("1.16.5"); }, 1500));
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

// The line at the top says how it is, keeps its place until the page changes, and a download that stopped is tried again there.
static void line(MadeUpShop& shop) {
    MadeUpStore::size = 1000;
    Setup setup(shop);
    rest(800);      // the search is done, which asks for downloads once more
    MadeUpStore::fails = true;
    MadeUpStore::megabytesPerSecond = 2000;
    DownloadBar* bar = setup.window.findChild<DownloadBar*>();
    CHECK(until([&]() { return bar->accessibleName() == "Minecraft 1.8.9, Stopped for now"; }));
    CHECK(bar->height() > 0);
    CHECK(setup.press("Continue"));
    CHECK(until([&]() { return bar->accessibleName() == "Minecraft 1.8.9, Ready"; }));
    CHECK(bar->height() > 0);
    MadeUpStore::megabytesPerSecond = 0;
    CHECK(setup.press("Back"));
    CHECK(bar->height() == 0);
    CHECK(setup.press("Continue"));
    CHECK(setup.press("Continue"));
    CHECK(bar->height() > 0 && bar->accessibleName().startsWith("Minecraft 26.4.1, Downloading"));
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
        Package::put("game.txt", "pid\ngo\n1200\nwindow\n1400\ndrawn\n1500\nquit\n900\n");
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

// The Packs tab: a plain list to use packs, order them and take them out, and the shaders in the same list. OUT gets pictures.
static void looks(const QString& out) {
    ready();
    const auto tile = [](int seed) {
        QImage image(16, 16, QImage::Format_ARGB32);
        for (int i = 0; i < 256; ++i)
            image.setPixelColor(i % 16, i / 16, QColor(i % 16 * 16, seed * 37 % 256, i / 16 * 16));
        QByteArray bytes;
        QBuffer buffer(&bytes);
        image.save(&buffer, "png");
        return bytes;
    };
    const QString game = QDir::fromNativeSeparators(FS::getMinecraftDirectory()).mid(Package::path(QString()).size()) + QLatin1Char('/'), packs = game + "resourcepacks/";
    for (const char* name : {"Blocks", "Over"})
        Package::put(packs + name + "/pack.mcmeta", "{\"pack\":{\"pack_format\":1,\"description\":\"Words of its own\"}}");
    for (int i = 0; i < 60; ++i) {
        const QString name = QString::number(i);
        Package::put(packs + "Blocks/assets/minecraft/textures/blocks/b" + name + ".png", tile(i));
        Package::put(packs + "Blocks/assets/minecraft/textures/items/i" + name + ".png", tile(i + 60));
        Package::put(packs + "Over/assets/minecraft/mcpatcher/cit/i" + name + ".png", tile(i + 120));
        Package::put(packs + "Over/assets/minecraft/mcpatcher/cit/i" + name + ".properties", "items=stick\nnbt.ExtraAttributes.id=THING_" + name.toLatin1());
    }
    Package::put(game + "options.txt", "resourcePacks:[\"Blocks\"]\nincompatibleResourcePacks:[]\n");
    Package::put("config/settings.json", "{\"version\": \"1.8.9\"}");
    // One of our looks is in use, as a pack without content. The cards' pictures show Minecraft and are not in the repository: made up without them.
    for (const ShaderLook& look : ShaderLooks::all()) {
        const QString card = QStringLiteral("branding/shaders/") + look.id + QStringLiteral("-card.jpg"), real = QStringLiteral(ATW_SOURCE "/res/menu/shaders/") + look.id + QStringLiteral("-card.jpg");
        Package::put(card, "");
        QFile::remove(Package::path(card));
        if (!QFile::copy(real, Package::path(card))) {
            QImage made(320, 180, QImage::Format_RGB32);
            made.fill(QColor::fromHsv(look.name.size() * 40 % 360, 120, 150));
            made.save(Package::path(card));
        }
        if (look.id != QLatin1String("reimagined"))
            continue;
        const QString file = look.seen.value("1.8.9").values().constFirst().name;
        QByteArray profiles;
        for (int i = 0; i < 3; ++i)
            profiles += "profile." + look.profiles[i].toLatin1() + "=SHADOW_QUALITY=" + QByteArray::number(i + 1) + "\n";
        Package::put(game + "shaderpacks/" + file + "/shaders/shaders.properties", profiles);
        Package::put(game + "optionsshaders.txt", "shaderPack=" + file.toUtf8() + "\n");
    }
    MainWindow window;
    window.show();
    window.resize(608, 785);
    window.findChild<QTabBar*>("mainTabBar")->setCurrentIndex(2);
    PackList* list = window.findChild<PackList*>();
    CHECK(list);
    if (!list)
        return;
    const auto rowOf = [&](const QString& name) {
        for (int i = 0; i < list->model()->rowCount(); ++i)
            if (list->model()->index(i, 0).data().toString().startsWith(name + ","))
                return list->model()->index(i, 0);
        return QModelIndex();
    };
    const auto press = [&](const QString& name, int fromRight) {
        const QRect row = list->visualRect(rowOf(name));
        const QPointF at(fromRight ? row.right() - fromRight : row.left() + 80, row.center().y());
        for (const QEvent::Type type : {QEvent::MouseButtonPress, QEvent::MouseButtonRelease}) {
            QMouseEvent event(type, at, list->viewport()->mapToGlobal(at), Qt::LeftButton, type == QEvent::MouseButtonPress ? Qt::LeftButton : Qt::NoButton, Qt::NoModifier);
            QApplication::sendEvent(list->viewport(), &event);
        }
    };
    const auto picture = [&](const QString& name) {
        if (out.isEmpty())
            return;
        rest(600);
        QImage image(window.size() * window.devicePixelRatioF(), QImage::Format_RGB32);
        image.setDevicePixelRatio(window.devicePixelRatioF());
        image.fill(QColor(0x1a, 0x1c, 0x22));
        QPainter painter(&image);
        window.render(&painter);
        painter.end();
        image.save(out + "/looks-" + name + ".png");
    };
    const auto used = [&](const QStringList& packs) { return until([&]() { return PackSelection::read(Package::path(game)).packs == packs; }); };
    CHECK(until([&]() { return rowOf("Blocks").isValid() && rowOf("Over").isValid(); }));
    picture("first");
    // An overlay goes above the other one.
    press("Over", 30);
    CHECK(used({"Blocks", "Over"}));
    picture("used");
    // Down with the middle one of its three buttons, then out with the last.
    press("Over", 48);
    CHECK(used({"Over", "Blocks"}));
    press("Over", 20);
    CHECK(used({"Blocks"}));
    QLineEdit* search = nullptr;
    for (QLineEdit* each : window.findChildren<QLineEdit*>())
        if (each->accessibleName() == "Search packs")
            search = each;
    CHECK(search);
    // What is in use is never left out.
    search->setText("nothing like it");
    CHECK(rowOf("Blocks").isValid() && !rowOf("Over").isValid());
    search->clear();
    CHECK(rowOf("Over").isValid());
    // The shaders take the place of the packs, without the search.
    for (SegmentSwitch* each : window.findChildren<SegmentSwitch*>())
        if (each->accessibleName() == "What to show") {
            QKeyEvent right(QEvent::KeyPress, Qt::Key_Right, Qt::NoModifier);
            QApplication::sendEvent(each, &right);
        }
    rest(50);
    CHECK(!rowOf("Blocks").isValid() && !search->isVisible());
    picture("shaders");
    // The look in use has its three levels on its card, and a click changes them.
    PackListModel* model = static_cast<PackListModel*>(list->model());
    const auto card = [&]() {
        for (int i = 0; i < model->rowCount(); ++i)
            if (model->row(i).shader && model->row(i).active)
                return i;
        return -1;
    };
    CHECK(card() >= 0 && model->row(card()).levels);
    CHECK(list->verticalScrollBar()->maximum() == 0);       // Off and all three without scrolling
    for (const int level : {2, 0}) {
        const QRect row = list->visualRect(model->index(card(), 0));
        const QPointF at(row.left() + 170 + level * 76 + 20, row.bottom() - 18);
        for (const QEvent::Type type : {QEvent::MouseButtonPress, QEvent::MouseButtonRelease}) {
            QMouseEvent event(type, at, list->viewport()->mapToGlobal(at), Qt::LeftButton, type == QEvent::MouseButtonPress ? Qt::LeftButton : Qt::NoButton, Qt::NoModifier);
            QApplication::sendEvent(list->viewport(), &event);
        }
        CHECK(until([&]() { return card() >= 0 && model->row(card()).level == level; }));
        picture(level ? "shader-high" : "shader-low");
    }
}

// The arrows get a version at once, without picking it and one after the other, and end a download again. OUT gets pictures.
static void fetch(const QString& out) {
    ready();
    MadeUpStore::size = 1000;
    MainWindow window;
    window.show();
    window.resize(608, 1050);       // nothing is scrolled away
    rest(300);
    const auto find = [&](const QString& name) -> QAbstractButton* {
        for (QAbstractButton* button : window.findChildren<QAbstractButton*>())
            if (button->isVisible() && (button->accessibleName() == name || button->text() == name || button->objectName() == name))
                return button;
        return nullptr;
    };
    const auto mouse = [](QAbstractButton* button, QEvent::Type type) {
        const QPointF at = button->rect().center();
        QMouseEvent event(type, at, button->mapToGlobal(at), Qt::LeftButton, type == QEvent::MouseButtonRelease ? Qt::NoButton : Qt::LeftButton, Qt::NoModifier);
        QApplication::sendEvent(button, &event);
    };
    const auto click = [&](const QString& name) {
        QAbstractButton* button = find(name);
        if (!button)
            QTextStream(stdout) << "There is no button " << name << Qt::endl;
        CHECK(button);
        if (!button)
            return;
        // The pointer meets the arrow and nothing above it.
        CHECK(window.childAt(button->mapTo(&window, button->rect().center())) == button);
        mouse(button, QEvent::MouseButtonPress);
        mouse(button, QEvent::MouseButtonRelease);
        rest(30);
    };
    const auto picture = [&](const QString& name) {
        if (out.isEmpty())
            return;
        rest(600);
        QImage image(window.size() * window.devicePixelRatioF(), QImage::Format_RGB32);
        image.setDevicePixelRatio(window.devicePixelRatioF());
        image.fill(QColor(0x1a, 0x1c, 0x22));
        QPainter painter(&image);
        window.render(&painter);
        painter.end();
        image.save(out + "/fetch-" + name + ".png");
    };
    const auto queue = [](const QStringList& wanted) { return MadeUpStore::queue == wanted; };

    find("versionStrip")->click();
    rest(300);
    for (FetchButton* each : window.findChildren<FetchButton*>())
        if (each->isVisible())
            CHECK(each->width() >= 32 && each->height() >= 32);
    CHECK(!find("Download Minecraft 1.8.9"));
    picture("panel");
    click("Download Minecraft 26.3");
    CHECK(queue({"26.3"}) && startsWith() == "1.8.9" && find("Done"));
    click("Download Minecraft 26.4.1");
    CHECK(queue({"26.3", "26.4.1"}));
    MadeUpStore::megabytesPerSecond = 2000;
    rest(250);
    MadeUpStore::megabytesPerSecond = 0;
    CHECK(queue({"26.3", "26.4.1"}));
    picture("coming");
    // One that waits leaves the row, the running one stops.
    click("Stop downloading Minecraft 26.4.1");
    CHECK(queue({"26.3"}));
    click("Stop downloading Minecraft 26.3");
    CHECK(queue({}));
    // Two quick clicks are one.
    QAbstractButton* twice = find("Download Minecraft 26.3");
    CHECK(twice);
    if (twice)
        for (const QEvent::Type type : {QEvent::MouseButtonPress, QEvent::MouseButtonRelease, QEvent::MouseButtonDblClick, QEvent::MouseButtonRelease})
            mouse(twice, type);
    CHECK(queue({"26.3"}));
    // The rest of the tile picks, and its smaller versions have arrows too.
    click("Minecraft 1.21, Mounts of Mayhem");
    CHECK(startsWith() == "1.21.11" && queue({"26.3"}));
    click("Download Minecraft 1.21.4");
    CHECK(startsWith() == "1.21.11" && queue({"26.3", "1.21.4"}));
    picture("chips");
    // The strip gets the chosen one without starting it.
    click("Done");
    picture("strip");
    LaunchButton* button = launch(window);
    const QString version = "1.21.11";
    CHECK(button->fetchButton()->isVisible());
    mouse(button->fetchButton(), QEvent::MouseButtonPress);
    mouse(button->fetchButton(), QEvent::MouseButtonRelease);
    CHECK(queue({"26.3", "1.21.4", version}));
    picture("strip-waiting");
    MadeUpStore::megabytesPerSecond = 9000;
    CHECK(until([&]() { return MadeUpStore::here.contains(version); }));
    rest(300);
    CHECK(button->mode() == LaunchButton::Mode::Launch && !button->fetchButton()->isVisible());
    CHECK(MadeUpStore::here.contains("26.3") && MadeUpStore::here.contains("1.21.4"));
}

static const char* const kWeave = "data/home/.weave/mods/";

static void weave(const QByteArray& file, const QByteArray& id, const QByteArray& name) {
    Package::put(kWeave + QString::fromLatin1(file), Package::jar("weave.mod.json", "{\"modId\": \"" + id + "\", \"name\": \"" + name + "\"}"));
}

// The Mods tab, for both kinds of versions. OUT gets a picture of each state.
static void mods(const QString& out) {
    ready();
    for (const char* id : {"atw-overlay", "atw-levelhead", "atw-safe-walk", "atw-rebrand", "atw-render-boost", "rawinput", "nohitdelay", "atw-feel", "atw-audio-follow"})
        weave(QByteArray(id) + ".jar", id, id);
    weave("theirs.jar", "someones-mod", "Someone's Mod");
    const QString folder = "data/games/26.4.1/mods/";
    Package::put(folder + "minimap.jar", Package::jar("fabric.mod.json", "{\"id\": \"theirs\", \"name\": \"Their Minimap\", \"description\": \"A map.\"}"));

    for (const QString& version : {QStringLiteral("1.8.9"), QStringLiteral("26.4.1")}) {
        const bool old = version == QLatin1String("1.8.9");
        Package::put("config/settings.json", "{\"version\": \"" + version.toLatin1() + R"(", "agents": [{"path": "data/agents-custom/0/NoPinnedServers.jar", "option": "", "enabled": true}, {"path": "own/TheirAgent.jar", "option": "x", "enabled": true}]})");
        Package::put("data/agents-custom/0/NoPinnedServers.jar", "");
        Package::put("own/TheirAgent.jar", "");
        for (const bool before : {false, true}) {
            MainWindow window;
            window.show();
            window.resize(608, 785);
            QTabBar* tabs = window.findChild<QTabBar*>("mainTabBar");
            tabs->setCurrentIndex(1);
            rest(700);
            auto shows = [&](const QString& name) {
                for (QWidget* each : window.findChildren<QWidget*>())
                    if (each->isVisible() && each->accessibleName() == "About " + name)
                        return true;
                return false;
            };
            auto button = [&](const QString& name) -> QAbstractButton* {
                for (QAbstractButton* each : window.findChildren<QAbstractButton*>())
                    if (each->isVisible() && each->accessibleName().startsWith(name))
                        return each;
                return nullptr;
            };
            auto picture = [&](const QString& name) {
                if (out.isEmpty())
                    return;
                rest(500);
                QImage image(window.size(), QImage::Format_RGB32);
                image.fill(QColor(0x1a, 0x1c, 0x22));
                QPainter painter(&image);
                window.render(&painter);
                painter.end();
                image.save(out + "/mods-" + version + "-" + name + ".png");
            };
            const QStringList fast = old ? QStringList{"Render Boost", "Raw Input", "ATW Menu", "Audio Follow", "No Pinned Servers"} : QStringList{"Sodium", "Lithium", "FerriteCore"};
            const QStringList ours = old ? QStringList{"Minimap", "Player Outlines", "Aim Point", "Arrow Path", "Base Alerts", "Level Head", "Safe Walk", "No Hit Delay", "Low Ping Feel"} : QStringList{"Minimap", "Player Outlines", "Aim Point", "Arrow Path", "Base Alerts", "Level Head", "Safe Walk", "No Hit Delay"};
            for (const QString& name : ours)
                CHECK(shows(name));
            CHECK(shows(old ? "Someone's Mod" : "Their Minimap"));
            // Java agents stand among the mods: ours with what the game needs, the player's with their own.
            CHECK(shows("TheirAgent") == old && shows("No Pinned Servers") == (old && before));
            CHECK(old || (shows("Iris Shaders") && shows("Continuity") && shows("Entity Texture Features")));
            CHECK(old || (!shows("Raw Input") && shows("ATW Menu") == before));
            // Closed at first, and as it was left after that.
            for (const QString& name : fast)
                CHECK(shows(name) == before);
            QAbstractButton* line = button("Performance, ");
            CHECK(line && line->accessibleName() == (old ? "Performance, 5" : "Performance, 7"));
            if (before && old) {
                // Its page has the line it starts with, and takes it out of the list.
                for (QWidget* each : window.findChildren<QWidget*>())
                    if (each->isVisible() && each->accessibleName() == "About TheirAgent") {
                        QMouseEvent up(QEvent::MouseButtonRelease, QPointF(20, 10), each->mapToGlobal(QPointF(20, 10)), Qt::LeftButton, Qt::NoButton, Qt::NoModifier);
                        QApplication::sendEvent(each, &up);
                        break;
                    }
                rest(100);
                QLineEdit* option = window.findChild<ModAbout*>()->findChild<QLineEdit*>();
                CHECK(option && option->text() == "x");
                picture("agent");
                QAbstractButton* gone = nullptr;
                for (QAbstractButton* each : window.findChild<ModAbout*>()->findChildren<QAbstractButton*>())
                    if (each->text() == "Remove" && each->isVisible())
                        gone = each;
                CHECK(gone);
                if (gone)
                    gone->click();
                rest(100);
                CHECK(!shows("TheirAgent") && Config::load().agents.size() == 1 && QFile::exists(Package::path("own/TheirAgent.jar")));
            }
            if (before || !line)
                continue;
            picture("closed");

            // Every mod is found by other words too, also behind the closed line, and the list comes back as it was.
            QLineEdit* search = nullptr;
            for (QLineEdit* each : window.findChildren<QLineEdit*>())
                if (each->isVisible() && each->accessibleName() == "Search mods")
                    search = each;
            CHECK(search);
            if (!search)
                continue;
            for (const QString& typed : {QStringLiteral("chams"), QStringLiteral("optimal zone"), QStringLiteral("sens"), QStringLiteral("lag"), QStringLiteral("zzz")}) {
                search->setText(typed);
                rest(100);
                CHECK(shows("Player Outlines") == (typed == "chams") && shows("Aim Point") == (typed == "optimal zone"));
                CHECK(shows(old ? "Render Boost" : "Sodium") == (typed == "lag") && shows("Raw Input") == (old && typed == "sens"));
                CHECK(!button("Performance, "));
                picture("search-" + QString(typed).replace(' ', '-'));
            }
            search->setText("someones" + QString(old ? "" : " x"));
            rest(100);
            CHECK(shows("Someone's Mod") == old);
            search->clear();
            rest(100);
            line = button("Performance, ");
            CHECK(line && shows("Player Outlines") && !shows(old ? "Render Boost" : "Sodium"));

            if (old) {
                // What always loads has no switch.
                CHECK(button("Minimap") && button("Player Outlines") && !button("Raw Input") && !button("Render Boost"));
                const QString jar = Package::path(kWeave + QStringLiteral("atw-overlay.jar")), switches = Package::path("data/home/.weave/atw-overlay.json");
                auto saved = [&](const char* key) {
                    QFile file(switches);
                    return file.open(QIODevice::ReadOnly) && QJsonDocument::fromJson(file.readAll()).object()[QLatin1String(key)].toBool(true);
                };
                Package::put("data/home/.weave/atw-overlay.json", R"({"chams": false, "invisible": true, "mapCorner": 3})");
                button("Aim Point")->click();
                CHECK(!saved("optimalZone") && saved("minimap") && !saved("chams") && QFile::exists(jar));
                rest(100);
                CHECK(!button("Aim Point")->isChecked() && button("Minimap")->isChecked() && button("Player Outlines")->isChecked());
                button("Aim Point")->click();
                CHECK(saved("optimalZone"));
                // As the versions before left it: one switch for all, and the jar itself off.
                Package::put("data/home/.weave/atw-overlay.json", R"({"enabled": false})");
                CHECK(QFile::rename(jar, jar + ".disabled"));
                rest(500);      // the folder is watched
                CHECK(!button("Arrow Path")->isChecked() && !button("Minimap")->isChecked());
                button("Arrow Path")->click();
                CHECK(QFile::exists(jar) && saved("projectiles") && !saved("minimap") && !saved("outlines") && saved("enabled"));
                rest(500);
                CHECK(button("Arrow Path")->isChecked() && !button("Minimap")->isChecked());
                // Level Head's jar stays on, or the game would not list it. Its own settings stay too.
                const QString level = Package::path(kWeave + QStringLiteral("atw-levelhead.jar")), own = Package::path("data/home/.weave/atw-levelhead.json");
                Package::put("data/home/.weave/atw-levelhead.json", R"({"enabled": true, "displayMode": "bedwars", "hypixelApiKey": "k"})");
                button("Level Head")->click();
                auto levelHead = [&]() {
                    QFile file(own);
                    return file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()).object() : QJsonObject();
                };
                CHECK(QFile::exists(level) && !levelHead()["enabled"].toBool(true) && levelHead()["hypixelApiKey"].toString() == "k");
                rest(100);
                CHECK(!button("Level Head")->isChecked());
                button("Level Head")->click();
                CHECK(levelHead()["enabled"].toBool() && levelHead()["displayMode"].toString() == "bedwars");
                CHECK(!button("Safe Walk"));      // it starts off each time, so its switch is in the game
                // Both jars off, as the versions before left them: they load again, and what was off stays off.
                const QString walk = Package::path(kWeave + QStringLiteral("atw-safe-walk.jar"));
                CHECK(QFile::rename(level, level + ".disabled") && QFile::rename(walk, walk + ".disabled"));
                Atw::Core::WeaveMods::prepareForLaunch();
                CHECK(QFile::exists(level) && QFile::exists(walk) && !levelHead()["enabled"].toBool(true));
                rest(500);
                CHECK(!button("Level Head")->isChecked());
                button("Level Head")->click();
                button("Someone's Mod")->click();
                CHECK(QFile::exists(Package::path(kWeave + QStringLiteral("theirs.jar.disabled"))));
                rest(500);
                button("Someone's Mod")->click();
                CHECK(QFile::exists(Package::path(kWeave + QStringLiteral("theirs.jar"))));
            } else {
                CHECK(!button("Minimap"));
                button("Iris Shaders")->click();
                button("Their Minimap")->click();
                QFile off(Package::path(folder + "atw-off.txt"));
                CHECK(off.open(QIODevice::ReadOnly) && off.readAll() == "iris.jar\nminimap.jar\n");
                off.close();        // or nobody could write it
                rest(500);
                button("Iris Shaders")->click();
                button("Their Minimap")->click();
            }
            rest(300);
            for (QLabel* label : window.findChildren<QLabel*>("modNotice"))
                CHECK(!label->isVisible());
            line = button("Performance, ");
            line->click();
            rest(400);
            for (const QString& name : fast)
                CHECK(shows(name));
            picture("open");
            // Again and again, faster than it opens.
            for (int i = 0; i < 6; ++i) {
                line->click();
                rest(40);
            }
            CHECK(shows(fast.first()));
        }
    }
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

// The memory's number can be typed: Enter takes it, Escape and nonsense keep the old one.
static void typedValue() {
    ValueField field;
    QStringList told;
    QObject::connect(&field, &ValueField::entered, [&](double number, const QString& unit) { told << QString::number(number) + unit; });
    const auto type = [&](const char* words, int end) {
        field.setValue(QStringLiteral("4.0GB"));
        field.setText(QString::fromLatin1(words));
        QKeyEvent key(QEvent::KeyPress, end, Qt::NoModifier);
        QApplication::sendEvent(&field, &key);
        CHECK(field.text() == QLatin1String("4.0GB"));
    };
    type("6", Qt::Key_Return);
    type("6,5 GB", Qt::Key_Enter);
    type("5120mb", Qt::Key_Return);
    CHECK(told == QStringList({"6", "6.5gb", "5120mb"}));
    type("7", Qt::Key_Escape);
    type("much", Qt::Key_Return);
    type("", Qt::Key_Return);
    type("4.0GB", Qt::Key_Return);
    CHECK(told.size() == 3);
}

// A skin leaves the list by its small X or by Delete, and only that one.
// A pack from anywhere, dropped on the Packs tab: it is in the game's folder and in use. Anything else is refused in words. With OUT a picture of the tab.
static void dropped(const QString& out) {
    ready();
    Package::put("config/settings.json", "{\"version\": \"1.8.9\"}");
    Package::put("elsewhere/Mine.zip", Package::jar("pack.mcmeta", "{\"pack\": {\"pack_format\": 1, \"description\": \"Made up\"}}"));
    Package::put("elsewhere/Holiday.zip", Package::jar("photo.txt", "x"));
    MainWindow window;
    window.show();
    QTabBar* tabs = window.findChild<QTabBar*>("mainTabBar");
    PacksPage* page = window.findChild<PacksPage*>();
    CHECK(tabs && page);
    if (!tabs || !page)
        return;
    for (int i = 0; i < tabs->count() && !page->isVisible(); ++i) {
        tabs->setCurrentIndex(i);
        rest(300);
    }
    CHECK(page->isVisible());
    rest(1500);     // the first look is over
    QMimeData data;
    data.setUrls({QUrl::fromLocalFile(FS::getPackageRoot() + "/elsewhere/Mine.zip"), QUrl::fromLocalFile(FS::getPackageRoot() + "/elsewhere/Holiday.zip")});
    QDragEnterEvent enter(QPoint(50, 50), Qt::CopyAction, &data, Qt::LeftButton, Qt::NoModifier);
    QApplication::sendEvent(page, &enter);
    CHECK(enter.isAccepted());
    QDropEvent drop(QPointF(50, 50), Qt::CopyAction, &data, Qt::LeftButton, Qt::NoModifier);
    QApplication::sendEvent(page, &drop);
    rest(1500);
    const QString game = GameVersions::gameDirectory(Config::load());
    CHECK(QFile::exists(PackPlaces::gameFolder(game) + "/Mine.zip") && !QFile::exists(PackPlaces::gameFolder(game) + "/Holiday.zip"));
    CHECK(PackSelection::read(game).packs.contains("Mine.zip"));
    bool said = false;
    for (const QLabel* label : page->findChildren<QLabel*>())
        said |= label->text() == "Holiday.zip is not a resource pack.";
    CHECK(said);
    if (!out.isEmpty())
        window.grab().save(out + "/packs-added.png");
    // Many wrong files at once: two by name, the rest as a number.
    QList<QUrl> many;
    for (const char* name : {"A.zip", "B.zip", "C.zip", "D.zip"}) {
        Package::put(QStringLiteral("elsewhere/") + name, Package::jar("photo.txt", "x"));
        many << QUrl::fromLocalFile(FS::getPackageRoot() + "/elsewhere/" + name);
    }
    data.setUrls(many);
    window.resize(608, 785);
    QDragEnterEvent again(QPoint(50, 50), Qt::CopyAction, &data, Qt::LeftButton, Qt::NoModifier);
    QApplication::sendEvent(page, &again);
    if (!out.isEmpty())
        window.grab().save(out + "/packs-over.png");
    QDropEvent wrong(QPointF(50, 50), Qt::CopyAction, &data, Qt::LeftButton, Qt::NoModifier);
    QApplication::sendEvent(page, &wrong);
    CHECK(until([&]() {
        for (const QLabel* label : page->findChildren<QLabel*>())
            if (label->text() == "A.zip is not a resource pack. B.zip is not a resource pack. And 2 more.")
                return true;
        return false;
    }));
    if (!out.isEmpty())
        window.grab().save(out + "/packs-refused.png");
}

static void tiles() {
    LookTiles list({3, 2, 8, {16, 32}});
    list.resize(330, 300);
    list.fit(300);
    QVector<LookTile> skins(5);
    for (int i = 1; i < 5; ++i)
        skins[i].removable = true;
    skins[4].enabled = false;       // while a change is on its way
    list.setTiles(skins);
    list.show();
    QStringList heard;
    QObject::connect(&list, &LookTiles::picked, [&](int index) { heard << QStringLiteral("picked %1").arg(index); });
    QObject::connect(&list, &LookTiles::removed, [&](int index) { heard << QStringLiteral("removed %1").arg(index); });
    auto said = [&]() { return std::exchange(heard, {}).join(QLatin1Char(' ')); };
    auto click = [&](const QPoint& at) {
        QMouseEvent press(QEvent::MouseButtonPress, at, list.mapToGlobal(QPointF(at)), Qt::LeftButton, Qt::LeftButton, Qt::NoModifier);
        QApplication::sendEvent(&list, &press);
        return said();
    };
    auto corner = [&](int index) { return list.tileRect(index).topRight() + QPoint(-15, 15); };
    auto key = [&](int code, bool held = false) {
        QKeyEvent press(QEvent::KeyPress, code, Qt::NoModifier, {}, held);
        QApplication::sendEvent(&list, &press);
        return said();
    };
    CHECK(click(list.tileRect(2).center()) == "picked 2");
    CHECK(click(corner(2)) == "removed 2");
    CHECK(click(corner(0)) == "picked 0");
    CHECK(click(list.tileRect(4).center()).isEmpty());
    CHECK(click(corner(4)) == "removed 4");
    click(list.tileRect(0).center());
    CHECK(key(Qt::Key_Delete).isEmpty());
    key(Qt::Key_Right);
    CHECK(key(Qt::Key_Delete) == "removed 1");
    CHECK(key(Qt::Key_Delete, true).isEmpty());
}

// What picking Technoblade's skin does to his crown. OUT and SKIN, a skin's file, give pictures of it.
static void crown(const QString& out, const QString& file) {
    QImage skin(64, 64, QImage::Format_ARGB32);
    skin.fill(Qt::transparent);
    for (int x = 8; x < 16; ++x)
        for (int y = 8; y < 16; ++y)
            skin.setPixelColor(x, y, QColor(0xEE, 0x9B, 0x9B));
    for (int x = 32; x < 64; ++x)
        skin.setPixelColor(x, 10, QColor(0xCC, 0xBE, 0x00));
    const auto count = [](const QImage& picture) {
        int there = 0;
        for (int x = 32; x < 64; ++x)
            there += picture.pixelColor(x, 10).alpha() > 0;
        return there;
    };
    CHECK(count(Crown::lit(skin, 0)) == 0 && count(Crown::lit(skin, 0.25)) > 5 && count(Crown::lit(skin, 0.25)) < 27 && count(Crown::lit(skin, 0.43)) == 32);
    CHECK(Crown::lit(skin, 0.44).pixelColor(40, 10).blue() > 150);          // white hot
    CHECK(Crown::lit(skin, 3) == skin && Crown::lit(skin, 0.1).pixelColor(9, 9) == skin.pixelColor(9, 9));
    CHECK(Crown::light(0) == 0 && Crown::light(0.45) > 0.8 && Crown::light(3) == 0);

    if (out.isEmpty() || !skin.load(file))
        return;
    const LookModel model = Person::model();
    QWidget page;
    page.setStyleSheet("background: #1B1B1E");
    page.resize(230, 330);
    PlayerView player(&page);
    player.setGeometry(0, 20, 230, 310);
    player.setLook(&model, skin, false, {});
    Crown over(&player, &page);
    page.show();
    QImage sheet(230 * 6, 330, QImage::Format_RGB32);
    QPainter painter(&sheet);
    over.begin();
    QElapsedTimer clock;
    clock.start();
    int n = 0;
    for (const int at : {260, 460, 640, 950, 1400, 2700}) {
        rest(qMax<int>(1, at - int(clock.elapsed())));
        painter.drawPixmap(230 * n++, 0, page.grab());
    }
    painter.end();
    sheet.save(out + "/crown.png");
}

// Everything on the Skin and Packs tabs that comes later than its page. OUT gets rows of pictures: the page after so many milliseconds.
static void skeleton(const QString& out) {
    ready();
    qputenv("ATW_LOOK_TEST", "made up");
#ifdef Q_OS_WIN
    const QString java = QStringLiteral("runtime/java/bin/javaw.exe");
#else
    const QString java = QStringLiteral("runtime/java/bin/java");
#endif
    QDir().mkpath(QFileInfo(Package::path(java)).path());
    const QString stand = QFileInfo(FS::program("setup_look")).fileName();
    CHECK(QFile::copy(Package::path("../" + stand), Package::path(java)));
    Package::put("data/home/AppData/Roaming/.minecraft/libraries/com/google/code/gson/gson/2.2.4/gson-2.2.4.jar", "x");
    Package::put(QDir(FS::getPackageRoot()).relativeFilePath(FS::getWeaveModsDirectory()) + "/atw-rebrand.jar", Package::jar("weave.mod.json", "{\"modId\": \"atw-rebrand\", \"name\": \"ATW\"}"));
    Package::put("config/settings.json", "{\"version\": \"1.8.9\"}");
    Package::put("look.txt", "300 1300 250 7 6");

    MainWindow window;
    window.show();
    window.resize(608, 785);
    QTabBar* tabs = window.findChild<QTabBar*>("mainTabBar");
    const auto show = [&](const QString& name) {
        for (int i = 0; i < tabs->count(); ++i)
            if (tabs->tabText(i) == name)
                tabs->setCurrentIndex(i);
    };
    // The body of the window at these times after what() was done.
    const auto film = [&](const QString& name, const std::function<void()>& what, const QVector<int>& times) {
        const QRect body(18, 18 + 278, 572, 449);
        QImage row(body.width() * int(times.size()), body.height(), QImage::Format_RGB32);
        QPainter painter(&row);
        what();
        QElapsedTimer clock;
        clock.start();
        for (int i = 0; i < times.size(); ++i) {
            rest(qMax<int>(1, times[i] - int(clock.elapsed())));
            painter.drawPixmap(i * body.width(), 0, window.grab(body));
        }
        painter.end();
        if (!out.isEmpty())
            row.save(out + "/skeleton-" + name + ".png");
    };
    const auto tiles = [&](const char* name) {
        for (LookTiles* each : window.findChildren<LookTiles*>())
            if (each->accessibleName() == QLatin1String(name) && each->isVisible())
                return each;
        return static_cast<LookTiles*>(nullptr);
    };
    const auto waiting = [&](const char* name) { return tiles(name) ? tiles(name)->waiting() : -1; };
    const auto message = [&]() {
        const QFrame* frame = window.findChild<QFrame*>("lookMessage");
        return frame && frame->isVisible() ? frame->findChild<QLabel*>("setupStatus")->text() : QString();
    };
    const auto capes = [&](int index) {
        for (SegmentSwitch* each : window.findChildren<SegmentSwitch*>())
            if (each->isVisible() && each->accessibleName() == QLatin1String("Skins or capes")) {
                each->setCurrent(index);
                emit each->picked(index);
            }
    };
    // Leaves the tab long enough for the engine to end, without waiting for that.
    const auto again = [&](const QByteArray& times) {
        show("Game");
        Package::put("look.txt", times);
        for (SkinPage* page : window.findChildren<SkinPage*>())
            page->rest();
        rest(200);
    };
    rest(600);
    CHECK(!Skeleton::moving());

    film("skins", [&]() { show("Skin"); }, {60, 330, 900, 1500, 2100, 3400});
    CHECK(waiting("Skins") == 0 && message().isEmpty());
    rest(900);
    CHECK(!Skeleton::moving());

    // As many capes as the last time; each picture comes into its own place.
    again("300 1300 250 7 6");
    film("capes", [&]() { show("Skin"); capes(1); }, {60, 330, 900, 1500, 2000, 2500, 3600});
    CHECK(waiting("Capes") == 0);
    again("300 1300 250 7 6");
    show("Skin");
    CHECK(until([&]() { return waiting("Capes") == 7; }) && message().isEmpty());
    CHECK(until([&]() { return waiting("Capes") > 0 && waiting("Capes") < 6; }));
    CHECK(until([&]() { return waiting("Capes") == 0; }));

    // What is there at once has no shape, and one that has just come stays a moment.
    again("0 0 0 7 6");
    show("Skin");
    bool seen = false;
    QElapsedTimer since;
    CHECK(until([&]() {
        const bool now = waiting("Capes") > 0;
        if (now && !seen)
            since.start();
        if (seen && !now)
            CHECK(since.elapsed() >= Skeleton::kLeastMs - 40);
        const bool over = seen && !now;
        seen = now;
        return over || (!now && tiles("Capes") && tiles("Capes")->height() > 100);
    }));

    // No answer: the page's own words, and with "Try again" it all comes.
    again("100 700 50 7 6 fail");
    film("fails", [&]() { show("Skin"); }, {330, 700, 1700});
    CHECK(waiting("Capes") <= 0 && message().startsWith("Minecraft's servers"));
    rest(900);
    CHECK(!Skeleton::moving());
    for (QPushButton* button : window.findChildren<QPushButton*>())
        if (button->isVisible() && button->text() == QLatin1String("Try again"))
            button->click();
    CHECK(until([&]() { return waiting("Capes") > 0; }) && message().isEmpty());
    CHECK(until([&]() { return waiting("Capes") == 0; }));

    // Packs, found late. The one in use has its name at once.
    const QString packs = QDir::fromNativeSeparators(FS::getMinecraftDirectory()).mid(Package::path(QString()).size()) + QStringLiteral("/resourcepacks/");
    QImage icon(64, 64, QImage::Format_RGB32);
    for (int i = 0; i < 9; ++i) {
        const QString name = packs + QStringLiteral("Pack %1").arg(i + 1);
        icon.fill(QColor::fromHsv(i * 40, 140, 170));
        QByteArray bytes;
        QBuffer buffer(&bytes);
        icon.save(&buffer, "png");
        Package::put(name + "/pack.png", bytes);
        Package::put(name + "/pack.mcmeta", "{\"pack\":{\"pack_format\":1,\"description\":\"Words of its own\"}}");
        Package::put(name + "/assets/minecraft/textures/blocks/dirt.png", bytes);
    }
    Package::put(packs + "../options.txt", "resourcePacks:[\"Pack 3\"]\nincompatibleResourcePacks:[]\n");
    qputenv("ATW_SLOW_PACKS", "1100");
    PackList* list = window.findChild<PackList*>();
    int most = 0;
    const QMetaObject::Connection watch = QObject::connect(list->model(), &QAbstractItemModel::modelReset, [&]() { QTimer::singleShot(0, list, [&]() { most = qMax(most, list->waiting()); }); });
    film("packs", [&]() { show("Packs"); }, {60, 330, 1000, 1250, 1500});
    QObject::disconnect(watch);
    CHECK(most > 3 && list->waiting() == 0 && list->model()->rowCount() == 11);
    qunsetenv("ATW_SLOW_PACKS");
    rest(900);
    CHECK(!Skeleton::moving());

    // A head nobody can tell us about is not waited for forever.
    qputenv("ATW_FACES_TEST", qgetenv("ATW_PACKS_TEST"));
    FaceStore faces;
    const QString who(32, QLatin1Char('a'));
    CHECK(faces.face(who).isNull() && faces.asking(who));
    CHECK(until([&]() { return !faces.asking(who); }) && faces.face(who).isNull());
}

int main(int argc, char* argv[]) {
    QApplication app(argc, argv);
    QApplication::setApplicationName(QStringLiteral("atw-config"));
    if (const int done = Package::elsewhere(QString::fromLocal8Bit(argv[1])); done >= 0)
        return done;
    MadeUpShop shop;
    qputenv("ATW_PACKS_TEST", shop.address.toUtf8());
    const QString part = QString::fromLocal8Bit(argv[1]);
    Package::make(part == QLatin1String("fetch"));
    MadeUpStore::megabytesPerSecond = 0;
    AtwTheme::installApplicationTheme(app);
    if (part == QLatin1String("packs"))
        packs(shop);
    else if (part == QLatin1String("played"))
        played(shop);
    else if (part == QLatin1String("line"))
        line(shop);
    else if (part == QLatin1String("fast"))
        fast(shop);
    else if (part == QLatin1String("hide"))
        hide();
    else if (part == QLatin1String("crash"))
        crash();
    else if (part == QLatin1String("open"))
        open();
    else if (part == QLatin1String("mods"))
        mods(QString::fromLocal8Bit(argc > 2 ? argv[2] : ""));
    else if (part == QLatin1String("looks"))
        looks(QString::fromLocal8Bit(argc > 2 ? argv[2] : ""));
    else if (part == QLatin1String("fetch"))
        fetch(QString::fromLocal8Bit(argc > 2 ? argv[2] : ""));
    else if (part == QLatin1String("skeleton"))
        skeleton(QString::fromLocal8Bit(argc > 2 ? argv[2] : ""));
    else if (part == QLatin1String("settings"))
        settings(), typedValue();
    else if (part == QLatin1String("dropped"))
        dropped(QString::fromLocal8Bit(argc > 2 ? argv[2] : ""));
    else if (part == QLatin1String("tiles"))
        tiles();
    else if (part == QLatin1String("crown"))
        crown(QString::fromLocal8Bit(argc > 2 ? argv[2] : ""), QString::fromLocal8Bit(argc > 3 ? argv[3] : ""));
    else
        ++failures;
    QTextStream(stdout) << part << ": " << (failures ? QStringLiteral("%1 failed").arg(failures) : QStringLiteral("ok")) << Qt::endl;
    return failures ? 1 : 0;
}
