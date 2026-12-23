package net.fabricmc.loader.atw;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Loads the classes of a start in a program of its own, after the game has closed. Java writes them into its class
 * archive when this ends (-XX:ArchiveClassesAtExit), and the next start of the game takes them from there, already
 * read and checked. It must run with the game's own Java, options and class path. No class of the game runs here.
 *
 * Archive CACHE LIST JARS     the class cache's folder, what Java itself loaded (-XX:DumpLoadedClassList), and the
 * jars of the game's class loader
 */
public final class Archive extends URLClassLoader {
    static {
        registerAsParallelCapable();
    }

    private final Map<String, byte[]> classes = new HashMap<>();
    private Set<String> own = Set.of();

    private Archive(Path folder, URL[] jars) throws IOException {
        super("Genesis", jars, Archive.class.getClassLoader());
        try (ZipFile zip = new ZipFile(folder.resolve("bake.zip").toFile())) {
            for (var all = zip.entries(); all.hasMoreElements();) {
                ZipEntry entry = all.nextElement();
                try (InputStream in = zip.getInputStream(entry)) {
                    classes.put(entry.getName(), in.readAllBytes());
                }
            }
        }
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> old = findLoadedClass(name);
            if (old != null) return old;
            byte[] type = classes.get(name);
            if (type != null) return defineClass(name, type, 0, type.length);
            // Lunar's loader takes these from the jars before it asks its parent, except for its own boot code.
            if (own.contains(name))
                try {
                    return findClass(name);
                } catch (ClassNotFoundException | LinkageError parent) {
                    // As below.
                }
            return super.loadClass(name, resolve);
        }
    }

    /** Asking for the constructors makes Java check the class, and Java 17 only keeps checked ones. */
    private static boolean load(String name, ClassLoader from) {
        try {
            Class.forName(name, false, from).getDeclaredConstructors();
            return true;
        } catch (ClassNotFoundException | LinkageError | RuntimeException other) {
            return false;
        }
    }

    public static void main(String[] args) throws IOException, InterruptedException {
        AtomicInteger good = new AtomicInteger(), next = new AtomicInteger();
        Set<String> boot = new LinkedHashSet<>();
        for (String line : Files.readAllLines(Path.of(args[1]))) {
            // Only plain names are classes that Java finds by itself.
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("@") || line.contains("source:")) continue;
            String name = line.split(" ")[0].replace('/', '.');
            if (!name.startsWith("[")) boot.add(name);
        }
        for (String name : boot) if (load(name, Archive.class.getClassLoader())) good.incrementAndGet();
        Path folder = Path.of(args[0]);
        List<URL> jars = new ArrayList<>();
        for (String jar : Files.readAllLines(Path.of(args[2]))) jars.add(new URL(jar));
        List<String> names = ClassCache.ordered(folder);
        Archive game = new Archive(folder, jars.toArray(new URL[0]));
        game.own = new HashSet<>(names);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)); i++) {
            Thread thread = new Thread(() -> {
                for (int at; (at = next.getAndIncrement()) < names.size();) if (load(names.get(at), game)) good.incrementAndGet();
            });
            thread.start();
            threads.add(thread);
        }
        for (Thread thread : threads) thread.join();
        System.out.println("[ATW] Class archive: " + good + " of " + (boot.size() + names.size()) + " classes loaded");
    }
}
