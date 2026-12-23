package com.atw.modern.link;

import com.atw.modern.Atw;
import com.atw.modern.game.Mc;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.terraformersmc.modmenu.api.ModMenuApi;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.client.gui.screens.Screen;

/**
 * The Fabric mods in the mods folder that are not ours, for the Mods page. A mod made for Mod Menu
 * hands over its own settings screen the same way it would to Mod Menu.
 */
public final class OtherMods {
    /** Parts every version starts with, and a library that does not call itself one. Fabric API was "fabric" up to 1.19. */
    private static final Set<String> HIDDEN = Set.of("atw", "atw-look", "fabric-api", "fabric", "minecraft", "java", "fabricloader", "fabric-language-kotlin");
    /** Id to name and a plain line, for the mods we ship: res/fabric-mods.json, which the launcher reads too. */
    private static final Map<String, String[]> WORDS = words();
    /** Sodium has no entry for Mod Menu; its page is Minecraft's Video Settings. */
    private static final String[] SODIUM = {"net.caffeinemc.mods.sodium.client.gui.VideoSettingsScreen", "net.caffeinemc.mods.sodium.client.gui.SodiumOptionsGUI", "me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI"};
    private static final Path FOLDER = Paths.get(System.getProperty("ichor.fabric.localModPath", "mods")).toAbsolutePath().normalize(), OFF = FOLDER.resolve("atw-off.txt");
    private static final Set<String> off = new TreeSet<>();
    private static List<Entry> all;

    public static final class Entry {
        public final String id, name, about, version, file;
        /** False for a file that was already off when the game started. */
        public final boolean running;
        private Function<Screen, ? extends Screen> settings;

        Entry(String id, String name, String about, String version, String file, boolean running) {
            this.id = id;
            this.name = name;
            this.about = about;
            this.version = version;
            this.file = file;
            this.running = running;
        }

        public boolean on() {
            return !off.contains(file);
        }

        /** The launcher renames the file before the next start; a running game holds it open. */
        public void turn(boolean on) {
            if (on) off.remove(file);
            else off.add(file);
            try {
                Files.write(OFF, new ArrayList<>(off));
            } catch (java.io.IOException e) {
                Atw.log("The choice of mods was not saved: " + e.getMessage());
            }
        }

        public boolean waits() {
            return on() != running;
        }

        public boolean hasSettings() {
            return settings != null;
        }

        /** False when the mod has no page after all, or fails to make it. */
        public boolean open() {
            Screen before = Mc.screen();
            try {
                Screen screen = settings.apply(before);
                if (screen == null) return false;
                Mc.open(screen);
                return true;
            } catch (Throwable broken) {
                Atw.log("Settings of " + id + " did not open: " + broken);
                if (Mc.screen() != before) Mc.open(before);
                return false;
            }
        }
    }

    private OtherMods() {}

    public static List<Entry> all() {
        if (all == null) all = read();
        return all;
    }

    private static List<Entry> read() {
        Map<String, Entry> found = new LinkedHashMap<>();
        try {
            if (Files.isRegularFile(OFF)) for (String line : Files.readAllLines(OFF)) if (!line.isBlank()) off.add(line.trim());
        } catch (java.io.IOException unreadable) {
            Atw.log("Mods switched off are unknown: " + unreadable.getMessage());
        }
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            var about = mod.getMetadata();
            String file = HIDDEN.contains(about.getId()) || library(about) ? null : file(mod);
            if (file != null) found.put(about.getId(), new Entry(about.getId(), name(about), about(about), about.getVersion().getFriendlyString(), file, true));
        }
        //#if MC >= 11700
        Class<?> api = ModMenuApi.class;
        //#else
        Class<?> api = com.terraformersmc.modmenu.util.ModMenuApiMarker.class;
        //#endif
        for (EntrypointContainer<?> entry : entries("modmenu", api)) {
            String id = entry.getProvider().getMetadata().getId();
            // One broken mod must not hide the others.
            try {
                read(found, id, entry.getEntrypoint());
            } catch (Throwable broken) {
                Atw.log("No settings from " + id + ": " + broken);
            }
        }
        if (found.containsKey("sodium")) {
            Function<Screen, Screen> page = sodium();
            if (page != null) {
                offer(found, "sodium", page);
                // Mods with their options on a tab of Sodium's page.
                for (EntrypointContainer<?> entry : entries("sodium:config_api_user", Object.class)) offer(found, entry.getProvider().getMetadata().getId(), page);
            }
        }
        Map<String, String> ours = shipped();
        for (String file : off) if (found.values().stream().noneMatch(e -> e.file.equals(file)) && Files.exists(FOLDER.resolve(file + ".disabled"))) {
            String id = ours.getOrDefault(file, file);
            String[] words = WORDS.getOrDefault(id, new String[]{file.replaceFirst("\\.jar$", ""), ""});
            found.put(file, new Entry(id, words[0], words[1].isEmpty() ? "" : words[1] + ".", "", file, false));
        }
        Atw.log("Other mods: " + found.keySet());
        return new ArrayList<>(found.values());
    }

    private static void read(Map<String, Entry> found, String id, Object api) {
        //#if MC < 11700
        if (api instanceof io.github.prospector.modmenu.api.ModMenuApi) {
            io.github.prospector.modmenu.api.ModMenuApi old = (io.github.prospector.modmenu.api.ModMenuApi) api;
            var own = old.getModConfigScreenFactory();
            if (found.containsKey(id)) found.get(id).settings = own::create;
            old.getProvidedConfigScreenFactories().forEach((other, screen) -> offer(found, other, screen::create));
            return;
        }
        //#endif
        ModMenuApi mod = (ModMenuApi) api;
        var own = mod.getModConfigScreenFactory();
        if (found.containsKey(id) && own != null) found.get(id).settings = own::create;
        mod.getProvidedConfigScreenFactories().forEach((other, screen) -> offer(found, other, screen::create));
    }

    /** Settings one mod has for another count only where the other has none itself. */
    private static void offer(Map<String, Entry> found, String id, Function<Screen, ? extends Screen> screen) {
        if (found.containsKey(id) && !found.get(id).hasSettings()) found.get(id).settings = screen;
    }

    private static Function<Screen, Screen> sodium() {
        for (String name : SODIUM) {
            try {
                Class<?> page = Class.forName(name);
                for (var way : page.getMethods()) if (way.getName().equals("createScreen") && way.getParameterCount() == 1) return before -> make(() -> way.invoke(null, before));
                var way = page.getConstructor(Screen.class);
                return before -> make(() -> way.newInstance(before));
            } catch (ReflectiveOperationException | LinkageError other) {
                // Another Sodium.
            }
        }
        return null;
    }

    private static Screen make(java.util.concurrent.Callable<Object> way) {
        try {
            return (Screen) way.call();
        } catch (Exception broken) {
            throw new IllegalStateException(broken);
        }
    }

    private static List<? extends EntrypointContainer<?>> entries(String kind, Class<?> type) {
        try {
            return FabricLoader.getInstance().getEntrypointContainers(kind, type);
        } catch (Throwable broken) {
            Atw.log("Settings of kind " + kind + " are unavailable: " + broken);
            return List.of();
        }
    }

    /** Libraries carry this mark for Mod Menu, which hides them too. */
    private static boolean library(ModMetadata about) {
        try {
            CustomValue menu = about.getCustomValue("modmenu"), badges = menu == null ? null : menu.getAsObject().get("badges");
            if (badges != null) for (CustomValue badge : badges.getAsArray()) if (badge.getAsString().equals("library")) return true;
        } catch (RuntimeException unusual) {
            // Written differently, so no mark we know.
        }
        return false;
    }

    /** "EntityCulling-Fabric" is what its file for Fabric is called, not the mod. */
    private static String name(ModMetadata about) {
        String[] words = WORDS.get(about.getId());
        return words != null ? words[0] : about.getName().replaceFirst("(?i)(?<=\\w)[-_ ]+[(\\[]?fabric[)\\]]?$", "");
    }

    private static String about(ModMetadata about) {
        String[] words = WORDS.get(about.getId());
        return words != null ? words[1] + "." : about.getDescription();
    }

    private static Map<String, String[]> words() {
        Map<String, String[]> words = new LinkedHashMap<>();
        try (InputStream in = OtherMods.class.getResourceAsStream("/atw-rebrand/fabric-mods.json")) {
            if (in != null) for (Map.Entry<String, JsonElement> each : new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class).entrySet()) {
                JsonArray pair = each.getValue().getAsJsonArray();
                words.put(each.getKey(), new String[]{pair.get(0).getAsString(), pair.get(1).getAsString()});
            }
        } catch (java.io.IOException | RuntimeException unreadable) {
            Atw.log("Names of our Fabric mods are unknown: " + unreadable);
        }
        return words;
    }

    /** File to id, from the launcher's list of the mods it put here. A file that is off cannot say itself. */
    private static Map<String, String> shipped() {
        Map<String, String> ids = new LinkedHashMap<>();
        Path list = FOLDER.resolve("atw-speed.json");
        if (Files.isRegularFile(list)) try (Reader in = Files.newBufferedReader(list)) {
            for (Map.Entry<String, JsonElement> each : new Gson().fromJson(in, JsonObject.class).entrySet()) ids.put(each.getValue().getAsJsonObject().get("file").getAsString(), each.getKey());
        } catch (java.io.IOException | RuntimeException unreadable) {
            Atw.log("The list of speed mods is unreadable: " + unreadable);
        }
        return ids;
    }

    /** The jar's name if it lies in the mods folder itself; mods inside other mods have no path. */
    private static String file(ModContainer mod) {
        try {
            for (Path path : mod.getOrigin().getPaths()) if (FOLDER.equals(path.toAbsolutePath().normalize().getParent())) return path.getFileName().toString();
        } catch (UnsupportedOperationException nested) {
            // Belongs to the mod around it.
        }
        return null;
    }
}
