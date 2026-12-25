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

    /** Pages without a place in ATW cannot be opened, the others show nothing before our menus say so, and nothing of Lunar's looks in between. */
    private static void pages(ClassLoader loader) throws Exception {
        Class<?> route = loader.loadClass("com.moonsworth.lunar.client.Route"), browsers = loader.loadClass("com.moonsworth.lunar.client.Browser"), openers = loader.loadClass("com.moonsworth.lunar.client.Opener"), arounds = loader.loadClass("com.moonsworth.lunar.client.Around");
        for (String path : new String[] {"/locker", "/language", "/server_discovery", "/store_preview_escape_menu", "/", "/home", "/home_wrapped", "/hud", "/configure_waypoint"}) {
            Object to = route.getConstructor(String.class).newInstance(path), browser = browsers.getConstructor().newInstance(), opener = openers.getConstructor().newInstance();
            boolean ours = Patch.SHUT.contains(path + ",") && path.length() > 1;
            browsers.getMethod("go", route, Object.class, boolean.class).invoke(browser, to, "state", false);
            check(browsers.getField("at").get(browser).equals(ours ? "" : path), "the route " + path);
            // A page that is open gets every click, but not the main menu, which lies unseen behind ours.
            if (!ours) check(browsers.getMethod("input").invoke(browser).equals(path.length() > 1 && !path.equals("/home")), "who gets the clicks at " + path);
            openers.getMethod("open", route).invoke(opener, to);
            check((openers.getField("screen").get(opener) == null) == ours, "the page " + path);
        }
        Object page = arounds.getConstructor(route).newInstance(route.getConstructor(String.class).newInstance("/configure_waypoint"));
        for (boolean ready : new boolean[] {false, true}) for (String seen : new String[] {null, "/home", "/configure_waypoint"}) {
            StringBuilder drawn = new StringBuilder();
            if (seen == null) System.clearProperty("atw.page"); else System.setProperty("atw.page", seen);
            arounds.getField("ready").setBoolean(page, ready);
            arounds.getMethod("draw", StringBuilder.class, Object.class, float.class).invoke(page, drawn, null, 0f);
            check(drawn.toString().equals(ready && "/configure_waypoint".equals(seen) ? "/configure_waypoint" : ""), "drawn: " + drawn);
        }
        System.clearProperty("atw.page");
        Class<?> blank = loader.loadClass("com.moonsworth.lunar.client.Blank"), messages = loader.loadClass("com.moonsworth.lunar.client.Messages"), message = loader.loadClass("com.moonsworth.lunar.client.Message");
        blank.getMethod("look", int.class).invoke(null, 60);
        check(blank.getField("ends").getInt(null) == 0, "an empty menu still ends the game");
        Class<?> leave = loader.loadClass("com.moonsworth.lunar.client.Leave");
        Object asks = leave.getConstructor().newInstance();
        leave.getMethod("leave", Object.class).invoke(asks, "world");
        leave.getMethod("join").invoke(asks);
        leave.getMethod("leave", Object.class).invoke(asks, "world");
        check(leave.getField("asked").getInt(null) == 0 && leave.getField("others").getInt(null) == 1, "leaving a world is still held back");
        Object corner = messages.getConstructor().newInstance(), one = message.getConstructor(String.class).newInstance("news");
        check(messages.getMethod("add", message).invoke(corner, one) == one, "whoever adds a message gets it back");
        messages.getMethod("friend", java.util.UUID.class, String.class).invoke(corner, null, "somebody");
        messages.getMethod("build", java.util.function.Consumer.class).invoke(corner, (java.util.function.Consumer<Object>) made -> {});
        check(((java.util.Collection<?>) messages.getField("all").get(corner)).isEmpty() && messages.getField("sounds").getInt(corner) == 0, "Lunar still has messages");
        Class<?> profile = loader.loadClass("com.moonsworth.lunar.client.Profile"), kept = loader.loadClass("com.moonsworth.lunar.client.Profiles");
        Object all = kept.getConstructor().newInstance(), pvp = profile.getConstructor(String.class).newInstance("PvP");
        check(System.getProperties().remove("atw.profiles") == all, "the profiles are not left for our page");
        kept.getMethod("atw$add", Object.class).invoke(all, pvp);
        kept.getMethod("atw$use", Object.class).invoke(all, pvp);
        kept.getMethod("atw$save").invoke(all);
        check(((List<?>) kept.getMethod("atw$list").invoke(all)).equals(List.of(pvp)) && kept.getMethod("a").invoke(all) == pvp && kept.getField("saved").getInt(all) == 1, "a profile is not used");
        kept.getMethod("atw$drop", Object.class).invoke(all, pvp);
        check(((List<?>) kept.getMethod("b").invoke(all)).isEmpty(), "a profile is not deleted");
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
                // A world needs classes that no menu does, long after the store was written.
                find.invoke(game, "com.moonsworth.lunar.ichor.Manager");
                check(ways.getInt(null) == (start == 0 ? 2 : 0), "a later class went the long way " + ways.getInt(null) + " times in start " + start);
                write.invoke(null);
            }
    }

    /** Lunar's minimap draws and works as before until our map leaves a function for it. */
    private static void minimap(ClassLoader loader) throws Exception {
        String at = "com.moonsworth.lunar.client.";
        Class<?> mod = loader.loadClass(at + "MapMod"), place = loader.loadClass(at + "MapItem"), chunks = loader.loadClass(at + "MapChunks");
        check(mod.getField("on").getBoolean(mod.getConstructor().newInstance()), "the minimap starts switched off");
        check("true".equals(System.getProperty("atw.map.lunar")), "nobody says that the changes are there");
        Object item = place.getConstructor().newInstance(), work = chunks.getConstructor().newInstance();
        var draw = place.getMethod("draw", StringBuilder.class, float.class, float.class, boolean.class);
        StringBuilder theirs = new StringBuilder();
        draw.invoke(item, theirs, 1F, 2F, true);
        check(theirs.length() > 0 && place.getField("width").getFloat(item) == 10 && (Boolean) place.getMethod("kept").invoke(item), "Lunar's own map is gone");
        java.util.List<Object[]> heard = new java.util.ArrayList<>();
        float[][] answer = {{128, 138}};
        System.getProperties().put("atw.map", (java.util.function.Function<Object[], Object>) asked -> { heard.add(asked); return answer[0]; });
        try {
            Class<?> screen = loader.loadClass(at + "Screen");
            place.getMethod("place", screen).invoke(item, screen.getConstructor().newInstance());
            check(place.getField("left").getDouble(item) == 480, "Lunar does not place it any more");
            theirs.setLength(0);
            draw.invoke(item, theirs, 1F, 2F, true);
            Object[] asked = heard.get(0);
            check(theirs.length() == 0 && place.getField("height").getFloat(item) == 138, "Lunar still draws its map");
            check(asked[0] == item && asked[1].equals(1F) && asked[2].equals(2F) && asked[3].equals(true) && asked[4].equals(960.0), "our map hears something else");
            check(!(Boolean) place.getMethod("kept").invoke(item), "its picture is kept for some frames");
            for (var m : chunks.getDeclaredMethods()) if (List.of("setup", "came", "left", "send", "move", "resize", "reset").contains(m.getName()))
                m.invoke(work, m.getParameterCount() == 0 ? new Object[0] : m.getParameterCount() == 1 ? new Object[] {"chunk"} : m.getParameterCount() == 2 ? new Object[] {1, 2} : new Object[] {1, 2, true});
            check(chunks.getField("work").getInt(work) == 0, "Lunar still collects chunks");
            answer[0] = null;
            draw.invoke(item, theirs, 1F, 2F, true);
            check(theirs.length() > 0, "Lunar's map does not come back");
        } finally { System.getProperties().remove("atw.map"); }
        chunks.getMethod("reset").invoke(work);
        check(chunks.getField("work").getInt(work) == 1, "Lunar's chunks do not come back");
    }

    public static void main(String[] args) throws Exception {
        Path classes = Path.of(args[0]), work = Path.of(args[1]);
        String handle = "org/spongepowered/asm/mixin/transformer/PluginHandle", boot = "com/moonsworth/lunar/genesis/ClientGameBootstrap";
        Path genesis = work.resolve("genesis-0.1.0-SNAPSHOT-all.jar"), fabric = work.resolve("lunar-fabric-mixins-0.1.0-SNAPSHOT-all.jar"), lunar = work.resolve("lunar.jar");
        jar(genesis, classes, "com/moonsworth/lunar/genesis/Deferred", "com/moonsworth/lunar/genesis/Baker", "com/moonsworth/lunar/genesis/GameLoader", "com/moonsworth/lunar/ichor/Stage", "com/moonsworth/lunar/ichor/StageLoader", "com/moonsworth/lunar/ichor/Manager", "com/moonsworth/lunar/ichor/Pipeline", "com/moonsworth/lunar/ichor/util/FileLogger", "com/moonsworth/lunar/ichor/util/Sums",
            boot, handle);
        jar(lunar, classes, "com/moonsworth/lunar/client/Words", "com/moonsworth/lunar/client/Listed", "com/moonsworth/lunar/client/Pinned", "com/moonsworth/lunar/client/Knob", "com/moonsworth/lunar/client/Part", "com/moonsworth/lunar/client/Drag", "com/moonsworth/lunar/client/Eye", "com/moonsworth/lunar/client/Editor", "com/moonsworth/lunar/client/Route", "com/moonsworth/lunar/client/Browser", "com/moonsworth/lunar/client/Opener", "com/moonsworth/lunar/client/Around", "com/moonsworth/lunar/client/Blank", "com/moonsworth/lunar/client/Leave", "com/moonsworth/lunar/client/Message", "com/moonsworth/lunar/client/Profile", "com/moonsworth/lunar/client/Profiles", "com/moonsworth/lunar/client/Messages", "com/moonsworth/lunar/client/Screen", "com/moonsworth/lunar/client/Item", "com/moonsworth/lunar/client/Mod", "com/moonsworth/lunar/client/MapMod", "com/moonsworth/lunar/client/MapItem", "com/moonsworth/lunar/client/MapChunks", "com/moonsworth/lunar/client/Catalog", "com/moonsworth/lunar/client/Catalog$Rule", "com/moonsworth/lunar/client/Catalog$Builder", "com/moonsworth/lunar/client/Page", "com/moonsworth/lunar/client/Shown");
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
            check(words.getMethod("corner").invoke(null).toString().matches("ATW Client [0-9]+[.][0-9]+[.][0-9]+"), "the version line: " + words.getMethod("corner").invoke(null));
            Class<?> editor = loader.loadClass("com.moonsworth.lunar.client.Editor");
            Object hud = editor.getConstructor().newInstance();
            check((Integer) editor.getMethod("edge").invoke(hud) >>> 24 == 0, "the frame around the screen can be seen");
            for (String asked : new String[] {"false", "true"}) {
                System.setProperty("atw.lunar.middle", asked);
                check("".equals(editor.getMethod("draw").invoke(hud)), "Lunar's middle of the editor is there");
            }
            Class<?> drag = loader.loadClass("com.moonsworth.lunar.client.Drag");
            Object frame = drag.getConstructor().newInstance();
            check((int) drag.getMethod("frame", boolean.class).invoke(frame, false) == 0x88FFFFFE && (int) drag.getMethod("frame", boolean.class).invoke(frame, true) == 0x26FFFFFE && (int) drag.getMethod("red").invoke(frame) == 0x80FF3333, "the colors of the editor");
            check(((List<?>) drag.getMethod("marks").invoke(frame)).isEmpty(), "the question mark is there");
            pages(loader);
            minimap(loader);
            Class<?> catalog = loader.loadClass("com.moonsworth.lunar.client.Catalog"), rule = loader.loadClass("com.moonsworth.lunar.client.Catalog$Rule"), page = loader.loadClass("com.moonsworth.lunar.client.Page");
            java.util.function.UnaryOperator<String> find = entry -> entry + "!";
            Object quick = catalog.getConstructor(String.class, java.util.Collection.class, int.class, java.util.function.UnaryOperator.class).newInstance("items", List.of("a", "b"), 1, find);
            check(catalog.getField("looked").getInt(quick) == 0 && ((Map<?, ?>) catalog.getField("all").get(quick)).size() == 2, "Lunar still checks its lists");
            Object ruled = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[] {rule}, (proxy, method, given) -> given[1].equals("a!"));
            Object full = catalog.getConstructor(String.class, java.util.Collection.class, int.class, java.util.function.UnaryOperator.class, rule).newInstance("items", List.of("a", "b"), 1, find, ruled);
            check(catalog.getField("looked").getInt(full) == 1102 && catalog.getField("all").get(full).toString().equals("{b=b}"), "a list with a rule lost it");
            Class<?> shown = loader.loadClass("com.moonsworth.lunar.client.Shown");
            Object pages = shown.getConstructor().newInstance();
            shown.getMethod("tick", String.class).invoke(pages, "x");
            check(shown.getField("made").getInt(null) == 0 && shown.getField("ticks").getInt(null) == 0, "a player for nobody");
            @SuppressWarnings("unchecked") Map<String, StringBuilder> all = (Map<String, StringBuilder>) shown.getField("all").get(pages);
            all.put("hat", new StringBuilder());
            shown.getMethod("tick", String.class).invoke(pages, "x");
            check(shown.getField("made").getInt(null) == 1 && shown.getField("ticks").getInt(null) == 1 && all.get("hat").toString().equals("x"), "the player that is shown stands still");
            Object menu = page.getConstructor().newInstance();
            for (int opened = 0; opened < 2; opened++) {
                if (opened == 0) System.setProperty("atw.lunar.starting", "true");
                else System.clearProperty("atw.lunar.starting");
                page.getMethod("initGui").invoke(menu);
                check(page.getField("players").getInt(menu) == opened && page.getField("prepared").getInt(menu) == opened, "the player of Lunar's menu: " + opened);
            }
            Object list = pinned.getConstructor().newInstance();
            pinned.getMethod("add", String.class).invoke(list, "lunar.example");
            pinned.getMethod("saved", String.class).invoke(list, "mine.example");
            check(((Map<?, ?>) pinned.getMethod("all").invoke(list)).isEmpty(), "a server of Lunar's is there");
            check(((Map<?, ?>) pinned.getMethod("packs").invoke(list)).size() == 1, "the player's own choice is gone");
        }

        Path old = Files.createDirectories(work.resolve("classic")), classic = old.resolve(genesis.getFileName());
        String loads = "com/moonsworth/lunar/genesis/OldLoader", emotes = "mchorse/emoticons/skin_n_bones/api/bobj/BOBJLoader";
        jar(classic, classes, "com/moonsworth/lunar/ichor/api/IchorAPI", "com/moonsworth/lunar/ichor/Stage", boot, boot + "$Version", loads, loads + "$Result", "com/moonsworth/lunar/genesis/OldBaker");
        jar(old.resolve("lunar.jar"), classes, emotes, emotes + "$Data", "com/moonsworth/lunar/client/Hat", "software/bernie/geckolib3/GeckolibCosmeticManager");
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

        // 1.8.9 sums its files up by their lists, reads its cache on several threads, and looks for cosmetics only where there are models.
        String home = System.getProperty("user.home");
        System.setProperty("user.home", old.toString());
        try (var loader = new java.net.URLClassLoader(new java.net.URL[] {classic.toUri().toURL(), old.resolve("lunar.jar").toUri().toURL()}, null)) {
            List<?> sums = (List<?>) loader.loadClass(boot.replace('/', '.')).getMethod("sums", List.class).invoke(null, List.of(classic, old.resolve("lunar.jar")));
            check(sums.size() == 2 && !sums.get(0).equals(sums.get(1)), "the sums: " + sums);
            Map<String, byte[]> read = new java.util.HashMap<>(), right = new java.util.HashMap<>();
            loader.loadClass("com.moonsworth.lunar.genesis.OldBaker").getMethod("read", Path.class, Map.class).invoke(null, classic, read);
            try (var zip = new java.util.zip.ZipFile(classic.toFile())) {
                for (var all = zip.entries(); all.hasMoreElements();) { var one = all.nextElement(); right.put(one.getName(), zip.getInputStream(one).readAllBytes()); }
            }
            check(read.keySet().equals(right.keySet()) && read.keySet().stream().allMatch(name -> java.util.Arrays.equals(read.get(name), right.get(name))), "the cache is read wrong");
            Class<?> hat = loader.loadClass("com.moonsworth.lunar.client.Hat"), animated = loader.loadClass("software.bernie.geckolib3.GeckolibCosmeticManager");
            Object manager = animated.getConstructor().newInstance();
            for (int models = 0; models < 2; models++) {
                hat.getMethod("load").invoke(hat.getConstructor().newInstance());
                animated.getMethod("reloadCosmetics", Map.class).invoke(manager, Map.of("wings", "abc"));
                check(hat.getField("looked").getInt(null) == models && animated.getField("looked").getInt(manager) == 3 * models, models == 0 ? "it looks for cosmetics that are not there" : "cosmetics that came later are left out");
                Files.writeString(Files.createDirectories(old.resolve(".lunarclient/textures/assets/lunar/cosmetics/models/hats")).resolve("top.obj"), "v");
                Thread.sleep(1100);
            }
        } finally {
            System.setProperty("user.home", home);
        }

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
