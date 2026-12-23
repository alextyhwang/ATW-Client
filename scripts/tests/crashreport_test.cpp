// Standalone test of crash help without its window: src/launch/crashreport.cpp and modjars.cpp, on mods folders made
// up here and on the reports in crash-files, which the mods in crash-mods left behind (cleaned by "Copy report").
//   g++ -std=c++17 -Isrc scripts/tests/crashreport_test.cpp src/launch/crashreport.cpp src/launch/modjars.cpp
//       src/core/mods/gamemods.cpp src/util/jarentry.cpp -lQt6Core -lz
// Run it from the repository's folder.
#include "launch/crashreport.h"
#include "core/mods/gamemods.h"

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QTemporaryDir>
#include <QTextStream>
#include <zlib.h>

using namespace CrashReport;
using GameVersions::Version;

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

const char* const GameVersions::kClassic = "1.8.9";
bool GameVersions::Version::classic() const { return id == QLatin1String(kClassic); }

static QByteArray le(quint32 value, int bytes) {
    QByteArray result;
    for (int i = 0; i < bytes; ++i) result += char(value >> (8 * i));
    return result;
}

using Entries = QVector<QPair<QByteArray, QByteArray>>;

static QByteArray jar(const Entries& entries) {
    QByteArray body, directory;
    for (const auto& [name, data] : entries) {
        const QByteArray common = le(20, 2) + le(0, 2) + le(0, 2) + le(0, 4) + le(quint32(crc32(0, (const Bytef*)data.constData(), uInt(data.size()))), 4)
            + le(quint32(data.size()), 4) + le(quint32(data.size()), 4) + le(quint32(name.size()), 2) + le(0, 2);
        directory += le(0x02014b50, 4) + le(20, 2) + common + le(0, 2) + le(0, 2) + le(0, 2) + le(0, 4) + le(quint32(body.size()), 4) + name;
        body += le(0x04034b50, 4) + common + name + data;
    }
    return body + directory + le(0x06054b50, 4) + le(0, 4) + le(quint32(entries.size()), 2) + le(quint32(entries.size()), 2) + le(quint32(directory.size()), 4) + le(quint32(body.size()), 4) + le(0, 2);
}

static QByteArray mod(const QByteArray& id, const QByteArray& name, const QByteArray& more = {}, const Entries& files = {}) {
    return jar(Entries{{"fabric.mod.json", "{\"id\":\"" + id + "\",\"name\":\"" + name + "\"" + (more.isEmpty() ? "" : "," + more) + "}"}} + files);
}

static Version version() {
    Version v;
    v.id = "1.21.11";
    v.mods = QStringList{"ATW-1.21.11.jar", "ATW-look.jar", "fabric-api-0.140.0+1.21.11.jar"};
    v.speed.append({"sodium", "Sodium", "sodium.jar", "", "", 1, {}});
    v.speed.append({"modernfix", "ModernFix", "modernfix.jar", "", "", 1, {}});
    v.speed.append({"cloth-config", "Cloth Config", "cloth-config.jar", "", "", 1, {}});
    v.speed.append({"iris", "Iris Shaders", "iris.jar", "", "", 1, {"sodium"}});
    return v;
}

struct Folder {
    QTemporaryDir place;
    void put(const QString& name, const QByteArray& data) const { QFile f(place.filePath(name)); f.open(QIODevice::WriteOnly); f.write(data); }
    Folder() {
        put("ATW-1.21.11.jar", mod("atw", "ATW Client", "\"mixins\":[\"atw.mixins.json\"]", {{"com/atw/modern/Atw.class", "x"}}));
        put("fabric-api-0.140.0+1.21.11.jar", mod("fabric-api", "Fabric API", "", {{"net/fabricmc/fabric/api/X.class", "x"}}));
        put("sodium.jar", mod("sodium", "Sodium", "\"mixins\":[\"sodium-common.mixins.json\"]", {{"net/caffeinemc/mods/sodium/client/Render.class", "x"}}));
        put("modernfix.jar", mod("modernfix", "ModernFix", "", {{"org/embeddedt/modernfix/render/UnsafeBufferHelper.class", "x"}}));
        put("cloth-config.jar", mod("cloth-config", "Cloth Config v20", "\"custom\":{\"modmenu\":{\"badges\":[\"library\"]}}", {{"me/shedaniel/clothconfig2/Gui.class", "x"}}));
        put("iris.jar", mod("iris", "Iris", "\"depends\":{\"sodium\":\"*\"}", {{"net/irisshaders/iris/Iris.class", "x"}}));
        put("atw-speed.json", R"({"sodium":{"file":"sodium.jar"},"modernfix":{"file":"modernfix.jar"},"cloth-config":{"file":"cloth-config.jar"},"iris":{"file":"iris.jar"}})");
        const QByteArray inner = mod("lib-inside", "Library Inside", "\"mixins\":[{\"config\":\"inside.mixins.json\"}]", {{"some/library/Code.class", "x"}});
        put("lomka-1.0.jar", mod("lomka", "Lomka", "\"mixins\":[\"lomka.mixins.json\"],\"jars\":[{\"file\":\"META-INF/jars/in.jar\"}]",
                                 {{"dev/lomka/Main.class", "x"}, {"dev/lomka/Main$Part.class", "x"}, {"com/llamalad7/mixinextras/Shared.class", "x"}, {"META-INF/jars/in.jar", inner}}));
        put("extra.jar", mod("extra", "Lomka Extra", "\"depends\":{\"lomka\":\">=1\"},\"description\":\"two\nlines\"", {{"dev/extra/Main.class", QByteArray("\xCA\xFE\xBA\xBE\0\0\0\x8F\0\0", 10)}}));
        put("rentities.jar", mod("rentities", "Rentities", "\"depends\":{\"sodium\":\"0.8.6\"}"));
    }
};

static Cause find(const Evidence& evidence, const ModJars& jars) { return CrashReport::find(evidence, jars, "1.21.11", 3072); }

static Evidence report(const QString& trace, const QString& description = "Initializing game") {
    Evidence e;
    e.report = "---- Minecraft Crash Report ----\n// Ouch. That hurt :(\n\nTime: 2026-12-22 22:00:02\nDescription: " + description + "\n\n" + trace
        + "\n\n\nA detailed walkthrough of the error, its code path and all known details is as follows:\n---\n\n-- Head --\nThread: Render thread\n\tat dev.extra.Main.x(Main.java:1)\n\n-- System Details --\n\tFabric Mods:\n\t\textra: Lomka Extra 1.0\n";
    return e;
}

static QString nameOf(const Cause& cause, const ModJars& jars) { return cause.mod < 0 ? QString() : jars.all()[cause.mod].id; }

static void theJars(const ModJars& jars) {
    CHECK(jars.all().size() == 9 && jars.others());
    CHECK(jars.byId("lomka") == jars.byFile("LOMKA-1.0.JAR") && jars.byId("lomka") >= 0);
    CHECK(jars.byId("lib-inside") == jars.byId("lomka") && jars.byMixins("inside.mixins.json") == jars.byId("lomka"));
    CHECK(jars.byClass("dev.lomka.Main") == jars.byId("lomka") && jars.byClass("dev/lomka/Main$Part$9") == jars.byId("lomka"));
    CHECK(jars.byClass("dev.lomka.Main$$Lambda/0x01") == jars.byId("lomka") && jars.byClass("dev.lomka.Made") == jars.byId("lomka"));
    CHECK(jars.byClass("some.library.Code") == -1 && jars.byClass("some.library.Code", true) == jars.byId("lomka"));
    CHECK(jars.byClass("com.llamalad7.mixinextras.Shared") == -1 && jars.byClass("net.minecraft.class_310") == -1 && jars.byClass("dev.lomkaother.X") == -1);
    CHECK(jars.needing(jars.byId("lomka")) == QVector<int>{jars.byId("extra")});
    CHECK(jars.needing(jars.byId("sodium")) == QVector<int>{jars.byId("rentities")});    // Iris is ours: the start holds it back
    const ModJars::Mod &atw = jars.all()[jars.byId("atw")], &sodium = jars.all()[jars.byId("sodium")], &cloth = jars.all()[jars.byId("cloth-config")];
    CHECK(atw.ours && !atw.speed && !sodium.ours && sodium.speed && cloth.library && !sodium.library);
    CHECK(jars.all()[jars.byId("extra")].name == "Lomka Extra");
}

static void theDecision() {
    const QDateTime now = QDateTime::currentDateTime();
    auto is = [&](quint32 code, const Evidence& e = {}, bool quit = false, bool shutdown = false) {
        return crashed({code, 1, quit, shutdown, now.addSecs(-60), now}, e);
    };
    Evidence stray, main, fatal, fabric;
    stray.output = "[12:00:00] [Render thread/WARN]: something\njava.io.IOException: no\n\tat a.B.c(B.java:1)\n";
    main.errors = "Exception in thread \"main\" java.lang.Error: x\n\tat a.B.c(B.java:1)\n";
    fatal.fatal = "# A fatal error";
    fabric.fabric = "Some of your mods are incompatible";
    CHECK(!is(0, report("java.lang.Error: x")) && is(0, fatal));
    CHECK(!is(0) && !is(0, stray) && !is(1) && !is(1, stray));      // closed, and ended in the Task Manager
    CHECK(!is(0x40010004) && !is(0xC000013A) && !is(0xCFFFFFFF));
    CHECK(!is(0xFFFFFFFF) && !is(0xFFFFFFFF, stray));               // and by PowerShell
    CHECK(is(0xC0000005) && is(3) && is(1, main) && is(1, fatal) && is(1, fabric) && is(0xFFFFFFFF, main));
    for (const Evidence& e : {main, fatal, fabric, report("java.lang.Error: x")})
        CHECK(!is(0xFFFFFFFF, e, true) && !is(0xFFFFFFFF, e, false, true));     // the player quit, or Windows closes
    CHECK(is(0xFFFFFFFF, report("java.lang.Error: x")) && !is(0xFFFFFFFF, report("java.lang.Error: Watchdog", "Client shutdown")));
}

static void theFabricMessage(const ModJars& jars) {
    auto of = [&](const QString& details) {
        Evidence e;
        e.fabric = "Some of your mods are incompatible with the game or each other!\nA potential solution has been determined, this may resolve your problem:\n\t - Do something.\nMore details:\n" + details;
        return find(e, jars);
    };
    Cause c = of("\t - Mod 'Rentities' (rentities) 0.1.0-alpha requires version 0.8.6 of mod 'Sodium' (sodium), but only the wrong version is present: 0.8.15+mc1.21.11!");
    CHECK(c.kind == Kind::NeedsMod && nameOf(c, jars) == "rentities" && c.off == QStringList{"rentities.jar"} && c.sentence.contains("another version of Sodium"));
    c = of("\t - Mod 'Lomka Extra' (extra) 1.0 requires any version of architectury, which is missing!");
    CHECK(c.kind == Kind::NeedsMod && nameOf(c, jars) == "extra" && c.sentence == "It was probably Lomka Extra. It needs the mod architectury, which is not there.");
    c = of("\t - Mod 'Lomka' (lomka) 1.0 requires version 1.20.1 of 'Minecraft' (minecraft), but only the wrong version is present: 1.21.11!");
    CHECK(c.kind == Kind::OtherVersion && c.off == QStringList({"lomka-1.0.jar", "extra.jar"}) && c.advice.contains("Lomka Extra needs it and stays off too."));
    c = of("\t - Mod 'Lomka' (lomka) 1.0 requires version 25 or later of 'OpenJDK 64-Bit Server VM' (java), but only the wrong version is present: 21!");
    CHECK(c.kind == Kind::OtherVersion && c.sentence.contains("another Java"));
    c = of("\t - Mod 'Sodium' (sodium) 0.8 is incompatible with any version of mod 'Lomka' (lomka), but a matching version is present: 1.0!");
    CHECK(c.kind == Kind::Conflict && c.sentence == "It was probably Lomka. It does not work together with Sodium." && c.off == QStringList({"lomka-1.0.jar", "extra.jar"}));
    c = of("\t - Mod 'ATW Client' (atw) 0.1.0 is incompatible with any version of mod 'Lomka Extra' (extra), yet a conflicting version is present: 1.0!");
    CHECK(c.kind == Kind::Conflict && nameOf(c, jars) == "extra");
    c = of("\t - Mod 'Lomka' (lomka) 1.0 breaks any version of mod 'Lomka Extra' (extra), yet a conflicting version is present: 1.0!");
    CHECK(nameOf(c, jars) == "lomka" && c.sentence.contains("together with Lomka Extra"));
    c = of("\t - Mod 'ATW Client' (atw) 0.1.0 requires any version of atw-look, which is missing!");
    CHECK(c.kind == Kind::Ours && c.off.isEmpty() && !c.onlyOurs);
    c = of("\t - Mod 'Cloth Config v20' (cloth-config) 21 requires any version of architectury, which is missing!");
    CHECK(c.off.isEmpty() && c.onlyOurs);       // a library is not offered alone
    c = of("something Fabric never said before");
    CHECK(c.kind == Kind::Conflict && c.onlyOurs && c.mod < 0);
}

static void theReport(const ModJars& jars) {
    // A mixin that does not fit: the mod is only in the last cause.
    Cause c = find(report("com.moonsworth.lunar.ichor.util.FatalIchorError: [Genesis] Failed to transform com.mojang.X\n\tat com.moonsworth.lunar.a.b(Unknown Source)\n"
                          "Caused by: org.spongepowered.asm.mixin.injection.throwables.InjectionError: Critical injection failure: Callback method lomka$x(I)V in lomka.mixins.json:render.GlM from mod lomka failed injection check\n"
                          "\tat Genesis//org.spongepowered.asm.mixin.X.y(Unknown Source)\n\t... 9 more"), jars);
    CHECK(c.kind == Kind::OtherVersion && nameOf(c, jars) == "lomka" && c.off.size() == 2);
    // A class of one mod that failed inside another one's start.
    c = find(report("java.lang.NoClassDefFoundError: Could not initialize class net.minecraft.class_11631\n\tat Genesis//net.minecraft.class_11633.method_72779(SourceFile:82)\n"
                    "Caused by: java.lang.ExceptionInInitializerError: Exception java.lang.NoClassDefFoundError: Could not initialize class dev.extra.Main [in thread \"Render thread\"]\n"
                    "\tat Genesis//net.minecraft.class_11631.<clinit>(SourceFile:80)\n\tat Genesis//dev.lomka.Main.onInitializeClient(BBE.java:39)\n\t... 9 more"), jars);
    CHECK(nameOf(c, jars) == "extra");
    // Fabric names the mod of an entry point.
    c = find(report("java.lang.RuntimeException: Could not execute entrypoint stage 'client' due to errors, provided by 'lomka' at 'dev.lomka.Main'!\n\tat net.fabricmc.loader.impl.X.y(X.java:1)\n"
                    "Caused by: java.lang.IllegalStateException: no\n\tat Genesis//dev.lomka.Main.x(Main.java:4)"), jars);
    CHECK(c.kind == Kind::Mod && nameOf(c, jars) == "lomka" && c.sentence == "It was probably Lomka.");
    // Its method inside the game's class, in both forms.
    for (const char* method : {"handler$bhe000$lomka$broken", "handler_lomka$broken", "lomka$broken"}) {
        c = find(report(QStringLiteral("java.lang.IllegalStateException: no\n\tat Genesis//net.minecraft.class_310.%1(SourceFile:900)\n\tat Genesis//net.minecraft.class_310.method_1574(SourceFile)").arg(method)), jars);
        CHECK(nameOf(c, jars) == "lomka");
    }
    // Lunar's own work in the game is not a mod; neither is what follows below the exception.
    c = find(report("java.lang.NullPointerException: no\n\tat Genesis//net.minecraft.class_310.handler$bhe000$lunar$rotate(SourceFile:1)\n\tat com.moonsworth.lunar.a.b(Unknown Source)"), jars);
    CHECK(c.kind == Kind::Unknown && c.onlyOurs && c.off.isEmpty() && c.mod < 0 && c.sentence == "We don't know why.");
    // Ours is only named when nothing else fits.
    c = find(report("java.lang.Error: no\n\tat Genesis//com.atw.modern.Atw.tick(Atw.java:1)\n\tat Genesis//dev.lomka.Main.tick(Main.java:1)"), jars);
    CHECK(nameOf(c, jars) == "lomka");
    c = find(report("java.lang.Error: no\n\tat Genesis//com.atw.modern.Atw.tick(Atw.java:1)"), jars);
    CHECK(c.kind == Kind::Ours && c.off.isEmpty());
    c = find(report("java.lang.Error: no\n\tat Genesis//me.shedaniel.clothconfig2.Gui.x(Gui.java:1)"), jars);
    CHECK(nameOf(c, jars) == "cloth-config" && c.off.isEmpty() && c.onlyOurs);
    c = find(report("java.lang.Error: no\n\tat Genesis//net.caffeinemc.mods.sodium.client.Render.x(Render.java:1)"), jars);
    CHECK(c.off == QStringList({"sodium.jar", "rentities.jar"}));

    CHECK(find(report("java.lang.OutOfMemoryError: Java heap space\n\tat Genesis//dev.lomka.Main.x(Main.java:1)"), jars).kind == Kind::Memory);
    CHECK(find(report("java.lang.OutOfMemoryError: unable to create native thread: possibly out of memory\n\tat a.B.c(B.java:1)"), jars).kind == Kind::PcMemory);
    CHECK(find(report("java.lang.IllegalStateException: GLFW error 65542: WGL: The driver does not appear to support OpenGL\n\tat a.B.c(B.java:1)"), jars).kind == Kind::Graphics);
    c = find(report("java.lang.UnsupportedClassVersionError: dev/lomka/Main has been compiled by a more recent version of the Java Runtime (class file version 69.0)\n\tat a.B.c(B.java:1)"), jars);
    CHECK(c.kind == Kind::OtherVersion && c.sentence.contains("newer Java"));
    c = find(report("java.lang.Error: no\n\tat a.B.c(B.java:1)\nCaused by: java.lang.IllegalArgumentException: Unsupported class file version 143.0\n\tat org.objectweb.asm.ClassReader.<init>(Unknown Source)"), jars);
    CHECK(c.kind == Kind::OtherVersion && nameOf(c, jars) == "extra");
    c = find(report("java.lang.NoSuchMethodError: 'void net.minecraft.class_310.method_1()'\n\tat Genesis//dev.lomka.Main.x(Main.java:1)"), jars);
    CHECK(c.kind == Kind::OtherVersion && c.sentence.contains("does not seem to fit"));
    c = find(report("java.util.zip.ZipException: zip END header not found\n\tat a.B.c(B.java:1)\nCaused by: java.lang.RuntimeException: Error reading C:\\x\\mods\\lomka-1.0.jar"), jars);
    CHECK(c.kind == Kind::Damaged && nameOf(c, jars) == "lomka");

    Evidence marked = report("java.lang.Error: no\n\tat Genesis//net.irisshaders.iris.Iris.x(Iris.java:1)");
    marked.shaderMarked = true;
    marked.shader = "BSL";
    c = find(marked, jars);
    CHECK(c.kind == Kind::Shader && c.sentence == "The shader look BSL probably stopped the game. Shaders are off now." && c.off.isEmpty());
    marked.report.replace("net.irisshaders.iris.Iris", "dev.lomka.Main");
    CHECK(nameOf(find(marked, jars), jars) == "lomka");     // another mod was it
}

static void javasOwnFile(const ModJars& jars) {
    auto of = [&](const QString& native, const QString& java = {}) {
        Evidence e;
        e.fatal = "#\n# A fatal error has been detected by the Java Runtime Environment:\n#\n#  EXCEPTION_ACCESS_VIOLATION (0xc0000005) at pc=0x1, pid=2, tid=3\n#\n# Problematic frame:\n# C  [" + native
            + "+0x3c3bd]\n#\n\nNative frames: (J=compiled Java code, j=interpreted, Vv=VM code, C=native code)\nC  [" + native + "+0x3c3bd]\nC  [lwjgl.dll+0x34538]\n\nJava frames: (J=compiled Java code, j=interpreted, Vv=VM code)\n" + java + "\n\nsiginfo: x\n";
        return find(e, jars);
    };
    const QString modernfix = "J 28530  org.lwjgl.system.libc.LibCStdlib.nfree(J)V (0 bytes) @ 0x1 [0x2+0x3]\nj  org.embeddedt.modernfix.render.UnsafeBufferHelper.free(Ljava/nio/ByteBuffer;)V+36\nj  net.minecraft.class_287.finalize()V+38";
    Cause c = of("ntdll.dll", modernfix);
    CHECK(c.kind == Kind::Mod && nameOf(c, jars) == "modernfix" && c.off == QStringList{"modernfix.jar"});
    CHECK(of("nvoglv64.dll", modernfix).kind == Kind::Graphics && of("atio6axx.dll").kind == Kind::Graphics && of("libgallium_wgl.dll").kind == Kind::Graphics);
    CHECK(of("graphics-hook64.dll", modernfix).kind == Kind::Capture);
    CHECK(of("jemalloc.dll", "J 49990 c1 net.minecraft.class_757.mixinextras$bridge$method_22710$333([Ljava/lang/Object;)V (101 bytes) @ 0x1 [0x2+0x3]").kind == Kind::Unknown);
    Evidence e;
    e.fatal = "#\n# There is insufficient memory for the Java Runtime Environment to continue.\n# Native memory allocation (mmap) failed to map 65536 bytes.\n";
    CHECK(find(e, jars).kind == Kind::PcMemory);
}

// The note of the Shaders page, and a report that is too old to count.
static void theFiles() {
    const QTemporaryDir game;
    auto put = [&game](const QString& name, const QByteArray& text, const QDateTime& when = QDateTime::currentDateTime()) {
        QDir(game.path()).mkpath("crash-reports");
        QFile file(game.filePath(name));
        file.open(QIODevice::WriteOnly);
        file.write(text);
        file.flush();
        file.setFileTime(when, QFileDevice::FileModificationTime);
    };
    const QDateTime now = QDateTime::currentDateTime();
    auto read = [&] { return collect({0xFFFFFFFF, 7, false, false, now.addSecs(-3600), now}, {game.path(), game.path(), game.filePath("main.log"), game.filePath("renderer.log")}); };
    CHECK(!read().shaderMarked && read().report.isEmpty());
    put(kShaderMarker, "ComplementaryUnbound_r5.5.zip\nComplementary Unbound\n");
    CHECK(read().shaderMarked && read().shader == "Complementary Unbound");
    put(kShaderMarker, "BSL_v10.zip\n");
    CHECK(read().shader == "BSL_v10.zip");
    put(kShaderMarker, "");
    CHECK(read().shaderMarked && read().shader.isEmpty());
    put(kShaderMarker, "BSL.zip\nBSL\n", now.addSecs(-7200));     // of an earlier start
    CHECK(!read().shaderMarked);
    put("crash-reports/crash-1-client.txt", "old", now.addSecs(-600));
    CHECK(read().report.isEmpty());
    put("crash-reports/crash-2-client.txt", "new", now.addSecs(-3));
    CHECK(read().report == "new");
}

static void theLog(const ModJars& jars) {
    auto of = [&](const QString& log) { Evidence e; e.output = log; return find(e, jars); };
    CHECK(of("Error occurred during initialization of VM\nCould not reserve enough space for 9437184KB object heap\n").kind == Kind::PcMemory);
    CHECK(of("Unrecognized VM option 'UseMagic'\nError: Could not create the Java Virtual Machine.\n").kind == Kind::Arguments);
    CHECK(of("[1] [main/INFO] fine\n").kind == Kind::Unknown);
    // How Lunar words a start that failed, after an exception that nobody minds.
    CHECK(nameOf(of("java.io.IOException: no\n\tat dev.extra.Main.x(Main.java:1)\nAn error occurred while launching Lunar Client.\njava.lang.IllegalStateException: Failed to boot Minecraft\n\tat com.moonsworth.lunar.a.b(Unknown Source)\n"
                    "Caused by: org.spongepowered.asm.mixin.injection.throwables.InvalidInjectionException: Critical injection failure in lomka.mixins.json:X from mod lomka\n\tat a.B.c(B.java:2)\nSending event: 1 (java.lang.IllegalStateException: Failed to boot Minecraft)\n"), jars) == "lomka");
    CHECK(nameOf(of("[1] fine\nException in thread \"main\" java.lang.RuntimeException: no\n\tat dev.lomka.Main.x(Main.java:1)\n\tat a.B.c(B.java:2)\n[2] over\n"), jars) == "lomka");
}

// What crash-mods left behind, in the form of "Copy report" with a line on top: "expect KIND MOD".
static void realOnes() {
    const QMap<QString, Kind> kinds{{"Mod", Kind::Mod}, {"NeedsMod", Kind::NeedsMod}, {"OtherVersion", Kind::OtherVersion}, {"Memory", Kind::Memory}, {"Damaged", Kind::Damaged}, {"Unknown", Kind::Unknown}, {"Ours", Kind::Ours}};
    const QVector<QPair<QString, QByteArray>> mods{
        {"start", R"("x":1)"}, {"mixin", R"("mixins":["atw-crash-mixin.mixins.json"])"}, {"misfit", R"("mixins":["atw-crash-misfit.mixins.json"])"}, {"library", R"("x":1)"}, {"version", R"("x":1)"},
        {"java", R"("x":1)"}, {"world", R"("mixins":["atw-crash-world.mixins.json"])"}, {"memory", R"("mixins":["atw-crash-memory.mixins.json"])"}, {"stop", R"("x":1)"}};
    const QMap<QString, QByteArray> packages{{"mixin", "mixins"}, {"java", "newer"}};
    const QFileInfoList files = QDir("scripts/tests/crash-files").entryInfoList({"*.txt"}, QDir::Files, QDir::Name);
    CHECK(!files.isEmpty());
    for (const QFileInfo& info : files) {
        QFile file(info.filePath());
        file.open(QIODevice::ReadOnly);
        const QString text = QString::fromUtf8(file.readAll()).remove('\r');
        const QStringList expect = text.section('\n', 0, 0).split(' ');
        auto part = [&text](const QString& title) {
            const QString mark = "==== " + title + " ====\n";
            return text.contains(mark) ? text.section(mark, 1).section("\n==== ", 0, 0) : QString();
        };
        const Evidence e{part("Fabric"), part("Crash report"), part("Java"), part("End of the log"), part("Errors"), false, {}};
        Version v = version();
        v.id = info.completeBaseName().section('-', 0, 0);
        QTemporaryDir folder;
        for (const auto& [name, more] : mods) {
            QFile out(folder.filePath("crash-" + name + ".jar"));
            out.open(QIODevice::WriteOnly);
            const QByteArray package = packages.value(name, name.toLatin1());
            out.write(mod("atw-crash-" + name.toLatin1(), "Crash Test " + name.toLatin1(), more, {{"atwcrash/" + package + "/Any.class", "x"}}));
        }
        QFile half(folder.filePath("crash-damaged.jar"));
        half.open(QIODevice::WriteOnly);
        half.write("PK\3\4 and no end");
        half.close();
        const ModJars jars(v, folder.path());
        const quint32 code = text.section("(0x", 1).section(')', 0, 0).toUInt(nullptr, 16);
        const QDateTime now = QDateTime::currentDateTime();
        const Cause cause = CrashReport::find(e, jars, v.id, 3072);
        const bool right = expect.size() == 3 && kinds.contains(expect[1]) && kinds[expect[1]] == cause.kind && nameOf(cause, jars) == (expect[2] == "-" ? QString() : expect[2])
            && crashed({code, 1, false, false, now, now}, e);
        if (!right) {
            ++failures;
            QTextStream(stdout) << "FAIL " << info.fileName() << ": " << cause.sentence << " (kind " << int(cause.kind) << ", code " << code << ")" << Qt::endl;
        }
    }
    QTextStream(stdout) << files.size() << " real reports" << Qt::endl;
}

int main(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
    const Folder folder;
    const ModJars jars(version(), folder.place.path());
    theJars(jars);
    theDecision();
    theFabricMessage(jars);
    theReport(jars);
    javasOwnFile(jars);
    theLog(jars);
    theFiles();
    realOnes();
    QTextStream(stdout) << (failures ? "FAILED" : "ok") << Qt::endl;
    return failures;
}
