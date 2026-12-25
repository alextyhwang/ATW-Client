// Standalone test of src/core/shaders. Build with the repository's Qt/zlib toolchain, res.qrc and the sources of atw_core.
//   shaders_test SCRATCH            checks in a new folder under SCRATCH, with a made-up Modrinth list; no internet
#include "../../src/core/shaders/shaderdesk.h"

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QJsonDocument>
#include <QJsonObject>
#include <QTemporaryDir>
#include <QTextStream>

// What 1.8.9 draws with.
#ifdef Q_OS_WIN
static const char* const kClassic = "zink";
#elif defined(Q_OS_MACOS)
static const char* const kClassic = "apple";
#else
static const char* const kClassic = "opengl";
#endif

static const char* const kGl = ShaderFiles::kOpenGl;

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

static QByteArray readAll(const QString& path) { QFile file(path); return file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray("<none>"); }
static void put(const QString& path, const QByteArray& bytes) { QDir().mkpath(QFileInfo(path).path()); QFile file(path); if (file.open(QIODevice::WriteOnly)) file.write(bytes); }

static const QByteArray kProperties =
    "# profile.LOW = NOT_THIS\n"
    "profile.MINIMUM=!AO !SHADOW size=512 !program.composite2\n"
    "profile.LOW=profile.MINIMUM SHADOW \\\n   size=1024\n"
    "profile.MEDIUM = profile.LOW AO distance:192.0\n"
    "profile.HIGH=profile.MEDIUM size=2048\n"
    "screen=<profile> AO\n";

static void profiles() {
    const auto low = ShaderFiles::profile(kProperties, "LOW"), high = ShaderFiles::profile(kProperties, "HIGH");
    CHECK(low == (QMap<QString, QString>{{"AO", "false"}, {"SHADOW", "true"}, {"size", "1024"}}));
    CHECK(high == (QMap<QString, QString>{{"AO", "true"}, {"SHADOW", "true"}, {"size", "2048"}, {"distance", "192.0"}}));
    CHECK(ShaderFiles::profile(kProperties, "NONE").isEmpty());
    CHECK(ShaderFiles::profile("profile.A=profile.B X\nprofile.B=profile.A Y\n", "A").size() == 2);      // a circle ends
}

static void iris(const QString& dir) {
    const ShaderFiles files("1.21.11", dir);
    CHECK(files.active().isEmpty() && files.use(QString()) && !QFile::exists(dir + "/config/iris.properties"));
    CHECK(files.use(QString::fromUtf8("My \xc3\xbc\\pack.zip")) && files.active() == QString::fromUtf8("My \xc3\xbc\\pack.zip"));
    put(dir + "/config/iris.properties", "#kept\r\ncolorSpace=SRGB\r\nenableShaders=true\r\nshaderPack=\r\n");
    CHECK(files.active().isEmpty() && files.use("BSL.zip") && files.active() == "BSL.zip");
    CHECK(readAll(dir + "/config/iris.properties") == "#kept\r\ncolorSpace=SRGB\r\nenableShaders=true\r\nshaderPack=BSL.zip\r\n");
    CHECK(files.use(QString()) && files.active().isEmpty() && readAll(dir + "/config/iris.properties").contains("shaderPack=BSL.zip"));

    QDir().mkpath(dir + "/shaderpacks/Own pack/shaders");
    QDir().mkpath(dir + "/shaderpacks/no pack");
    put(dir + "/shaderpacks/Own pack/shaders/shaders.properties", kProperties);
    put(dir + "/shaderpacks/zzz.ZIP", "x");
    put(dir + "/shaderpacks/Own pack.txt", "AO=true\nMINE=3\n");
    CHECK(files.packs() == (QStringList{"Own pack", "zzz.ZIP"}));
    CHECK(files.profiles("Own pack") == (QStringList{"LOW", "MEDIUM", "HIGH"}) && files.profiles("zzz.ZIP").isEmpty());
    CHECK(files.setProfile("Own pack", "LOW") && readAll(dir + "/shaderpacks/Own pack.txt") == "AO=false\nMINE=3\nSHADOW=true\nsize=1024\n");
    CHECK(!files.setProfile("zzz.ZIP", "LOW") && files.level("Own pack") == -1);
    files.setLevel("Own pack", 1);
    files.say("Why");
    CHECK(files.level("Own pack") == 1 && files.said() == "Why");
}

static void optifine(const QString& dir) {
    const ShaderFiles files("1.8.9", dir);
    put(dir + "/optionsshaders.txt", "#OptiFine\nrenderResMul=2.0\nshaderPack=OFF\n");
    auto size = [&dir]() { return readAll(dir + "/optionsshaders.txt").contains("renderResMul=2.0") ? 2 : 1; };
    put(dir + "/optionsof.txt", "ofFogType:3\nofFastRender:true\nofAaLevel:4\nofAfLevel:1\n");
    CHECK(files.active().isEmpty() && files.renderer() == kClassic);
    CHECK(files.use("BSL.zip") && files.active() == "BSL.zip" && files.use("Other.zip") && size() == 1);
    CHECK(readAll(dir + "/optionsof.txt") == "ofFogType:3\nofFastRender:false\nofAaLevel:0\nofAfLevel:1\n");
    CHECK(files.use(QString()) && files.active().isEmpty() && readAll(dir + "/optionsof.txt") == "ofFogType:3\nofFastRender:true\nofAaLevel:4\nofAfLevel:1\n");
    CHECK(!QFile::exists(dir + "/atw-optifine-before.properties") && size() == 2);
}

static void renderer(const QString& dir) {
    const ShaderFiles files("26.3", dir);
    CHECK(files.renderer() == kGl && ShaderFiles::canChoose("26.2") && !ShaderFiles::canChoose("26.1.2") && !ShaderFiles::canChoose("1.21.11"));
    put(dir + "/options.txt", "fov:0.0\npreferredGraphicsBackend:\"default\"\nlang:en_us\n");
    CHECK(files.renderer() == kGl && files.setRenderer("vulkan") && files.renderer() == "vulkan");
    CHECK(readAll(dir + "/options.txt") == "fov:0.0\nlang:en_us\npreferredGraphicsBackend:\"vulkan\"\n");
    CHECK(files.setRenderer(kGl) && files.renderer() == kGl && readAll(dir + "/options.txt").endsWith("preferredGraphicsBackend:\"opengl\"\n"));
    // A renderer that is a mod draws where the choice is the game's.
    CHECK(files.setRenderer(ShaderFiles::kMetal) && readAll(dir + "/options.txt").endsWith("preferredGraphicsBackend:\"default\"\n"));
}

static void mark(const QString& dir) {
    const ShaderFiles files("1.21.11", dir);
    CHECK(files.use("BSL.zip") && files.beforeStart().isEmpty() && files.active() == "BSL.zip");
    put(ShaderFiles::markFile(dir), "BSL.zip\nBSL\n");
    CHECK(files.beforeStart().contains("BSL.zip") && files.active().isEmpty() && files.said().contains("while it loaded BSL"));
    CHECK(!QFile::exists(ShaderFiles::markFile(dir)) && files.beforeStart().isEmpty());
    // Iris for 26.2 cannot start with Vulkan. Without Iris the choice stays, and so it does on later versions.
    for (const QString& version : {QStringLiteral("26.2"), QStringLiteral("26.3")}) {
        const QString game = dir + "/backend" + version;
        const ShaderFiles its(version, game);
        QDir().mkpath(game + "/mods");
        put(game + "/options.txt", "fov:0.5\npreferredGraphicsBackend:\"vulkan\"\n");
        CHECK(its.beforeStart().isEmpty() && its.renderer() == "vulkan");
        put(game + "/mods/iris-fabric-1.jar", "x");
        const bool old = version == "26.2";
        CHECK(its.beforeStart().isEmpty() != old && its.renderer() == (old ? kGl : "vulkan") && its.said().isEmpty() != old);
        QFile::remove(game + "/mods/iris-fabric-1.jar");
    }
}

static void list() {
    CHECK(ShaderLooks::all().size() >= 4);
    for (const ShaderLook& look : ShaderLooks::all())
        CHECK(!look.line.isEmpty() && look.line.size() < 60 && look.profiles.size() == 3);
    QFile file(":/res/shader-looks.json");
    CHECK(file.open(QIODevice::ReadOnly));
    const QByteArray good = file.readAll();
    QByteArray elsewhere = good, path = good;
    CHECK(ShaderLooks::read(elsewhere.replace("https://cdn.modrinth.com/", "https://example.com/")).isEmpty());
    CHECK(ShaderLooks::read(path.replace("\"name\": \"BSL_", "\"name\": \"../BSL_")).isEmpty());
    CHECK(ShaderLooks::ofFile("something.zip") == nullptr);
}

static void words(const QString& dir) {
    // What the list says about a look depends on the computer.
    GraphicsCard laptop, strong;
    laptop.megabytes = 128;
    strong.megabytes = 12000;
    auto note = [&dir](const GraphicsCard& card, const QString& id) {
        ShaderDesk desk(card);
        desk.open("1.21.11", dir, "opengl", QString(), true);
        for (const ShaderRow& row : desk.rows())
            if (row.key == id)
                return row.note + "|" + desk.status();
        return QString();
    };
    CHECK(note(laptop, "unbound") == "Too heavy here|" && note(strong, "unbound") == "Heavy|" && note(strong, "mellow") == "Light|");
    // A look's own names for Low, Medium and High.
    const ShaderFiles files("1.21.11", dir);
    QDir().mkpath(dir + "/shaderpacks/Mellow v3.5.1.zip/shaders");
    put(dir + "/shaderpacks/Mellow v3.5.1.zip/shaders/shaders.properties", "profile.FAST=!BLOOM\nprofile.FANCY=BLOOM\nprofile.FABULOUS=BLOOM TAA\n");
    CHECK(files.profiles("Mellow v3.5.1.zip") == (QStringList{"FAST", "FANCY", "FABULOUS"}));
    // A heavy look that is slow on Low: the light one is offered.
    ShaderDesk slow(laptop);
    slow.open("1.21.11", dir, "opengl", "BSL_v10.1.10.zip", true);
    slow.measured(30);
    CHECK(slow.offer().action == ShaderOffer::Action::Look && slow.offer().button == "Use Mellow");
}

static void desk(const QString& dir) {
    GraphicsCard small, amd;
    small.megabytes = 2000;
    amd.megabytes = 16000;
    amd.amd = true;
    QDir().mkpath(dir + "/shaderpacks/Mine/shaders");
    put(dir + "/shaderpacks/Mine/shaders/shaders.properties", kProperties);
    ShaderDesk desk(small);
    QStringList loads;
    QObject::connect(&desk, &ShaderDesk::load, [&loads](const QString& pack) { loads << pack; });
    desk.open("1.21.11", dir, "opengl", QString(), true);
    CHECK(desk.rows().first().kind == ShaderRow::Kind::Off && desk.rows().first().active && !desk.hasLevels() && desk.offer().button.isEmpty());
    desk.use("Mine");
    CHECK(loads == QStringList{"Mine"} && desk.hasLevels() && desk.level() == -1 && !QFile::exists(dir + "/shaderpacks/Mine.txt"));     // own packs keep their settings
    desk.measured(30);
    CHECK(desk.offer().action == ShaderOffer::Action::Level && desk.offer().level == 0 && loads.size() == 1);    // asks, changes nothing
    desk.setLevel(2);
    desk.measured(30);
    CHECK(desk.offer().level == 1 && desk.offer().button == "Use Medium");
    desk.setLevel(0);
    desk.measured(30);
    CHECK(desk.offer().action == ShaderOffer::Action::Off && desk.level() == 0);
    CHECK(desk.status().isEmpty());      // the offer says how slow it is
    desk.measured(80);
    CHECK(desk.offer().button.isEmpty() && desk.status() == "80 FPS");
    desk.failed("Mine");
    CHECK(desk.rows().first().active && desk.status().startsWith("Mine does not work here"));
    desk.use("BSL.zip");    // not there
    CHECK(loads.size() == 3);

    ShaderDesk other(amd);
    QStringList renderers;
    QObject::connect(&other, &ShaderDesk::rendererWanted, [&renderers](const QString& name) { renderers << name; });
    other.open("26.4.1", dir + "/v", "vulkan", QString(), true);
#ifndef Q_OS_WIN
    // Iris recommends OpenGL on AMD cards for Windows only. Elsewhere it is offered after trouble.
    CHECK(other.offer().action != ShaderOffer::Action::OpenGl);
    other.failed("BSL");
#endif
    if (ShaderLooks::any("26.4.1", kGl)) {
        CHECK(other.offer().action == ShaderOffer::Action::OpenGl && renderers.isEmpty());
        other.take(ShaderOffer::Action::OpenGl, -1);
        CHECK(renderers == QStringList{"opengl"} && other.offer().text == "Restart the game to use OpenGL." && other.offer().action == ShaderOffer::Action::Vulkan);
    }

    // Beside Metal there is no Iris, so nothing can be loaded; the way to the looks is OpenGL, and from there back.
    ShaderDesk metal(small);
    QStringList wanted;
    QObject::connect(&metal, &ShaderDesk::rendererWanted, [&wanted](const QString& name) { wanted << name; });
    put(dir + "/m/shaderpacks/Mine.zip", "x");
    metal.open("26.4.1", dir + "/m", ShaderFiles::kMetal, QString(), true);
    CHECK(metal.rows().size() == 1 && metal.offer().button == "Use OpenGL");
    metal.take(metal.offer().action, -1);
    CHECK(wanted == QStringList{"opengl"} && metal.offer().button == "Keep Metal");
    // The launcher has no offers, so its list says it.
    metal.open("26.4.1", dir + "/m", ShaderFiles::kMetal, QString(), false);
    CHECK(metal.rows().size() == 2 && metal.rows().last().kind == ShaderRow::Kind::Hint);
    // Without packs, and where no look was seen with OpenGL, a restart would lead to an empty page: one line and no offer.
    for (const bool game : {true, false}) {
        metal.open("no such version", dir + "/empty", ShaderFiles::kMetal, QString(), game);
        CHECK(metal.rows().size() == 2 && metal.rows().last().name == "No shaders for this version on the Mac yet" && metal.offer().action == ShaderOffer::Action::None);
    }
    metal.open("26.4.1", dir + "/empty", ShaderFiles::kMetal, QString(), true);
    CHECK((metal.offer().button == "Use OpenGL") == ShaderLooks::any("26.4.1", kGl));
    // Nothing to choose from: one short line. Packs of the player's own need no heading then.
    ShaderDesk bare(small);
    bare.open("no such version", dir + "/none", "opengl", QString(), true);
    CHECK(bare.rows().size() == 2 && bare.rows().last().name == "No shader packs" && bare.status().isEmpty());
    put(dir + "/none/shaderpacks/Mine.zip", "x");
    bare.open("no such version", dir + "/none", "opengl", QString(), true);
    CHECK(bare.rows().size() == 2 && bare.rows().last().kind == ShaderRow::Kind::Pack);
}

int main(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
    Q_INIT_RESOURCE(res);
    QTemporaryDir scratch((argc > 1 ? QString::fromLocal8Bit(argv[1]) : QDir::tempPath()) + "/shaders-XXXXXX");
    profiles();
    list();
    iris(scratch.path() + "/iris");
    optifine(scratch.path() + "/optifine");
    renderer(scratch.path() + "/renderer");
    mark(scratch.path() + "/mark");
    words(scratch.path() + "/words");
    desk(scratch.path() + "/desk");
    QTextStream(stdout) << (failures ? "FAILED" : "OK") << Qt::endl;
    return failures ? 1 : 0;
}
