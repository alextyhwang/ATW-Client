package net.fabricmc.loader.atw;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Keeps the game's classes the way they are after every mixin, so that a start with the same mods does not
 * prepare and apply them again. Lunar can do this itself ("recordClassCacheFromLaunch"), but with Fabric mods it
 * stops before the mixins, because a mod's mixin plugin may decide differently next time and keeps state the mod
 * needs. So the plugins' answers are recorded too: the next start asks the plugins again, and one other answer
 * throws the cache away.
 *
 * Lunar's own classes call this one; Patch puts the calls in. The package is one that Lunar's game class loader
 * leaves to its parent, so the game, the mods and Lunar's boot code all see the same class.
 */
public final class ClassCache {
    private static final String FORM = "atw-class-cache-1", PLUGINS = "atw-plugins.txt", ORDER = "atw-classes.txt", API = "com.moonsworth.lunar.ichor.api.IchorAPI";
    /** Starts in a row that may fail or find the cache outdated before it is left alone for these mods. */
    private static final int PATIENCE = 3;
    /** The exit code that asks the launcher to start the game again (src/apps/launch_main.cpp). */
    private static final int AGAIN = 77;
    private static final long SETTLE = 3_000_000_000L;

    private static volatile boolean whole, hit, playing;
    private static volatile long menu;
    private static String key;
    private static Path folder;
    private static boolean written;
    private static int before;

    private static final Map<Object, Integer> plugins = Collections.synchronizedMap(new IdentityHashMap<>());
    private static final List<String> answers = Collections.synchronizedList(new ArrayList<>());
    private static final Set<String> order = Collections.synchronizedSet(new LinkedHashSet<>());

    private ClassCache() {}

    private static void log(String line) {
        System.out.println("[ATW] Class cache: " + line);
    }

    // ---- called by Lunar's boot code

    /** Lunar's Fabric module says how far its own cache may go. Ours goes all the way, so the limit is not passed on. */
    public static void level(Object limit) throws ReflectiveOperationException {
        Class<?> api = Class.forName(API);
        if (!"false".equals(System.getProperty("atw.classCache"))) {
            try {
                List<String> inputs = inputs();
                key = digest(String.join("\n", inputs).getBytes(StandardCharsets.UTF_8));
                if (allowed()) {
                    api.getMethod("recordClassCacheFromLaunch", List.class, Supplier.class).invoke(null, inputs, (Supplier<Boolean>) ClassCache::verdict);
                    whole = true;
                    return;
                }
                log("left to Lunar for this start");
            } catch (IOException | ReflectiveOperationException | RuntimeException unusual) {
                log("left to Lunar, " + unusual);
            }
        }
        for (Method method : api.getMethods())
            if (method.getName().equals("setClassCacheLevel")) {
                method.invoke(null, limit);
                return;
            }
        throw new NoSuchMethodException(API + ".setClassCacheLevel");
    }

    /** Whether a class belongs in the cache. Lunar would keep the game's and its own; the mods' count here as well. */
    public static boolean keeps(String name, boolean lunar) {
        return whole ? !name.startsWith("srg.net.optifine") && !name.startsWith("it.unimi.dsi.fastutil") : lunar;
    }

    /** Where this start's cache is or will be. */
    public static void folder(Path chosen) {
        folder = chosen;
    }

    /** Lunar has read the cache, or could not. */
    public static boolean read(boolean good) {
        if (good && whole) {
            hit = true;
            note("running " + before);
        }
        return good;
    }

    /** The game's class loader has made a class. */
    public static void made(Class<?> type) {
        if (whole && !hit && menu == 0) order.add(type.getName());
    }

    /**
     * Loads the classes of the last start before the game asks for them, on threads that have nothing else to do then.
     * Nothing of a class runs here: it is read, checked and connected, and starts when the game first uses it.
     */
    private static void ahead(ClassLoader game) {
        int threads = Integer.getInteger("atw.classCache.threads", Math.max(0, Math.min(6, Runtime.getRuntime().availableProcessors() / 2 - 1)));
        List<String> names;
        try {
            names = Files.readAllLines(folder.resolve(ORDER));
        } catch (IOException none) {
            return;
        }
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        for (int i = 0; i < threads; i++) {
            Thread thread = new Thread(() -> {
                for (int at; (at = next.getAndIncrement()) < names.size() && menu == 0;) {
                    try {
                        Class.forName(names.get(at), false, game).getDeclaredConstructors();
                    } catch (Throwable later) {
                        // The game meets it itself, if it ever gets there.
                    }
                }
            }, "ATW class loading " + i);
            thread.setDaemon(true);
            thread.start();
        }
    }

    /**
     * The game is about to start. The mixins would have made the mods' plugins and run the mods' first hooks by now,
     * so a cached start does that here. A plugin that fails or answers otherwise leaves classes behind that cannot be
     * loaded twice, so the launcher then starts the game once more, and that start makes a new cache.
     */
    public static void starting(ClassLoader game) throws Throwable {
        if (!hit) return;
        ahead(game);
        fabric("triggerFabricFreeze");
        long start = System.nanoTime();
        String problem;
        try {
            // As Lunar begins with Mixin; what takes long is the preparing that comes after it.
            game.getClass().getMethod("atw$service").invoke(game);
            Class.forName("org.spongepowered.asm.launch.MixinBootstrap", true, game).getMethod("init").invoke(null);
            problem = replay(game, Files.readAllLines(folder.resolve(PLUGINS)));
        } catch (Throwable failed) {
            problem = "a mixin plugin failed";
            failed.printStackTrace(System.out);
        }
        if (problem != null) {
            log("made again, " + problem);
            Files.deleteIfExists(folder.resolve("bake.zip"));
            note("failed " + (before + 1));
            System.out.flush();
            Runtime.getRuntime().halt(AGAIN);
        }
        log("used, " + (System.nanoTime() - start) / 1_000_000 + " ms for Mixin and the mods' plugins");
        fabric("triggerFabricPreLaunch");
    }

    private static void fabric(String step) throws Throwable {
        Object loader = Class.forName("net.fabricmc.loader.impl.FabricLoaderImpl").getField("INSTANCE").get(null);
        try {
            loader.getClass().getMethod(step).invoke(loader);
        } catch (InvocationTargetException failed) {
            throw failed.getCause();
        }
    }

    // ---- called by Mixin, for what a plugin was asked and said

    public static void loads(Object plugin, String mixinPackage) {
        if (!recording(plugin)) return;
        int id;
        synchronized (plugins) {
            id = plugins.size();
            plugins.put(plugin, id);
        }
        say("load", id, plugin.getClass().getName(), mixinPackage);
    }

    public static List<?> mixins(List<?> names, Object plugin) {
        Integer id = recording(plugin) ? plugins.get(plugin) : null;
        if (id != null) say("list", id, joined(names));
        return names;
    }

    public static boolean applies(boolean yes, Object plugin, String target, String mixin) {
        Integer id = recording(plugin) ? plugins.get(plugin) : null;
        if (id != null) say("apply", id, target, mixin, yes ? "1" : "0");
        return yes;
    }

    private static boolean recording(Object plugin) {
        // Lunar's own inner mixin stage has another class loader and is no part of a mod.
        return whole && !hit && menu == 0 && plugin != null && plugin.getClass().getClassLoader() != null && "Genesis".equals(plugin.getClass().getClassLoader().getName());
    }

    private static void say(String what, int id, String... words) {
        answers.add(what + "\t" + id + "\t" + String.join("\t", words));
    }

    private static String joined(List<?> names) {
        if (names == null) return "-";
        List<String> words = new ArrayList<>();
        for (Object name : names) words.add(String.valueOf(name));
        return "+" + String.join(",", words);
    }

    /** Asks fresh plugins what the recorded ones were asked. Null when all say the same. */
    static String replay(ClassLoader game, List<String> lines) throws ReflectiveOperationException {
        if (lines.isEmpty() || !lines.get(0).equals(FORM)) return "its form is another one";
        Class<?> type = Class.forName("org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin", false, game);
        Method onLoad = type.getMethod("onLoad", String.class), getMixins = type.getMethod("getMixins"), refMapper = type.getMethod("getRefMapperConfig"),
            shouldApply = type.getMethod("shouldApplyMixin", String.class, String.class);
        Map<String, Object> alive = new HashMap<>();
        for (String line : lines.subList(1, lines.size())) {
            String[] part = line.split("\t", -1);
            Object plugin = alive.get(part[1]);
            switch (part[0]) {
                case "load" -> {
                    var constructor = Class.forName(part[2], true, game).getDeclaredConstructor();
                    constructor.setAccessible(true);
                    plugin = constructor.newInstance();
                    alive.put(part[1], plugin);
                    onLoad.invoke(plugin, part[3]);
                    refMapper.invoke(plugin);
                }
                case "list" -> {
                    if (!joined((List<?>) getMixins.invoke(plugin)).equals(part[2])) return plugin.getClass().getName() + " names other mixins";
                }
                case "apply" -> {
                    if ((boolean) shouldApply.invoke(plugin, part[2], part[3]) != part[4].equals("1")) return plugin.getClass().getName() + " decides otherwise on " + part[3];
                }
                default -> {
                    return "it has an unknown line";
                }
            }
        }
        return null;
    }

    // ---- called by our mod

    /** The main menu is up, so this start went well. */
    public static void menu() {
        if (menu != 0) return;
        menu = System.nanoTime();
        if (hit) note(null);
    }

    public static void playing(boolean now) {
        playing = now;
    }

    // ---- writing it, on Lunar's own background thread

    /** Lunar asks this until it is true, then before each class it still has to finish and once before it writes. */
    private static Boolean verdict() {
        if (menu == 0 || System.nanoTime() - menu < SETTLE) return null;
        if (hit) return Boolean.TRUE;
        try {
            if (!written) {
                List<String> lines = new ArrayList<>();
                lines.add(FORM);
                synchronized (answers) {
                    lines.addAll(answers);
                }
                Files.write(folder.resolve(PLUGINS), lines);
                synchronized (order) {
                    Files.write(folder.resolve(ORDER), order);
                }
                written = true;
                log("recorded " + lines.size() + " answers of " + plugins.size() + " mixin plugins");
            }
            // The rest is work for idle moments. In a world it gets about a tenth of one core.
            if (playing) Thread.sleep(40);
        } catch (IOException failed) {
            log("cannot be written, " + failed);
            menu = 0;       // no cache, and no mark of Lunar's that there never can be one
            return null;
        } catch (InterruptedException ending) {
            Thread.currentThread().interrupt();
        }
        return Boolean.TRUE;
    }

    // ---- what the cache depends on

    /** Lunar's jars and the mods by what is in them, whatever folder and computer they are on. */
    private static List<String> inputs() throws IOException {
        List<String> inputs = new ArrayList<>();
        inputs.add(FORM);
        for (String jar : System.getProperty("java.class.path").split(java.io.File.pathSeparator))
            if (jar.endsWith(".jar")) inputs.add(Path.of(jar).getFileName() + " " + contents(Path.of(jar)));
        Map<String, Path> mods = new TreeMap<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(Path.of(System.getProperty("ichor.fabric.localModPath", "mods")), "*.jar")) {
            for (Path file : files) mods.put(file.getFileName().toString(), file);
        }
        for (Map.Entry<String, Path> mod : mods.entrySet()) inputs.add(mod.getKey() + " " + contents(mod.getValue()));
        return inputs;
    }

    /** The list at the end of a jar has the name, size and checksum of everything in it. */
    static String contents(Path jar) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(jar.toFile(), "r")) {
            long length = file.length();
            byte[] tail = new byte[(int) Math.min(length, 65557)];
            file.seek(length - tail.length);
            file.readFully(tail);
            for (int i = tail.length - 22; i >= 0; i--) {
                if (number(tail, i) != 0x06054B50L) continue;
                long size = number(tail, i + 12), at = number(tail, i + 16);
                if (at + size > length) break;
                byte[] list = new byte[(int) size];
                file.seek(at);
                file.readFully(list);
                return digest(list);
            }
        }
        return digest(Files.readAllBytes(jar));
    }

    private static long number(byte[] from, int at) {
        return (from[at] & 0xFFL) | (from[at + 1] & 0xFFL) << 8 | (from[at + 2] & 0xFFL) << 16 | (from[at + 3] & 0xFFL) << 24;
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes), 0, 16);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // ---- starts that did not reach the menu

    private static Path notes() {
        return Path.of("cache", "atw-starts", key + ".txt");
    }

    /** "running 0" stays behind when a cached start ends before the menu. The next one then goes Lunar's slow, safe way. */
    private static boolean allowed() throws IOException {
        if (!Files.exists(notes())) return true;
        String[] words = Files.readString(notes()).trim().split(" ");
        before = Integer.parseInt(words[1]);
        if (words[0].equals("running")) {
            note("failed " + ++before);
            return false;
        }
        return before < PATIENCE;
    }

    private static void note(String words) {
        try {
            if (words == null) {
                Files.deleteIfExists(notes());
            } else {
                Files.createDirectories(notes().getParent());
                Files.writeString(notes(), words);
            }
        } catch (IOException unimportant) {
            log("no note, " + unimportant);
        }
    }

    /** For the start report. */
    public static Set<String> state() {
        Set<String> words = new LinkedHashSet<>();
        if (whole) words.add("whole");
        if (hit) words.add("hit");
        return words;
    }
}
