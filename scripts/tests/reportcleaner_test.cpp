// Standalone test of what may leave the PC in a crash report: src/launch/reportcleaner.cpp. Every secret here is made up.
//   g++ -std=c++17 -Isrc scripts/tests/reportcleaner_test.cpp src/launch/reportcleaner.cpp -lQt6Network -lQt6Core
#include "launch/reportcleaner.h"
#include "util/fs.h"

#include <QCoreApplication>
#include <QTextStream>

static int failures = 0;
#define CHECK(condition) \
    do { if (!(condition)) { ++failures; QTextStream(stdout) << "FAIL line " << __LINE__ << ": " #condition << Qt::endl; } } while (0)

QString FS::getPackageRoot() { return QStringLiteral("D:/Games of Jörg/ATW-Portable"); }

static ReportCleaner::Known known() {
    ReportCleaner::Known k;
    k.names << "PixelJoerg" << QStringLiteral("Jörg Müller") << "GAMING-TOWER7" << "user";
    k.ids << "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0";
    k.hosts << "play.secret-friends.example";
    k.homes << QStringLiteral("C:/Users/Jörg Müller");
    k.package = FS::getPackageRoot();
    return k;
}

static QString clean(const QString& text) { return ReportCleaner::clean(text, known()); }

// Gone in every spelling, and something else is still there.
static void gone(int line, const QString& text, const QStringList& secrets, const QStringList& kept = {}) {
    const QString now = clean(text);
    for (const QString& secret : secrets)
        if (now.contains(secret, Qt::CaseInsensitive)) {
            ++failures;
            QTextStream(stdout) << "FAIL line " << line << ": \"" << secret << "\" is still in: " << now << Qt::endl;
        }
    for (const QString& word : kept)
        if (!now.contains(word)) {
            ++failures;
            QTextStream(stdout) << "FAIL line " << line << ": \"" << word << "\" is lost in: " << now << Qt::endl;
        }
}
#define GONE(...) gone(__LINE__, __VA_ARGS__)

static void same(int line, const QString& text) {
    if (const QString now = clean(text); now != text) {
        ++failures;
        QTextStream(stdout) << "FAIL line " << line << ": changed " << text << "\n  to " << now << Qt::endl;
    }
}
#define SAME(text) same(__LINE__, QStringLiteral(text))

int main(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
    const QString token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.dozjgNryP4J3jVmNHl0w5N_XgL0n3I9PlFUP0THsR8U";

    // Tokens and session ids
    GONE("(Session ID is token:" + token + ":0f1e2d3c4b5a69788796a5b4c3d2e1f0)", {"eyJ", "dozjg", "0f1e2d3c"}, {"Session ID is"});
    GONE("[main/INFO] Session ID is abcDEF123", {"abcDEF123"});
    GONE("--accessToken " + token + " --version 1.21.11", {"eyJ", "dozjg"}, {"--version 1.21.11"});
    GONE("args: [--accessToken, 0123secret456, --assetIndex, 29]", {"0123secret456"}, {"--assetIndex, 29"});
    GONE("{\"accessToken\":\"plain-Secret_1\",\"refreshToken\": \"M.C5_BAY.0.U.-Cq1\"}", {"plain-Secret", "M.C5", "Cq1"});
    GONE("Authorization: Bearer abc.def-ghi_jkl", {"abc.def"});
    GONE("GET /profile?access_token=qwertz12345&x=1", {"qwertz12345"});
    GONE("password = hunter2", {"hunter2"});
    GONE("xuid=2535412345678901", {"2535412345678901"});
    GONE("key Ab3dEf6hIj9kLmNoPqRsTuVwXyZ0123456789AbCdEfGhIjKlMnOpQr end", {"Ab3dEf6hIj9k"}, {"end"});

    // Names and ids
    GONE("Setting user: PixelJoerg", {"PixelJoerg"}, {"Setting user"});
    GONE("Setting user: SomebodyElse_9", {"SomebodyElse_9"});
    GONE("pixeljoerg joined the game", {"pixeljoerg"});
    GONE("OtherFriend[/192.168.1.23:51234] logged in with entity id 42", {"OtherFriend", "192.168.1.23", "51234"});
    GONE("All players: 1 total; [LocalPlayer['Player_77'/12, l='ClientLevel', x=1.50, y=64.00, z=2.00]]", {"Player_77"}, {"LocalPlayer", "ClientLevel"});
    GONE("All players: 1 total; [class_746['Player_77'/12, l='ClientLevel']]", {"Player_77"}, {"class_746"});
    GONE("[Render thread/INFO]: [CHAT] <OtherFriend> meet me at my house in Springfield", {"OtherFriend", "Springfield"}, {"[CHAT]"});
    GONE("UUID of player Someone is 0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0", {"0f1e2d3c"});
    GONE("id 11111111-2222-3333-4444-555555555555 and 0f1e2d3c4b5a69788796a5b4c3d2e1f0", {"11111111-2222", "0f1e2d3c4b5a"});
    GONE("Host GAMING-TOWER7 is up", {"GAMING-TOWER7"}, {"Host", "is up"});

    // Folders, also with the other slash, doubled ones, a short name, another encoding and as an address
    GONE(QStringLiteral("at C:\\Users\\Jörg Müller\\Desktop\\x.txt"), {"Jörg", "Müller"}, {"x.txt"});
    GONE(QStringLiteral("C:/Users/Jörg Müller/AppData and \"C:\\\\Users\\\\Jörg Müller\\\\y\""), {"Jörg", "Müller"}, {"AppData"});
    GONE(QStringLiteral("file:///C:/Users/J%C3%B6rg%20M%C3%BCller/mods/a.jar"), {"J%C3%B6rg", "M%C3%BCller"}, {"a.jar"});
    GONE(QString::fromLatin1(QStringLiteral("C:\\Users\\Jörg Müller\\z").toUtf8()), {QString::fromLatin1(QStringLiteral("Müller").toUtf8())});
    GONE("C:\\Users\\JRGMLL~1\\AppData\\Local\\Temp", {"JRGMLL"}, {"AppData"});
    GONE("D:\\Users\\somebody.else\\Documents\\mod.jar", {"somebody"}, {"mod.jar"});
    GONE("/home/linuxfan/.minecraft /Users/macfan/Library", {"linuxfan", "macfan"}, {".minecraft", "Library"});
    GONE(QStringLiteral("D:\\Games of Jörg\\ATW-Portable\\data\\games\\1.21.11\\mods\\x.jar"), {"Jörg", "Games of"}, {"<ATW>", "1.21.11", "x.jar"});

    // Mail and servers
    GONE("Contact joerg.mueller+mc@mail.example.org please", {"joerg", "example.org"}, {"please"});
    GONE("Connecting to play.secret-friends.example, 25565", {"secret-friends", "25565"}, {"Connecting to"});
    GONE("Connecting to mc.hidden-place.net., 25599", {"hidden-place", "25599"});
    GONE("Couldn't connect to server\njava.net.ConnectException: Connection refused: mc.hidden-place.net/203.0.113.77:25565", {"hidden-place", "203.0.113.77", "25565"}, {"ConnectException"});
    GONE("Ping 203.0.113.77 and 10.0.0.12:25566", {"203.0.113.77", "10.0.0.12", "25566"});
    GONE("from [2001:db8::8a2e:370:7334]:25565 and fe80::1ff:fe23:4567:890a%eth2", {"2001:db8", "7334", "fe80", "890a"});
    GONE("io.netty.channel.AbstractChannel$AnnotatedConnectException: no.further: smp.friends-only.gg:25570", {"friends-only"}, {"AnnotatedConnectException"});
    GONE("server list: survival.my-own.world", {"my-own"});

    // Java's command line, the environment, in the three forms
    GONE("\tJVM Flags: 9 total; -Duser.home=C:\\Users\\x -Dsecret=1 -Xmx3072m\n\tFabric Mods: 5", {"-Dsecret", "Xmx"}, {"JVM Flags", "Fabric Mods: 5"});
    GONE("VM Arguments:\njvm_args: -Dsecret=1\njava_command: net.Main --accessToken abc --username Foo\nLauncher Type: generic\n\nLogging:\nkept", {"-Dsecret", "abc", "Foo"}, {"kept"});
    GONE("Command Line: -Dsecret=1 net.Main --username Foo", {"-Dsecret", "Foo"});
    GONE("Environment Variables:\nPATH=C:\\secret\\bin\nUSERNAME=Foo\nLANG=x\n\nafter", {"secret", "Foo", "LANG"}, {"after"});
    GONE("Launching with --username Foo --uuid 123abc --server play.x.net --width 900", {"Foo", "123abc", "play.x"}, {"--width 900"});

    // What helps to find the mistake has to stay
    SAME("java.lang.NoSuchMethodError: 'void net.minecraft.class_310.method_1514()'");
    SAME("\tat Genesis//net.minecraft.class_310.<init>(SourceFile:478)");
    SAME("\tat java.base@21.0.13.1/java.lang.reflect.Method.invoke(Unknown Source)");
    SAME("\tat io.netty.channel.nio.NioEventLoop.run(NioEventLoop.java:562) ~[netty-transport-4.1.118.jar:4.1.118.Final]");
    SAME("\tat knot//me.jellysquid.mods.sodium.client.SodiumClientMod.onInitializeClient(SodiumClientMod.java:30)");
    SAME("j  org.lwjgl.system.MemoryUtil.memPutInt(JI)V+12");
    SAME("C  [nvoglv64.dll+0x15f8f]");
    SAME("#  EXCEPTION_ACCESS_VIOLATION (0xc0000005) at pc=0x00007ffd2f165f8f, pid=51948, tid=53740");
    SAME("[15:00:54] [WARN] [FabricLoader/Resolution]: Mod resolution failed");
    SAME(" - Mod 'Nvidium' (nvidium) 0.4.3-beta13-1.21.11 requires version 0.8.11 of mod 'Sodium' (sodium), but only the wrong version is present: 0.8.15+mc1.21.11!");
    SAME("Critical injection failure: Callback method lomka$x in lomka.mixins.json:render.GlM from mod lomka");
    SAME("sodium-fabric-0.8.15+mc1.21.11.jar iris-mc1.16.5-1.4.5.jar");
    SAME("Graphics card #0 versionInfo: 32.0.15.9649");
    SAME("Time: 2026-12-22 15:28:17");
    SAME("\t\tzip.dll:Zulu Platform x64 Architecture:21.0.13.1:Azul Systems Inc.");
    CHECK(clean(QStringLiteral("a\x01") + QChar(0) + "b\tc") == "ab\tc");
    SAME("GL version 4.6.0 NVIDIA 596.49, Backend library: LWJGL version 3.4.3-snapshot");
    SAME("Could not execute entrypoint stage 'client' due to errors, provided by 'atw-crash-start' at 'atwcrash.start.Start'!");
    SAME("sun.misc.Unsafe com.mojang.blaze3d.systems.RenderSystem net.fabricmc.loader.impl.FormattedException");
    CHECK(clean(clean("Setting user: PixelJoerg at C:\\Users\\Bob\\x")) == clean("Setting user: PixelJoerg at C:\\Users\\Bob\\x"));

    QTextStream(stdout) << (failures ? "FAILED" : "ok") << Qt::endl;
    return failures;
}
