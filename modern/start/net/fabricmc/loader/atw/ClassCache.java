package net.fabricmc.loader.atw;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.ProtectionDomain;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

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
    private static final String FORM = "atw-class-cache-1", PLUGINS = "atw-plugins.txt", ORDER = "atw-classes.txt", USED = "atw-lambdas.txt", LATE = "atw-late.txt", API = "com.moonsworth.lunar.ichor.api.IchorAPI";
    /** Starts in a row that may fail or find the cache outdated before it is left alone for these mods. */
    private static final int PATIENCE = 3;
    private static final int KEPT = 3;
    /** The exit code that asks the launcher to start the game again (src/apps/launch_main.cpp). */
    private static final int AGAIN = 77;
    private static final long SETTLE = 3_000_000_000L;

    private static volatile boolean whole, hit, playing, learning;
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
                // Lunar's own way to load ahead sends what the cache does not have through everything, and the game waits for it.
                System.setProperty("genesis.classPrefetch", "false");
                List<String> inputs = inputs();
                key = digest(String.join("\n", inputs).getBytes(StandardCharsets.UTF_8));
                if (allowed()) {
                    api.getMethod("recordClassCacheFromLaunch", List.class, Supplier.class).invoke(null, inputs, (Supplier<Boolean>) ClassCache::verdict);
                    whole = true;
                    unpack();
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
        return whole ? !name.startsWith("srg.net.optifine") : lunar;
    }

    /** Where this start's cache is or will be. */
    public static void folder(Path chosen) {
        folder = chosen;
    }

    // ---- reading it, on several threads and while Lunar still looks at the mods

    private static final ConcurrentMap<String, byte[]> unpacked = new ConcurrentHashMap<>(1 << 16);
    private static List<Thread> unpacking = List.of();
    private static volatile Path from;

    private static void unpack() throws IOException {
        if (!Files.exists(file(".folder"))) return;
        Path folder = Path.of(Files.readString(file(".folder")).trim());
        if (!Files.exists(folder.resolve("bake.zip"))) return;
        from = folder;
        AtomicInteger next = new AtomicInteger();
        unpacking = threads("unpacking", Math.min(4, spare()), () -> {
            try (ZipFile zip = new ZipFile(folder.resolve("bake.zip").toFile())) {
                List<? extends ZipEntry> all = Collections.list(zip.entries());
                for (int start; (start = next.getAndAdd(64)) < all.size();)
                    for (ZipEntry entry : all.subList(start, Math.min(all.size(), start + 64)))
                        try (InputStream in = zip.getInputStream(entry)) {
                            unpacked.put(entry.getName(), in.readAllBytes());
                        }
            } catch (IOException | RuntimeException broken) {
                from = null;    // Lunar reads it itself and says what is wrong
            }
        });
    }

    /** In the place of Lunar's reading, whose method is given. True when there is a cache to use. */
    @SuppressWarnings("unchecked")
    public static boolean read(Object lunar, String method, ClassLoader game) throws ReflectiveOperationException {
        boolean good = false;
        try {
            for (Thread each : unpacking) each.join();
        } catch (InterruptedException ending) {
            from = null;
        }
        if (from != null && folder != null && from.toAbsolutePath().normalize().equals(folder.toAbsolutePath().normalize())) {
            for (Method each : game.getClass().getMethods())
                if (each.getParameterCount() == 0 && each.getReturnType() == ConcurrentMap.class) {
                    ((Map<String, byte[]>) each.invoke(game)).putAll(unpacked);
                    kept = unpacked.keySet().stream().mapToInt(String::hashCode).sorted().toArray();
                    good = true;
                }
        }
        unpacked.clear();
        if (!good) {
            Method original = lunar.getClass().getDeclaredMethod(method);
            original.setAccessible(true);
            good = (boolean) original.invoke(lunar);
        }
        if (good && whole) {
            hit = true;
            note("running " + before);
        }
        return good;
    }

    private static int spare() {
        return Integer.getInteger("atw.classCache.threads", Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2 - 1)));
    }

    static List<Thread> threads(String what, int count, Runnable work) {
        List<Thread> all = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Thread thread = new Thread(work, "ATW " + what + " " + i);
            thread.setDaemon(true);
            thread.start();
            all.add(thread);
        }
        return all;
    }

    /** The game's class loader has made a class. */
    public static void made(Class<?> type) {
        if (type != null && menu != 0 && hit && kept.length > 0) late(type.getName());
        if (whole && menu == 0 && (!hit || learning && type.getName().contains(Lambdas.MARK))) order.add(type.getName());
    }

    /** What the cache held when this start read it, as sorted numbers: the names alone would take several MB. */
    private static volatile int[] kept = {};
    private static final Object lock = new Object();
    private static Set<String> late;

    /**
     * A class that the menu did not need and the cache does not have, as for the first movement of the mouse. It makes Lunar set up its whole renaming,
     * and the picture stands still for one to three seconds on a weak laptop. scripts/versions/classlists.py puts these into the lists for preparations.
     */
    private static void late(String name) {
        if (!keeps(name, true) || java.util.Arrays.binarySearch(kept, name.hashCode()) >= 0) return;
        synchronized (lock) {
            if (late == null) {
                late = new LinkedHashSet<>();
                threads("late classes", 1, ClassCache::keepLate);
            }
            late.add(name);
        }
    }

    private static void keepLate() {
        Path file = folder.resolve(LATE);
        int written = 0;
        try {
            Set<String> before = Files.exists(file) ? new LinkedHashSet<>(Files.readAllLines(file)) : new LinkedHashSet<>();
            while (true) {
                Thread.sleep(5000);
                synchronized (lock) {
                    if (late.size() == written) continue;
                    written = late.size();
                    before.addAll(late);
                }
                Files.write(file, before);
            }
        } catch (IOException | InterruptedException none) {
            log("no note of later classes, " + none);
        }
    }

    /**
     * Loads the classes of the last start before the game asks for them, on threads that have nothing else to do then.
     * Nothing of a class runs here: it is read, checked and connected, and starts when the game first uses it.
     */
    private static void ahead(ClassLoader game) {
        List<String> all;
        try {
            all = ordered(folder);
            learning = !Files.exists(folder.resolve(USED));
        } catch (IOException none) {
            return;
        }
        AtomicInteger next = new AtomicInteger();
        threads("class loading", spare(), () -> {
            for (int at; (at = next.getAndIncrement()) < all.size() && menu == 0;) {
                try {
                    Class.forName(all.get(at), false, game);
                } catch (Throwable later) {
                    // The game meets it itself, if it ever gets there.
                }
            }
        });
    }

    /** The classes of a start in the order it needs them, each followed by the ones made from its lambdas. */
    static List<String> ordered(Path folder) throws IOException {
        List<String> loaded = new ArrayList<>();
        for (String line : Files.readAllLines(folder.resolve(ORDER))) {
            int tab = line.indexOf('\t');
            loaded.add(line.substring(0, tab));
            if (tab + 1 < line.length()) sources.put(line.substring(0, tab), line.substring(tab + 1));
        }
        if (!Files.exists(folder.resolve(USED))) return loaded;
        Map<String, List<String>> of = new HashMap<>();
        for (String name : Files.readAllLines(folder.resolve(USED))) of.computeIfAbsent(name.substring(0, name.lastIndexOf(Lambdas.MARK)), key -> new ArrayList<>()).add(name);
        List<String> names = new ArrayList<>();
        for (String name : loaded) {
            names.add(name);
            names.addAll(of.getOrDefault(name, List.of()));
        }
        return names;
    }

    // ---- Java's class archive (src/launch/classarchive.h names the files)

    private static List<String> jars = List.of();

    private static void jars(ClassLoader game) {
        if (!(game instanceof java.net.URLClassLoader loader)) return;
        List<String> all = new ArrayList<>();
        for (java.net.URL jar : loader.getURLs()) all.add(jar.toString());
        jars = all;
    }

    /** Asks the launcher for a new archive when there is none for this class cache. It is made after the game closes. */
    private static void archive() {
        String property = System.getProperty("atw.archive");
        if (property == null || asked || jars.isEmpty()) return;
        asked = true;
        Path files = Path.of(property);
        try {
            // The first start does not know yet which lambdas a start needs, so the second one asks for a fuller archive.
            Path made = files.resolve("key.txt");
            String now = key + (Files.exists(folder.resolve(USED)) ? "" : " without lambdas");
            if (Files.exists(made)) {
                if (Files.readString(made).trim().equals(now)) return;
                Files.delete(made);     // it is one for older mods
            }
            // What Java itself loads hardly depends on the mods, so an older list will do.
            if (!Files.exists(files.resolve("list.txt"))) return;
            Files.write(files.resolve("jars.txt"), jars);
            Files.writeString(files.resolve("want.txt"), now + "\n" + folder + "\n");
        } catch (IOException none) {
            log("no class archive, " + none);
        }
    }

    private static boolean asked;

    /** Fabric opens the jar of each mod when somebody first asks for its files, which the game does for all of them in a row. */
    private static void files() {
        threads("mod files", 1, () -> {
            try {
                Object loader = Class.forName("net.fabricmc.loader.impl.FabricLoaderImpl").getField("INSTANCE").get(null);
                for (Object mod : (Iterable<?>) loader.getClass().getMethod("getAllMods").invoke(loader)) mod.getClass().getMethod("getRootPaths").invoke(mod);
            } catch (ReflectiveOperationException | RuntimeException later) {
                // The game opens them itself.
            }
        });
    }

    /**
     * The game is about to start. The mixins would have made the mods' plugins and run the mods' first hooks by now,
     * so a cached start does that here. A plugin that fails or answers otherwise leaves classes behind that cannot be
     * loaded twice, so the launcher then starts the game once more, and that start makes a new cache.
     */
    public static void starting(ClassLoader game) throws Throwable {
        jars(game);
        if (System.getProperty("atw.prepare") != null) prepare(game, Path.of(System.getProperty("atw.prepare")));
        if (whole && !"false".equals(System.getProperty("atw.classCache.files"))) files();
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

    // ---- making it without a game: the launcher does this after a download and after a change of the mods (ClassArchive::prepare)

    private static volatile boolean stored, preparing;

    /**
     * Loads the classes of a start, on every core and without a window, lets Lunar write the cache and ends Java here. list has their names in
     * the order a start needs them, from a start of ours. The first real start then is a fast one already.
     */
    private static void prepare(ClassLoader game, Path list) {
        int code = 0;
        watch();
        long start = System.nanoTime();
        try {
            List<String> names = lines(list);
            if (hit) {
                note(null);
                archive();
            } else if (!whole) {
                code = 3;
            } else {
                preparing = true;
                load(names, game);
                load(pages(game), game);
                // In the order of a start, not in the one the threads happened to have.
                Set<String> loaded;
                synchronized (order) {
                    loaded = new LinkedHashSet<>(order);
                    order.clear();
                    for (String name : names) if (loaded.remove(name)) order.add(name);
                    order.addAll(loaded);
                }
                log("prepared " + order.size() + " classes, " + (System.nanoTime() - start) / 1_000_000 + " ms");
                menu = System.nanoTime() - SETTLE;
                for (int i = 0; !stored && i < 3000; i++) Thread.sleep(100);
                if (!stored) code = 4;
            }
        } catch (IOException | InterruptedException | RuntimeException | LinkageError failed) {
            log("not prepared, " + failed);
            code = 1;
        }
        System.out.println("[ATW] Prepared " + code + " after " + (System.nanoTime() - start) / 1_000_000 + " ms");
        System.out.flush();
        Runtime.getRuntime().halt(code);
    }

    /**
     * Lunar is about to go through every class that the game has not loaded, one after the other. While preparing, all cores do that here first,
     * with its own method for one class, and it finds nothing left.
     */
    public static void rest(Object lunar, String method, Set<String> names, ConcurrentMap<String, byte[]> classes) {
        if (!preparing) return;
        long start = System.nanoTime();
        // Lunar made this thread for idle moments, and there is nobody to disturb.
        Thread.currentThread().setPriority(Thread.NORM_PRIORITY);
        List<String> all = new ArrayList<>(names);
        Set<Object> seen = ConcurrentHashMap.newKeySet();
        AtomicInteger next = new AtomicInteger();
        try {
            Method one = lunar.getClass().getDeclaredMethod(method, String.class, ConcurrentMap.class, Set.class);
            one.setAccessible(true);
            for (Thread each : threads("finishing", WORKERS, () -> {
                for (int at; (at = next.getAndIncrement()) < all.size();) {
                    beat = System.nanoTime();
                    if (at % 5000 == 0) System.out.println("[ATW] Preparing, " + at * 100 / all.size() + " %");
                    if (classes.containsKey(all.get(at))) continue;
                    try {
                        one.invoke(lunar, all.get(at), classes, seen);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError itself) {
                        // Lunar meets it again and says what is wrong.
                    }
                }
            })) each.join();
        } catch (ReflectiveOperationException | RuntimeException | InterruptedException slower) {
            log("the rest one by one, " + slower);
        }
        log("finished " + all.size() + " classes, " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    /** All of our mod: no start opens every page of the menu, and the first look at one should not wait for its classes. */
    private static List<String> pages(ClassLoader game) {
        List<String> names = new ArrayList<>();
        try {
            if (game.getResource("com/atw/modern/Atw.class") == null || !(game.getResource("com/atw/modern/Atw.class").openConnection() instanceof java.net.JarURLConnection jar)) return names;
            try (ZipFile zip = new ZipFile(new java.io.File(jar.getJarFileURL().toURI()))) {
                for (var all = zip.entries(); all.hasMoreElements();) {
                    String name = all.nextElement().getName();
                    if (name.startsWith("com/atw/") && name.endsWith(".class") && !name.contains("/mixin/")) names.add(name.substring(0, name.length() - 6).replace('/', '.'));
                }
            }
        } catch (IOException | java.net.URISyntaxException | RuntimeException none) {
            log("without our pages, " + none);
        }
        return names;
    }

    /** The launcher's list of a start's classes, packed. */
    static List<String> lines(Path list) throws IOException {
        if (!Files.exists(list)) return List.of();
        try (var in = new java.io.BufferedReader(new java.io.InputStreamReader(new java.util.zip.GZIPInputStream(Files.newInputStream(list)), StandardCharsets.UTF_8))) {
            return in.lines().filter(line -> !line.isEmpty()).toList();
        }
    }

    /** One when a preparation is tried again because its threads had stopped one another. */
    private static final int WORKERS = Integer.getInteger("atw.prepare.threads", Runtime.getRuntime().availableProcessors());
    private static final long STUCK = 120_000_000_000L;
    private static volatile long beat;

    /** Ends a preparation that no longer gets on, with what its threads wait for; the launcher then tries it with one thread. */
    static void watch() {
        beat = System.nanoTime();
        threads("watch", 1, () -> {
            while (System.nanoTime() - beat < STUCK) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException never) {
                    return;
                }
            }
            for (Map.Entry<Thread, StackTraceElement[]> each : Thread.getAllStackTraces().entrySet()) {
                StackTraceElement[] at = each.getValue();
                if (at.length == 0 || each.getKey() == Thread.currentThread()) continue;
                System.out.println("[ATW] stuck: " + each.getKey().getName() + ", " + each.getKey().getState());
                for (int i = 0; i < Math.min(30, at.length); i++) System.out.println("        " + at[i]);
            }
            System.out.println("[ATW] Prepared 5, stuck");
            System.out.flush();
            Runtime.getRuntime().halt(5);
        });
    }


    /**
     * On this thread alone. Whoever loads a class holds its lock and then waits for Mixin's, while Mixin's owner may load the same class for itself: two
     * threads stopped each other for good in one of four preparations. And while Mixin sets itself up, a class from another thread gets past it.
     */
    static void load(List<String> names, ClassLoader game) {
        for (String name : names) {
            beat = System.nanoTime();
            try {
                Class.forName(name, false, game);
            } catch (Throwable other) {
                // Another version of a mod may not have it.
            }
        }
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
        if (hit) {
            learnt();
            archive();
            try {
                Files.setLastModifiedTime(folder.resolve(PLUGINS), FileTime.fromMillis(System.currentTimeMillis()));
            } catch (IOException unknown) {
                // It only counts as older than it is.
            }
            return Boolean.TRUE;
        }
        try {
            if (!written) {
                List<String> lines = new ArrayList<>();
                lines.add(FORM);
                synchronized (answers) {
                    lines.addAll(answers);
                }
                Files.write(folder.resolve(PLUGINS), lines);
                Files.deleteIfExists(folder.resolve(USED));
                List<String> loaded = new ArrayList<>();
                synchronized (order) {
                    for (String name : order) loaded.add(name + "\t" + sources.getOrDefault(name, ""));
                }
                Files.write(folder.resolve(ORDER), loaded);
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

    // ---- which jar a class is from

    private static final Map<String, String> sources = new ConcurrentHashMap<>();
    private static final Map<String, ProtectionDomain> domains = new ConcurrentHashMap<>();
    private static final String NOWHERE = "-";
    private static volatile Method origin;

    /**
     * Lunar looks through the jars again for every class it makes, only to say where it is from. The answer never
     * changes, so a cached start knows it from the first one. owner and method are Lunar's own way to find out.
     */
    public static ProtectionDomain domain(ClassLoader a, ClassLoader b, String name, Map<String, ProtectionDomain> found, String owner, String method) throws ReflectiveOperationException {
        if (origin == null) origin = Class.forName(owner).getMethod(method, ClassLoader.class, ClassLoader.class, String.class, Map.class);
        int mark = name.lastIndexOf(Lambdas.MARK);
        String from = whole && hit ? sources.get(mark < 0 ? name : name.substring(0, mark)) : null;
        if (NOWHERE.equals(from)) return null;
        ProtectionDomain domain = from == null ? null : domains.get(from);
        if (domain != null) return domain;
        domain = (ProtectionDomain) origin.invoke(null, a, b, mark < 0 ? name : name.substring(0, mark), found);
        String jar = domain == null || domain.getCodeSource() == null || domain.getCodeSource().getLocation() == null ? NOWHERE : domain.getCodeSource().getLocation().getPath();
        jar = jar.substring(jar.lastIndexOf('/') + 1);
        if (from != null && jar.equals(from)) domains.put(from, domain);
        if (whole && !hit && menu == 0) sources.put(name, jar);
        return domain;
    }

    /** Only a start that runs on the written-out lambdas shows which of them a start needs. Most are for later or never. */
    private static void learnt() {
        if (!learning) return;
        learning = false;
        try {
            synchronized (order) {
                Files.write(folder.resolve(USED), order);
            }
            log("a start needs " + order.size() + " of the lambdas");
        } catch (IOException later) {
            log("the lambdas are not noted, " + later);
        }
    }

    /** Lunar is about to write these classes. */
    public static void writing(Map<String, byte[]> classes) {
        if (!whole || "false".equals(System.getProperty("atw.classCache.lambdas"))) return;
        long start = System.nanoTime();
        Set<String> loaded;
        synchronized (order) {
            loaded = new LinkedHashSet<>(order);
        }
        Map<String, byte[]> made = Lambdas.writeOut(classes, loaded);
        classes.putAll(made);
        log(made.keySet().stream().filter(name -> name.contains(Lambdas.MARK)).count() + " lambdas are classes now, " + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    /** Lunar has written them. */
    public static void written() {
        try {
            if (!whole) return;
            Files.writeString(file(".folder"), folder.toString());
            fewer(folder, KEPT);
            archive();
        } catch (IOException slower) {
            log("no note, " + slower);
        }
        stored = true;
    }

    /** One takes about 65 MB, and every change of the mods makes another. The ones used last stay, for mods that go on and off. */
    static void fewer(Path folder, int keep) throws IOException {
        Map<Path, FileTime> ours = new HashMap<>();
        try (DirectoryStream<Path> all = Files.newDirectoryStream(folder.toAbsolutePath().getParent())) {
            for (Path one : all) if (Files.exists(one.resolve(PLUGINS))) ours.put(one, Files.getLastModifiedTime(one.resolve(PLUGINS)));
        }
        List<Path> old = new ArrayList<>(ours.keySet());
        old.sort((a, b) -> ours.get(b).compareTo(ours.get(a)));
        for (Path one : old.subList(Math.min(keep, old.size()), old.size())) {
            if (one.equals(folder.toAbsolutePath())) continue;
            // Only what a start of ours leaves there; the folder itself goes when nothing else is in it.
            for (String name : List.of("bake.zip", "loaded-classes.txt", USED, LATE, ORDER, PLUGINS)) Files.deleteIfExists(one.resolve(name));
            try {
                Files.delete(one);
            } catch (DirectoryNotEmptyException others) {
                // Not ours.
            }
        }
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
    public static String contents(Path jar) throws IOException {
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

    static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes), 0, 16);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    // ---- starts that did not reach the menu

    private static Path file(String kind) throws IOException {
        Path file = Path.of("cache", "atw-starts", key + kind);
        Files.createDirectories(file.getParent());
        return file;
    }

    /** "running 0" stays behind when a cached start ends before the menu. The next one then goes Lunar's slow, safe way. */
    private static boolean allowed() throws IOException {
        if (!Files.exists(file(".txt"))) return true;
        String[] words = Files.readString(file(".txt")).trim().split(" ");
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
                Files.deleteIfExists(file(".txt"));
            } else {
                Files.writeString(file(".txt"), words);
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
