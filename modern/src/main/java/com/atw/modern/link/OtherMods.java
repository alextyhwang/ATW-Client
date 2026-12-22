package com.atw.modern.link;

import com.atw.modern.Atw;
import com.atw.modern.game.Mc;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.client.gui.screens.Screen;

/**
 * The Fabric mods in the mods folder that are not ours, for the Mods page. A mod made for Mod Menu
 * hands over its own settings screen the same way it would to Mod Menu.
 */
public final class OtherMods {
    /** Parts every version starts with. */
    private static final Set<String> HIDDEN = Set.of("atw", "atw-look", "fabric-api", "minecraft", "java", "fabricloader");
    private static final Path FOLDER = Paths.get(System.getProperty("ichor.fabric.localModPath", "mods")).toAbsolutePath().normalize(), OFF = FOLDER.resolve("atw-off.txt");
    private static final Set<String> off = new TreeSet<>();
    private static List<Entry> all;

    public static final class Entry {
        public final String id, name, about, version, file;
        /** False for a file that was already off when the game started. */
        public final boolean running;
        private ConfigScreenFactory<?> settings;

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

        public void open() {
            Screen before = Mc.screen();
            try {
                Screen screen = settings.create(before);
                if (screen != null) Mc.open(screen);
            } catch (Throwable broken) {
                Atw.log("Settings of " + id + " did not open: " + broken);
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
            String file = HIDDEN.contains(about.getId()) ? null : file(mod);
            if (file != null) found.put(about.getId(), new Entry(about.getId(), about.getName(), about.getDescription(), about.getVersion().getFriendlyString(), file, true));
        }
        for (EntrypointContainer<ModMenuApi> entry : entries()) {
            String id = entry.getProvider().getMetadata().getId();
            // One broken mod must not hide the others.
            try {
                ModMenuApi api = entry.getEntrypoint();
                if (found.containsKey(id)) found.get(id).settings = api.getModConfigScreenFactory();
                api.getProvidedConfigScreenFactories().forEach((other, screen) -> {
                    if (found.containsKey(other) && found.get(other).settings == null) found.get(other).settings = screen;
                });
            } catch (Throwable broken) {
                Atw.log("No settings from " + id + ": " + broken);
            }
        }
        for (String file : off) if (found.values().stream().noneMatch(e -> e.file.equals(file)) && Files.exists(FOLDER.resolve(file + ".disabled")))
            found.put(file, new Entry(file, file.replaceFirst("\\.jar$", ""), "", "", file, false));
        Atw.log("Other mods: " + found.keySet());
        return new ArrayList<>(found.values());
    }

    private static List<EntrypointContainer<ModMenuApi>> entries() {
        try {
            return FabricLoader.getInstance().getEntrypointContainers("modmenu", ModMenuApi.class);
        } catch (Throwable broken) {
            Atw.log("Mod Menu settings are unavailable: " + broken);
            return List.of();
        }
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
