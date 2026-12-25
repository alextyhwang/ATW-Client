"""Our calls in Lunar's boot code and the class cache behind them (modern/start), on made-up classes.

Needs a JDK 17 or newer (javac on PATH or JAVA_HOME) and ASM: a folder with asm-*.jar and asm-tree-*.jar in ASM_JARS.
"""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).parents[2]
START = ROOT / "modern/start"

# Only what Patch looks at: the words, the calls and the order of the arguments.
SHAPES = {
    "com/moonsworth/lunar/genesis/Deferred": """
        import java.nio.file.*; import java.util.function.Supplier;
        final class Deferred {
            private boolean read() { return true; }
            static void run(Object pipeline, ClassLoader game, Path folder, Path names, Supplier<Boolean> verdict, boolean flag) {
                if (flag && Files.exists(folder.resolve("not-cacheable"))) return;
                Deferred cache = new Deferred();
                if (Files.exists(folder.resolve("bake.zip")) && cache.read()) System.out.println("used"); else System.out.println("recorded");
            }
            void write(java.util.Map<String, byte[]> all, Path part, Path file) throws java.io.IOException {
                java.util.TreeMap<String, byte[]> sorted = new java.util.TreeMap<>(all); System.out.println(sorted.size()); Files.move(part, file);
            }
            java.util.Set<String> getSyntheticClasses() { return java.util.Set.of("Late"); }
            private void one(String name, java.util.concurrent.ConcurrentMap<String, byte[]> all, java.util.Set<Object> seen) { if (seen.add(name)) all.put(name, new byte[1]); }
            void left(java.util.concurrent.ConcurrentMap<String, byte[]> all) {
                java.util.TreeSet<String> names = new java.util.TreeSet<>(getSyntheticClasses()); java.util.Set<Object> seen = new java.util.HashSet<>();
                for (String name : names) one(name, all, seen);
            }
        }""",
    "com/moonsworth/lunar/ichor/util/FileLogger": """
        public class FileLogger { public final StringBuilder file = new StringBuilder(); private void saveToFile(String text) { file.append(text); } public void print(String text) { saveToFile(text); } }""",
    "com/moonsworth/lunar/ichor/util/Sums": """
        import java.nio.file.*; import java.util.zip.*;
        public class Sums {
            public static String sha(Path file) throws Exception { return java.util.Arrays.toString(java.security.MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(file))); }
            public static String crc(Path file) throws Exception { CRC32 sum = new CRC32(); try (var in = new CheckedInputStream(Files.newInputStream(file), sum)) { in.readAllBytes(); } return Long.toHexString(sum.getValue()); }
        }""",
    "com/moonsworth/lunar/genesis/Baker": """
        final class Baker {
            static void load() { System.out.println("Loading baked classes..."); }
            public static boolean wanted(String name) {
                if (name.isEmpty()) return !name.startsWith("srg.net.optifine");
                return name.startsWith("net.minecraft.");
            }
        }""",
    "com/moonsworth/lunar/genesis/ClientGameBootstrap": """
        public class ClientGameBootstrap { static final Object LIMIT = com.moonsworth.lunar.ichor.Stage.EXTERNAL_REMAP;
            enum Version { v1_8 }
            public static String folder() { return hash(Version.v1_8, "lunar"); }
            private static String hash(Object... of) { return Integer.toHexString(java.util.Objects.hash(of)); }
            public static java.util.List<String> sums(java.util.List<java.nio.file.Path> files) { return files.stream().map(com.moonsworth.lunar.ichor.util.Sha::of).toList(); }
            public Void apply(Object from) { System.out.println("LUNARCLIENT_STATUS_PREINIT"); return null; } }""",
    "com/moonsworth/lunar/ichor/util/Sha": """
        public class Sha { public static String of(java.nio.file.Path file) { throw new IllegalStateException("read to the last byte"); } }""",
    "com/moonsworth/lunar/genesis/OldBaker": """
        import java.util.*; import java.util.zip.*;
        public class OldBaker {
            public static void read(java.nio.file.Path from, Map<String, byte[]> to) throws java.io.IOException {
                try (ZipFile zip = new ZipFile(from.toFile())) {
                    System.out.println("Loading baked classes...");
                    for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements();) { ZipEntry one = all.nextElement(); to.put(one.getName(), zip.getInputStream(one).readAllBytes()); }
                }
            }
        }""",
    "com/moonsworth/lunar/client/Hat": """
        public class Hat {
            public static int looked; public boolean loaded; private String model = "hats/top.obj", name = "top";
            public void load() { if (loaded) throw new IllegalStateException(); looked++; if (model.isEmpty()) { loaded = true; return; } System.out.println("Could not load the model at " + model + " for cosmetic " + name + " since it does not exist"); }
        }""",
    "software/bernie/geckolib3/GeckolibCosmeticManager": """
        import java.util.*;
        public class GeckolibCosmeticManager { public int looked; public void reloadCosmetics(Map<String, String> all) { for (String one : all.values()) looked += one.length(); } }""",
    "com/moonsworth/lunar/ichor/Stage": "public enum Stage { EXTERNAL_REMAP, MIXIN }",
    "com/moonsworth/lunar/ichor/StageLoader": """
        public class StageLoader extends ClassLoader {
            public static java.security.ProtectionDomain origin(ClassLoader a, ClassLoader b, String name, java.util.Map<String, java.security.ProtectionDomain> found) { return null; }
            public final Stage stage; public Manager manager() { return null; } public StageLoader(Stage stage, ClassLoader game) { super(game); this.stage = stage; } }""",
    "com/moonsworth/lunar/ichor/Manager": """
        import java.util.*;
        public class Manager {
            private final Map<Stage, StageLoader> loaders = new HashMap<>();
            private StageLoader of(Stage stage, ClassLoader game) { return loaders.computeIfAbsent(stage, s -> new StageLoader(s, game)); }
            void done(long time) { System.out.println("Mixin runtimes prepared in " + time + "ms"); }
        }""",
    "com/moonsworth/lunar/ichor/Pipeline": """
        public class Pipeline { private final Manager manager = new Manager(); public Manager manager() { return manager; } }""",
    "com/moonsworth/lunar/genesis/OldLoader": """
        class OldLoader extends java.net.URLClassLoader {
            record Result(String name, byte[] bytes) {}
            private final java.util.concurrent.ConcurrentMap<String, byte[]> cache = new java.util.concurrent.ConcurrentHashMap<>();
            private boolean filling;
            static int ways;
            OldLoader() { super(new java.net.URL[0], null); }
            static Result way(String name) throws java.io.IOException { ways++; try (var in = ClassLoader.getSystemResourceAsStream(name.replace('.', '/') + ".class")) { return new Result(name, in.readAllBytes()); } }
            @Override public Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] type = cache.get(name);
                Result result;
                try {
                    if (type != null) result = new Result(name, type);
                    else {
                        result = way(name);
                        if (filling) cache.put(result.name(), result.bytes());
                    }
                } catch (java.io.IOException none) { throw new ClassNotFoundException(name); }
                return defineClass(result.name(), result.bytes(), 0, result.bytes().length);
            }
        }""",
    "mchorse/emoticons/skin_n_bones/api/bobj/BOBJLoader": """
        public class BOBJLoader { public static class Data { public String text; }
            public static Data readData(java.io.InputStream in) throws java.io.IOException { Data data = new Data(); data.text = new String(in.readAllBytes(), "UTF-8"); return data; } }""",
    "com/moonsworth/lunar/genesis/GameLoader": """
        class GameLoader extends java.net.URLClassLoader {
            private final com.moonsworth.lunar.ichor.Pipeline pipeline = new com.moonsworth.lunar.ichor.Pipeline();
            com.moonsworth.lunar.ichor.StageLoader current;       // after the pipeline, as in Lunar
            GameLoader() { super("Genesis", new java.net.URL[0], null); }
            @Override protected Class<?> findClass(String name) throws ClassNotFoundException { if (name.isEmpty()) return null; return super.findClass(name); }
            void origin(String name) { System.out.println(com.moonsworth.lunar.ichor.StageLoader.origin(this, null, name, new java.util.HashMap<>())); }
        }""",
    "com/moonsworth/lunar/client/Words": """
        public class Words { static String full() { return "1.21.11 (v2.23.43-2651)"; } public static String corner() { return "Version " + full(); } }""",
    "com/moonsworth/lunar/client/Knob": """
        import java.util.function.BooleanSupplier;
        public class Knob extends Part { public Knob(String name) { super(name); } }""",
    "com/moonsworth/lunar/client/Eye": "public class Eye extends Part { public Eye() { super(\"eye\"); } }",
    "com/moonsworth/lunar/client/Part": """
        import java.util.function.BooleanSupplier;
        public class Part { public String name; public BooleanSupplier shown = () -> true; public Part(String name) { this.name = name; } public void when(BooleanSupplier shown) { this.shown = shown; } }""",
    "com/moonsworth/lunar/client/Editor": """
        public class Editor {
            private final Knob mods, looks, waves; private final Eye eye = new Eye(); private final String other = "addModsToRegion"; public final StringBuilder drawn = new StringBuilder();
            public Editor() { this(null); }
            public int edge() { return 0x5500FFFF; }
            public Editor(String from) { mods = new Knob("mods"); looks = new Knob("btnCosmetics"); waves = new Knob("btnEmotes"); looks.when(() -> from == null); waves.when(() -> from == null); }
            private void logo(StringBuilder to) { to.append("LUNAR").append("CLIENT"); }
            public String draw() { drawn.setLength(0); for (Part k : new Part[] {mods, looks, waves, eye}) if (k.shown.getAsBoolean()) drawn.append(k.name); logo(drawn); return drawn.toString(); }
        }""",
    "com/moonsworth/lunar/client/Drag": "public class Drag { public int frame(boolean chosen) { return chosen ? 0x507FFFD4 : 0xFF7FFFD4; } public int red() { return 0x80FF3333; } private String mark; public java.util.List<String> marks() { mark = \"help\"; return java.util.List.of(mark); } }",
    # Lunar's web pages: a route, what opens it, the screen around it and what looks after it.
    "com/moonsworth/lunar/client/Route": "public class Route { private final String path; public Route(String path) { this.path = path; } public String getPath() { return path; } public boolean takes() { return path.length() > 1; } }",
    "com/moonsworth/lunar/client/Browser": """
        public class Browser { public String at = ""; private Route now, before; public boolean input() { return now.takes() && now != before; } public void go(Route route, Object state, boolean again) { System.setProperty("t.log", "Routing to %s"); now = route; if (state != null || again) at = route.getPath(); } public void home(Route route, Object state) { go(route, state, false); } }""",
    "com/moonsworth/lunar/client/Opener": """
        public class Opener { public final String zone = "GameUI Render"; public Object screen; public void bridge$displayScreen(Object screen) { this.screen = screen; } public void open(Route route) { open(route, "state"); } public void open(Route route, Object state) { bridge$displayScreen(new Around(route, state)); } }""",
    "com/moonsworth/lunar/client/Around": """
        public class Around {
            private final Route route; private final Object state; public boolean ready; public Around(Route route) { this(route, null); } public Around(Route route, Object state) { this.route = route; this.state = state; }
            public void draw(StringBuilder to, Object pointer, float part) { if (!ready) { waits(to, state); return; } to.append(route.getPath()); }
            private void waits(StringBuilder to, Object state) { to.append("logo/logo-128x117.png").append("loadingInterface"); }
        }""",
    "com/moonsworth/lunar/client/Blank": """
        public class Blank { public static int ends; public static void look(int seconds) { try { if (seconds > 10) throw new IllegalStateException("ATW's main menu stayed blank"); } catch (IllegalStateException e) { ends++; } } }""",
    "com/moonsworth/lunar/client/Leave": """
        public class Leave { public static boolean on = true; public static int asked, others; public void join() { others++; } public void leave(Object world) { if (!on) return; String words = others > 0 ? "gui.closeWorldPrompt" : "gui.smartDisconnect"; asked += words.length(); } }""",
    "com/moonsworth/lunar/client/Profile": "public class Profile { public final String name; public Profile(String name) { this.name = name; } }",
    "com/moonsworth/lunar/client/Profiles": """
        import java.util.*;
        public class Profiles {
            private final List<Profile> all = new ArrayList<>(); private Profile now; public int saved;
            public Profiles() {} public List<Profile> b() { return all; } public Profile a() { return now; }
            public void c(Profile p) { if (p.equals(now)) { System.setProperty("t.log", "We are attempt to switch to the current loaded profile."); return; } now = p; }
            public void d(Profile p) { all.remove(p); deleteDirectory(p); } private static void deleteDirectory(Profile p) { }
            public void e(Profile p) { if (all.stream().anyMatch(o -> o.name.equals(p.name))) return; all.add(p); }
            public void f() { try { saved++; if (saved > 90) throw new Exception(); } catch (Exception x) { System.setProperty("t.log", "Couldn't save to file [%s]"); } }
        }""",
    "com/moonsworth/lunar/client/Message": "public class Message { public String text; public Message(String text) { this.text = text; } }",
    "com/moonsworth/lunar/client/Messages": """
        public class Messages {
            public static final String SOUND; static { String folder = "lunar"; SOUND = folder.concat(":").concat("sound/friend_message.ogg"); }
            public final java.util.Queue<Message> all = new java.util.concurrent.ConcurrentLinkedQueue<>(); public int sounds;
            public Message add(Message one) { all.add(one); return one; } public void build(java.util.function.Consumer<Message> how) { Message one = new Message(""); how.accept(one); add(one); }
            public void friend(java.util.UUID id, String name) { if (SOUND.isEmpty()) return; sounds++; add(new Message(name)); } public String clear() { return "notification:clear"; }
        }""",
    "com/moonsworth/lunar/client/Listed": """
        import java.util.*; public class Listed { private final Map<String, String> all = new HashMap<>(); public Map<String, String> all() { return all; } }""",
    "com/moonsworth/lunar/client/Pinned": """
        import java.util.*;
        public class Pinned extends Listed {
            private final Map<String, String> packs = new HashMap<>();
            public String file() { return "pinned_manager.json"; }
            public void add(String server) { if (server.isEmpty()) return; super.all().put(server, server); }
            public void saved(String server) { packs.put(server, server); }
            public Map<String, String> packs() { return packs; }
        }""",
    "com/moonsworth/lunar/client/Screen": "public class Screen { public double wide() { return 960; } public double high() { return 540; } public float x() { return 1; } }",
    "com/moonsworth/lunar/client/Item": """
        public abstract class Item {
            public double left, top; public void place(Screen on) { left = on.wide() / 2; top = on.high() / 2 + on.x(); } public boolean over(Screen on) { return on.wide() > on.high(); }
            public float width, height; 
            public void size(float width, float height) { this.width = width; this.height = height; }
        }""",
    "com/moonsworth/lunar/client/Mod": "public class Mod { public final boolean on; public Mod(boolean on) { this.on = on; } }",
    "com/moonsworth/lunar/client/MapMod": """
        public class MapMod extends Mod { public String far = "showDistantWaypoints", wide = "mapWidth"; public MapMod() { super(false); } public String getId() { return "MINIMAP"; } }""",
    "com/moonsworth/lunar/client/MapItem": """
        public class MapItem extends Item {
            public final StringBuilder drawn = new StringBuilder();
            public boolean kept() { return true; }
            public boolean shown(boolean editor) { return editor; }
            public void draw(StringBuilder to, float x, float y, boolean editor) {
                float side = editor ? 10 : 20;
                for (int i = 0; i < 2; i++) { if (i == 1 && editor) continue; size(side, side); to.append(editor ? "minecraft:plains" : "%.2f, %.2f, %.2f"); }
            }
        }""",
    "com/moonsworth/lunar/client/MapChunks": """
        public class MapChunks {
            public int work; public final String thread = "lunar-map-manager-thread";
            public void setup() { work++; } public void clear() { work = 0; } public void came(String chunk) { if (chunk != null) work++; } public void left(String chunk) { work++; }
            public void send() { work++; } public void move(int x, int z, boolean now) { work++; } public void resize(int x, int z) { own(x, z); } public void reset() { work++; }
            private void own(int x, int z) { work++; } public int count() { return work; } public void shown(String pen, String player) { work++; }
        }""",
    "com/moonsworth/lunar/client/Catalog": """
        import java.util.*; import java.util.function.UnaryOperator;
        public class Catalog {
            public interface Rule { boolean drops(String entry, String found); }
            public final Map<String, String> all; public final int looked;
            public Catalog(String name, Collection<String> entries, int version, UnaryOperator<String> find) { this(name, entries, version, find, null); }
            public Catalog(String name, Collection<String> entries, int version, UnaryOperator<String> find, Rule rule) {
                Builder b = new Builder(name, version, find); b.fill(entries); b.find(); b.compare(); b.rule(rule); b.news(); all = b.all; looked = b.looked;
            }
            static class Builder {
                final Map<String, String> all = new TreeMap<>(), found = new HashMap<>(); final UnaryOperator<String> find; int looked;
                Builder(String name, int version, UnaryOperator<String> find) { this.find = find; }
                void fill(Collection<String> entries) { for (String e : entries) all.put(e, e); }
                void find() { all.keySet().removeIf(e -> { looked++; found.put(e, find.apply(e)); return found.get(e) == null; }); }
                void compare() { looked += 100; } void news() { looked += 1000; }
                void rule(Rule rule) { if (rule != null) all.keySet().removeIf(e -> rule.drops(e, found.get(e))); }
            }
        }""",
    "com/moonsworth/lunar/client/Page": """
        public class Page {
            public int players, prepared; public boolean home = true;
            private Page inside() { return home ? this : null; } private Object player() { players++; return this; }
            public Object bridge$getWorld() { return null; } public void bridge$prepare(Object player) { prepared++; }
            public void initGui() { if (inside() != null) { Object player = inside().player(); if (player != null && bridge$getWorld() == null) bridge$prepare(player); } }
        }""",
    "com/moonsworth/lunar/client/Shown": """
        import java.util.concurrent.ConcurrentHashMap;
        public class Shown {
            public final ConcurrentHashMap<String, StringBuilder> all = new ConcurrentHashMap<>(); public static int made, ticks; private static Shown player;
            private static Shown player() { if (player == null) { made++; player = new Shown(); } return player; } public void incrementTicksExisted() { ticks++; }
            public void tick(String event) { if (player() != null) { player().incrementTicksExisted(); for (StringBuilder s : all.values()) s.append(event); } }
        }""",
    "org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin": """
        import java.util.List;
        public interface IMixinConfigPlugin {
            void onLoad(String mixinPackage); String getRefMapperConfig(); boolean shouldApplyMixin(String target, String mixin); List<String> getMixins();
        }""",
    "org/spongepowered/asm/mixin/transformer/PluginHandle": """
        import java.util.List; import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
        class PluginHandle {
            private final IMixinConfigPlugin plugin = null;
            void onLoad(String mixinPackage) { if (plugin != null) plugin.onLoad(mixinPackage); }
            List<String> getMixins() { return plugin != null ? plugin.getMixins() : null; }
            boolean shouldApplyMixin(String target, String mixin) { return plugin == null || plugin.shouldApplyMixin(target, mixin); }
        }""",
    "com/moonsworth/lunar/ichor/api/IchorAPI": """
        public class IchorAPI {
            public static boolean cached = Boolean.parseBoolean(System.getProperty("ichor.prebakeClasses", "true"));
            public static void setClassCacheLevel(Runnable limit) {}
        }""",
    "com/moonsworth/fabric/Module": "class Module { static void load(Runnable limit) { com.moonsworth.lunar.ichor.api.IchorAPI.setClassCacheLevel(limit); } }",
}


def tool(name):
    home = os.environ.get("JAVA_HOME")
    return shutil.which(name, path=os.path.join(home, "bin")) if home else shutil.which(name)


def asm():
    folder = os.environ.get("ASM_JARS")
    return [str(p) for p in sorted(Path(folder).glob("asm-*.jar"))] if folder else []


@unittest.skipUnless(tool("javac") and asm(), "no JDK or ASM")
class StartPatch(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory()
        cls.root = Path(cls.temp.name)
        for name, text in SHAPES.items():
            path = cls.root / "src" / (name + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("package " + name.rsplit("/", 1)[0].replace("/", ".") + ";" + text, "utf-8")
        sources = [*map(str, (cls.root / "src").rglob("*.java")), *map(str, START.rglob("*.java")),
                   *(str(Path(__file__).with_name(n)) for n in ("StartPatchTest.java", "ClassCacheTest.java", "LambdasTest.java"))]
        subprocess.run([tool("javac"), "-encoding", "UTF-8", "-nowarn", "-cp", os.pathsep.join(asm()), "-d", str(cls.root / "classes"), *sources], check=True)

    @classmethod
    def tearDownClass(cls):
        cls.temp.cleanup()

    def java(self, *args):
        work = Path(tempfile.mkdtemp(dir=self.root))
        run = subprocess.run([tool("java"), "-Xverify:all", "-cp", os.pathsep.join([str(self.root / "classes"), *asm()]), *args, str(work)], capture_output=True, text=True, cwd=work)
        self.assertEqual(run.returncode, 0, (run.stdout + run.stderr)[-3000:])
        return run.stdout

    def test_the_calls_go_in_once(self):
        self.assertIn("patch ok", self.java("com.atw.start.StartPatchTest", str(self.root / "classes")))

    def test_the_cache_asks_the_plugins_again(self):
        self.assertIn("cache ok", self.java("net.fabricmc.loader.atw.ClassCacheTest"))

    def test_lambdas_as_classes_do_the_same(self):
        self.assertIn("lambdas ok", self.java("net.fabricmc.loader.atw.LambdasTest"))


if __name__ == "__main__":
    unittest.main()
