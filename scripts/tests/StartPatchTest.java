package com.atw.start;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Patch on made-up classes with the shapes it looks for. No file of Lunar's is needed. Run by test_start_patch.py. */
public final class StartPatchTest {
    private static void check(boolean right, String what) {
        if (!right) throw new AssertionError(what);
    }

    private static void jar(Path target, Path classes, String... names) throws Exception {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(target))) {
            for (String name : names) {
                out.putNextEntry(new ZipEntry(name + ".class"));
                out.write(Files.readAllBytes(classes.resolve(name + ".class")));
            }
        }
    }

    /** The store in the old class loader: what went the long way once is there the next time, and the emotes too. */
    private static void classic(Path folder, String loads, String emotes) throws Exception {
        Path mods = Files.createDirectories(folder.resolve("mods"));
        System.setProperty("weave.mods.directory", mods.toString());
        System.setProperty("atw.start.jars", "");
        System.setProperty("java.class.path", "");
        for (int start = 0; start < 2; start++)
            // Each start has its own copy of our classes, as a new game has.
            try (var boot = new java.net.URLClassLoader(new java.net.URL[] {folder.resolve("genesis-0.1.0-SNAPSHOT-all.jar").toUri().toURL(), folder.resolve("lunar.jar").toUri().toURL()}, null)) {
                var constructor = boot.loadClass(loads).getDeclaredConstructor();
                constructor.setAccessible(true);
                Object game = constructor.newInstance();
                var find = game.getClass().getMethod("findClass", String.class);
                find.setAccessible(true);
                Class<?> made = (Class<?>) find.invoke(game, "com.moonsworth.lunar.ichor.Stage");
                check(made.getName().endsWith("Stage"), "the wrong class");
                var ways = game.getClass().getDeclaredField("ways");
                ways.setAccessible(true);
                check(ways.getInt(null) == (start == 0 ? 1 : 0), "start " + start + " went the long way " + ways.getInt(null) + " times");
                Object data = boot.loadClass(emotes).getMethod("readData", java.io.InputStream.class).invoke(null, new java.io.ByteArrayInputStream("v 1 2 3".getBytes()));
                check("v 1 2 3".equals(data.getClass().getField("text").get(data)), "another emote");
                var write = boot.loadClass("net.fabricmc.loader.atw.Classic").getDeclaredMethod("write");
                write.setAccessible(true);
                write.invoke(null);
            }
    }

    public static void main(String[] args) throws Exception {
        Path classes = Path.of(args[0]), work = Path.of(args[1]);
        String handle = "org/spongepowered/asm/mixin/transformer/PluginHandle", boot = "com/moonsworth/lunar/genesis/ClientGameBootstrap";
        Path genesis = work.resolve("genesis-0.1.0-SNAPSHOT-all.jar"), fabric = work.resolve("lunar-fabric-mixins-0.1.0-SNAPSHOT-all.jar"), lunar = work.resolve("lunar.jar");
        jar(genesis, classes, "com/moonsworth/lunar/genesis/Deferred", "com/moonsworth/lunar/genesis/Baker", "com/moonsworth/lunar/genesis/GameLoader", "com/moonsworth/lunar/ichor/Stage", "com/moonsworth/lunar/ichor/StageLoader", "com/moonsworth/lunar/ichor/Manager", "com/moonsworth/lunar/ichor/Pipeline", "com/moonsworth/lunar/ichor/util/FileLogger", "com/moonsworth/lunar/ichor/util/Sums",
            boot, handle);
        jar(lunar, classes, "com/moonsworth/lunar/client/Words", "com/moonsworth/lunar/client/Listed", "com/moonsworth/lunar/client/Pinned", "com/moonsworth/lunar/client/Knob", "com/moonsworth/lunar/client/Editor");
        jar(fabric, classes, "com/moonsworth/fabric/Module");
        Patch.run(work.toString());
        byte[] once = Files.readAllBytes(genesis), other = Files.readAllBytes(fabric), third = Files.readAllBytes(lunar);
        Patch.run(work.toString());
        check(java.util.Arrays.equals(once, Files.readAllBytes(genesis)) && java.util.Arrays.equals(other, Files.readAllBytes(fabric)) && java.util.Arrays.equals(third, Files.readAllBytes(lunar)), "a second run changed a file");
        for (Path jar : List.of(genesis, fabric))
            try (var zip = new java.util.zip.ZipFile(jar.toFile())) {
                for (var all = zip.entries(); all.hasMoreElements();) {
                    var entry = all.nextElement();
                    byte[] type = zip.getInputStream(entry).readAllBytes();
                    check(entry.getName().startsWith("net/") || entry.getName().contains("/ichor/") || Patch.ours(type), entry.getName() + " has no call of ours");
                }
            }

        try (var loader = new java.net.URLClassLoader(new java.net.URL[] {genesis.toUri().toURL()}, null)) {
            var constructor = loader.loadClass("com.moonsworth.lunar.genesis.GameLoader").getDeclaredConstructor();
            constructor.setAccessible(true);
            Object game = constructor.newInstance();
            var service = game.getClass().getMethod("atw$service");
            service.setAccessible(true);
            service.invoke(game);
            var current = game.getClass().getDeclaredField("current");
            current.setAccessible(true);
            Object stage = current.get(game);
            Object log = loader.loadClass("com.moonsworth.lunar.ichor.util.FileLogger").getConstructor().newInstance();
            log.getClass().getMethod("print", String.class).invoke(log, "line");
            check(log.getClass().getField("file").get(log).toString().isEmpty(), "the second log is written");
            check("MIXIN".equals(stage.getClass().getField("stage").get(stage).toString()), "the wrong stage");
        }
        try (var loader = new java.net.URLClassLoader(new java.net.URL[] {lunar.toUri().toURL()}, null)) {
            Class<?> words = loader.loadClass("com.moonsworth.lunar.client.Words"), pinned = loader.loadClass("com.moonsworth.lunar.client.Pinned");
            check(("ATW Client " + System.getProperty("atw.version", "1.1.0")).equals(words.getMethod("corner").invoke(null)), "the version line: " + words.getMethod("corner").invoke(null));
            Class<?> editor = loader.loadClass("com.moonsworth.lunar.client.Editor");
            Object hud = editor.getConstructor().newInstance();
            System.clearProperty("atw.lunar.middle");
            check("".equals(editor.getMethod("draw").invoke(hud)), "Lunar's middle of the editor is there");
            System.setProperty("atw.lunar.middle", "true");
            check("modsbtnCosmeticsbtnEmotesLUNARCLIENT".equals(editor.getMethod("draw").invoke(hud)), "Lunar's middle does not come back");
            System.clearProperty("atw.lunar.middle");
            Object list = pinned.getConstructor().newInstance();
            pinned.getMethod("add", String.class).invoke(list, "lunar.example");
            pinned.getMethod("saved", String.class).invoke(list, "mine.example");
            check(((Map<?, ?>) pinned.getMethod("all").invoke(list)).isEmpty(), "a server of Lunar's is there");
            check(((Map<?, ?>) pinned.getMethod("packs").invoke(list)).size() == 1, "the player's own choice is gone");
        }

        Path old = Files.createDirectories(work.resolve("classic")), classic = old.resolve(genesis.getFileName());
        String loads = "com/moonsworth/lunar/genesis/OldLoader", emotes = "mchorse/emoticons/skin_n_bones/api/bobj/BOBJLoader";
        jar(classic, classes, "com/moonsworth/lunar/ichor/api/IchorAPI", "com/moonsworth/lunar/ichor/Stage", boot, boot + "$Version", loads, loads + "$Result");
        jar(old.resolve("lunar.jar"), classes, emotes, emotes + "$Data");
        Patch.run("--classic", old.toString());
        byte[] first = Files.readAllBytes(classic);
        Patch.run("--classic", old.toString());
        check(java.util.Arrays.equals(first, Files.readAllBytes(classic)), "a second run changed 1.8.9's jar");
        System.setProperty("ichor.prebakeClasses", "false");
        try (var loader = new java.net.URLClassLoader(new java.net.URL[] {classic.toUri().toURL()}, null)) {
            check(loader.loadClass("com.moonsworth.lunar.ichor.api.IchorAPI").getField("cached").getBoolean(null), "Weave still turns the cache off");
            check(Integer.toHexString("[v1_8, lunar]".hashCode()).equals(loader.loadClass(boot.replace('/', '.')).getMethod("folder").invoke(null)), "the folder has no steady name");
        }

        classic(old, loads.replace('/', '.'), emotes.replace('/', '.'));

        // A place that is gone stops the packaging and names itself; the jar stays as it was.
        Path missing = Files.createDirectories(work.resolve("missing"));
        jar(missing.resolve(genesis.getFileName()), classes, "com/moonsworth/lunar/genesis/Deferred", "com/moonsworth/lunar/genesis/GameLoader", "com/moonsworth/lunar/ichor/Stage", "com/moonsworth/lunar/ichor/StageLoader", "com/moonsworth/lunar/ichor/Manager", "com/moonsworth/lunar/ichor/Pipeline", "com/moonsworth/lunar/ichor/util/FileLogger", "com/moonsworth/lunar/ichor/util/Sums",
            boot, handle);
        byte[] before = Files.readAllBytes(missing.resolve(genesis.getFileName()));
        try {
            Patch.run(missing.toString());
            check(false, "a missing place went unnoticed");
        } catch (Patch.SystemError error) {
            check(error.getMessage().contains("what the class cache keeps"), error.getMessage());
        }
        check(java.util.Arrays.equals(before, Files.readAllBytes(missing.resolve(genesis.getFileName()))), "a failed run changed the jar");
        // The last jar is not there: the first two stay as they were too, and nothing half-made is left.
        Path half = Files.createDirectories(work.resolve("half"));
        jar(half.resolve(genesis.getFileName()), classes, "com/moonsworth/lunar/genesis/Deferred", "com/moonsworth/lunar/genesis/Baker", "com/moonsworth/lunar/genesis/GameLoader", "com/moonsworth/lunar/ichor/Stage", "com/moonsworth/lunar/ichor/StageLoader", "com/moonsworth/lunar/ichor/Manager", "com/moonsworth/lunar/ichor/Pipeline", "com/moonsworth/lunar/ichor/util/FileLogger", "com/moonsworth/lunar/ichor/util/Sums",
            boot, handle);
        jar(half.resolve(fabric.getFileName()), classes, "com/moonsworth/fabric/Module");
        byte[] whole = Files.readAllBytes(half.resolve(genesis.getFileName()));
        try {
            Patch.run(half.toString());
            check(false, "a missing jar went unnoticed");
        } catch (Patch.SystemError error) {
            check(error.getMessage().contains("lunar.jar"), error.getMessage());
        }
        check(java.util.Arrays.equals(whole, Files.readAllBytes(half.resolve(genesis.getFileName()))), "half of the jars changed");
        try (var files = Files.list(half)) {
            check(files.count() == 2, "a half-made jar is left");
        }
        System.out.println("patch ok");
    }
}
