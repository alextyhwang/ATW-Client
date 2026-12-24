package net.fabricmc.loader.atw;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * What the class cache of 1.8.9's Lunar leaves out. Its cache holds the game and Lunar; thousands of other classes
 * go through its renaming one by one at every start, and always come out the same. They are kept here, by the
 * jars and Weave mods they come from. Weave makes its own changes later, when Java defines a class.
 */
public final class Classic {
    private static final String MODELS = "models/", READER = "mchorse.emoticons.skin_n_bones.api.bobj.BOBJLoader";
    private static final long QUIET = 6_000, LONGEST = 300_000;

    private static final Map<String, byte[]> known = new ConcurrentHashMap<>(1 << 13), fresh = new ConcurrentHashMap<>();
    private static final Map<String, FutureTask<Object>> models = new ConcurrentHashMap<>();
    private static final Path file = file();
    private static volatile long last, asked;
    private static volatile boolean main, changed;
    /** What this start asks for, while there is no list of an earlier one. */
    private static volatile Set<String> order = Collections.synchronizedSet(new LinkedHashSet<>());
    private static volatile Thread reading;
    private static boolean started;

    private Classic() {}

    private static void log(String line) {
        System.out.println("[ATW] Class store: " + line);
    }

    /** Null without the launcher's list of what else is on the class path, or when switched off. */
    private static Path file() {
        String others = System.getProperty("atw.start.jars");
        if (others == null || "false".equals(System.getProperty("atw.classCache"))) return null;
        try {
            Map<String, Path> jars = new TreeMap<>();
            for (String list : new String[] {System.getProperty("java.class.path"), others})
                for (String jar : list.split(java.io.File.pathSeparator)) if (!jar.isEmpty()) jars.put(jar, Path.of(jar));
            try (DirectoryStream<Path> mods = Files.newDirectoryStream(Path.of(System.getProperty("weave.mods.directory", "mods")), "*.jar")) {
                for (Path mod : mods) jars.put(mod.toString(), mod);
            }
            StringBuilder words = new StringBuilder("atw-class-store-1");
            for (Path jar : jars.values()) if (Files.isRegularFile(jar)) words.append('\n').append(jar.getFileName()).append(' ').append(ClassCache.contents(jar));
            return Path.of("cache", "atw-store", ClassCache.digest(words.toString().getBytes(StandardCharsets.UTF_8)) + ".zip");
        } catch (IOException | RuntimeException none) {
            log("off, " + none);
            return null;
        }
    }

    // ---- called by Lunar's class loader

    /** Lunar's cache has this for the class, or null. */
    public static byte[] more(byte[] cached, String name, ClassLoader game) {
        if (file == null) return cached;
        begin();
        // The game is about to start, and Lunar has read or written its own cache.
        if (name.equals("net.minecraft.client.main.Main") && !main) {
            main = true;
            if (System.getProperty("atw.prepare") != null) prepare(game, Path.of(System.getProperty("atw.prepare")));
        }
        // By now Weave has its changes for every class in place. Before that, a class would be loaded without them.
        if (name.equals("net.minecraft.client.Minecraft") && !changed) {
            changed = true;
            read(game);
            ahead(game);
        }
        if (order != null) {
            order.add(name);
            asked = System.currentTimeMillis();
        }
        if (cached != null) return cached;
        try {
            Thread still = reading;
            if (still != null) still.join();
        } catch (InterruptedException ending) {
            Thread.currentThread().interrupt();
        }
        return known.get(name);
    }

    /** Lunar has just made this class. asked is the name it was asked for, name the one it has. */
    public static void made(String name, byte[] type, String asked) {
        if (file == null || !name.equals(asked) || type == null) return;
        fresh.put(name, type);
        last = System.currentTimeMillis();
    }

    private static synchronized void begin() {
        if (started) return;
        started = true;
        reading = new Thread(() -> {
            if (Files.exists(file))
                try (ZipFile zip = new ZipFile(file.toFile())) {
                    for (var all = zip.entries(); all.hasMoreElements();) {
                        ZipEntry entry = all.nextElement();
                        try (InputStream in = zip.getInputStream(entry)) {
                            known.put(entry.getName(), in.readAllBytes());
                        }
                    }
                } catch (IOException | RuntimeException broken) {
                    log("made again, " + broken);
                    known.clear();
                }
            reading = null;
        }, "ATW class store");
        reading.setDaemon(true);
        reading.start();
        Thread keeper = new Thread(Classic::keep, "ATW class keeper");
        keeper.setDaemon(true);
        keeper.setPriority(Thread.MIN_PRIORITY);
        keeper.start();
    }

    private static Path list() {
        return file.resolveSibling(file.getFileName().toString().replace(".zip", ".txt"));
    }

    /**
     * Loads the classes of an earlier start before the game asks for them, on threads that have nothing else to do then. Nothing of a class runs
     * here: it goes through Weave's and the agents' changes, which take most of the time, and is defined.
     */
    private static void ahead(ClassLoader game) {
        if ("false".equals(System.getProperty("atw.ahead")) || !Files.exists(list())) return;
        try {
            List<String> names = Files.readAllLines(list());
            order = null;
            // The classes that change others go first, here, and the game needs them all anyway. Two threads could otherwise stop each other for good: one holds
            // such a class and waits for Weave's mixins, the other is in the middle of a mixin and waits for that class.
            for (String name : names)
                if (changes(name))
                    try {
                        Class.forName(name, false, game);
                    } catch (Throwable later) {
                        // As below.
                    }
            java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
            ClassCache.threads("class loading", Integer.getInteger("atw.classCache.threads", Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2 - 1))), () -> {
                for (int at; (at = next.getAndIncrement()) < names.size();)
                    try {
                        Class.forName(names.get(at), false, game);
                    } catch (Throwable later) {
                        // The game meets it itself, if it ever gets there.
                    }
            });
        } catch (IOException none) {
            log("nothing ahead, " + none);
        }
    }

    private static boolean changes(String name) {
        return name.startsWith("net.weavemc.") || name.startsWith("kotlin.") || name.startsWith("org.spongepowered.") || name.startsWith("com.llamalad7.")
            || name.startsWith("com.atw.") && !name.startsWith("com.atw.rebrand.skin.") && !name.startsWith("com.atw.rebrand.look.");
    }

    /** As ClassCache does it: everything a start needs, without the game. */
    private static void prepare(ClassLoader game, Path names) {
        int code = 0;
        ClassCache.watch();
        long start = System.nanoTime();
        try {
            List<String> all = ClassCache.lines(names);
            Thread still = reading;
            if (still != null) still.join();
            order = null;
            ClassCache.load(all, game);
            if (!fresh.isEmpty()) write();
            Files.createDirectories(file.getParent());
            if (!all.isEmpty()) Files.write(list(), all);
        } catch (IOException | InterruptedException | RuntimeException | LinkageError failed) {
            log("not prepared, " + failed);
            code = 1;
        }
        System.out.println("[ATW] Prepared " + code + " after " + (System.nanoTime() - start) / 1_000_000 + " ms");
        System.out.flush();
        // Lunar writes its cache on threads of its own, and a hook of its own waits for them. Ended at once, Java would leave half a file.
        int end = code;
        ClassCache.threads("end", 1, () -> {
            try {
                Thread.sleep(LONGEST);
            } catch (InterruptedException never) {
                return;
            }
            Runtime.getRuntime().halt(end);
        });
        System.exit(code);
    }

    /** Writes what is new once the start is over and nothing more comes. */
    private static void keep() {
        long start = System.currentTimeMillis();
        try {
            while (System.currentTimeMillis() - start < LONGEST) {
                Thread.sleep(1000);
                if (order != null && main && System.currentTimeMillis() - start > 25_000 && System.currentTimeMillis() - asked > QUIET) {
                    List<String> names;
                    synchronized (order) {
                        names = new ArrayList<>(order);
                    }
                    order = null;
                    Files.createDirectories(file.getParent());
                    Files.write(list(), names);
                    if (fresh.isEmpty()) return;
                }
                if (fresh.isEmpty() || last == 0 || System.currentTimeMillis() - last < QUIET || System.currentTimeMillis() - start < 15_000) continue;
                write();
                return;
            }
        } catch (InterruptedException | IOException none) {
            log("not written, " + none);
        }
    }

    private static void write() throws IOException {
        Map<String, byte[]> all = new TreeMap<>(known);
        int before = all.size();
        all.putAll(fresh);
        Files.createDirectories(file.getParent());
        Path part = Files.createTempFile(file.getParent(), "store", ".part");
        try (ZipOutputStream out = new ZipOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(part), 1 << 16))) {
            out.setLevel(1);
            for (Map.Entry<String, byte[]> entry : all.entrySet()) {
                out.putNextEntry(new ZipEntry(entry.getKey()));
                out.write(entry.getValue());
            }
        }
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        // Those of other mods stay for a while: a mod switched off is often on again soon.
        List<Path> stores = new ArrayList<>();
        try (DirectoryStream<Path> found = Files.newDirectoryStream(file.getParent(), "*.zip")) {
            for (Path each : found) stores.add(each);
        }
        stores.sort(java.util.Comparator.comparingLong(each -> -each.toFile().lastModified()));
        for (Path old : stores.subList(Math.min(4, stores.size()), stores.size())) Files.deleteIfExists(old);
        log(all.size() + " kept, " + (all.size() - before) + " of them new");
    }

    // ---- the emotes, text files that Lunar reads one after the other while everybody waits

    private static void read(ClassLoader game) {
        List<FutureTask<Object>> tasks = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : known.entrySet()) {
            if (!entry.getKey().startsWith(MODELS)) continue;
            FutureTask<Object> task = new FutureTask<>(() -> original(Class.forName(READER, true, game), entry.getValue()));
            models.put(entry.getKey(), task);
            tasks.add(task);
        }
        for (int i = 0; i < 3; i++) {
            int first = i;
            Thread thread = new Thread(() -> {
                for (int at = first; at < tasks.size(); at += 3) tasks.get(at).run();
            }, "ATW emotes " + i);
            thread.setDaemon(true);
            thread.start();
        }
    }

    private static Object original(Class<?> reader, byte[] text) throws ReflectiveOperationException {
        Method read = reader.getDeclaredMethod("atw$readData", InputStream.class);
        read.setAccessible(true);
        return read.invoke(null, new java.io.ByteArrayInputStream(text));
    }

    /** In the place of the reader's own method. Whoever asks gets an object nobody else has. */
    public static Object model(Class<?> reader, InputStream in) throws Throwable {
        byte[] text = in.readAllBytes();
        in.close();
        try {
            if (file != null) {
                CRC32 sum = new CRC32();
                sum.update(text);
                String name = MODELS + text.length + "-" + Long.toHexString(sum.getValue());
                FutureTask<Object> ahead = models.remove(name);
                if (ahead != null)
                    try {
                        return ahead.get();
                    } catch (ExecutionException | InterruptedException again) {
                        // The original says what is wrong.
                    }
                if (!known.containsKey(name)) {
                    fresh.put(name, text);
                    last = System.currentTimeMillis();
                }
            }
            return original(reader, text);
        } catch (InvocationTargetException failed) {
            throw failed.getCause();
        }
    }
}
