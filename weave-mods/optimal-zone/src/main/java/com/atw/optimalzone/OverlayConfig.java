package com.atw.optimalzone;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import com.atw.optimalzone.map.MapPlace;
import org.lwjgl.input.Keyboard;

/** What the player chose, kept in .weave/atw-overlay.json. Read once at startup and written on each change. */
public final class OverlayConfig {
    public boolean enabled = true;
    public boolean optimalZone = true;
    public boolean projectiles = true;
    public boolean chams = true;
    public boolean minimap = true;
    public boolean invisible = true;
    public boolean terrain = true;
    public boolean diorama = true;
    /** The map changes to the cave or the building the player is in. */
    public boolean rooms = true;
    public int bigMapKey = Keyboard.KEY_M;
    public int zoomInKey = Keyboard.KEY_EQUALS;
    public int zoomOutKey = Keyboard.KEY_MINUS;
    public int zoomResetKey = Keyboard.KEY_BACKSLASH;
    public final MapPlace place = new MapPlace(0, 0, 0);
    private final Path file;

    OverlayConfig(Path file) { this.file = file; }

    static OverlayConfig load() {
        return load(new File(new File(System.getProperty("user.home"), ".weave"), "atw-overlay.json").toPath());
    }

    /** A missing, damaged or partly written file leaves the defaults. */
    static OverlayConfig load(Path file) {
        OverlayConfig config = new OverlayConfig(file);
        if (Files.exists(file)) try {
            config.read(new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (Exception damaged) {
            OptimalZoneMod.log("Could not read saved settings: " + damaged.getClass().getSimpleName());
            config = new OverlayConfig(file);
        }
        // The startup option still decides, as it did before the choice was saved.
        String style = System.getProperty("atwoverlay.mapStyle");
        if (style != null) config.diorama = !"classic".equalsIgnoreCase(style);
        return config;
    }

    private void read(JsonObject saved) {
        enabled = flag(saved, "enabled", enabled);
        optimalZone = flag(saved, "optimalZone", optimalZone);
        projectiles = flag(saved, "projectiles", projectiles);
        chams = flag(saved, "chams", chams);
        minimap = flag(saved, "minimap", minimap);
        invisible = flag(saved, "invisible", invisible);
        terrain = flag(saved, "terrain", terrain);
        diorama = flag(saved, "diorama", diorama);
        if (saved.has("mapCorner")) {
            MapPlace kept = new MapPlace(saved.get("mapCorner").getAsInt(), saved.get("mapX").getAsFloat(), saved.get("mapY").getAsFloat());
            place.corner = kept.corner;
            place.x = kept.x;
            place.y = kept.y;
        }
        rooms = flag(saved, "rooms", rooms);
        bigMapKey = key(saved, "bigMapKey", bigMapKey);
        zoomInKey = key(saved, "zoomInKey", zoomInKey);
        zoomOutKey = key(saved, "zoomOutKey", zoomOutKey);
        zoomResetKey = key(saved, "zoomResetKey", zoomResetKey);
    }

    private static boolean flag(JsonObject saved, String name, boolean fallback) {
        return saved.has(name) ? saved.get(name).getAsBoolean() : fallback;
    }

    private static int key(JsonObject saved, String name, int fallback) {
        int code = saved.has(name) ? saved.get(name).getAsInt() : fallback;
        return code >= 0 && code < Keyboard.KEYBOARD_SIZE ? code : fallback;
    }

    public void save() {
        JsonObject saved = new JsonObject();
        saved.addProperty("enabled", enabled);
        saved.addProperty("optimalZone", optimalZone);
        saved.addProperty("projectiles", projectiles);
        saved.addProperty("chams", chams);
        saved.addProperty("minimap", minimap);
        saved.addProperty("invisible", invisible);
        saved.addProperty("terrain", terrain);
        saved.addProperty("diorama", diorama);
        saved.addProperty("mapCorner", place.corner);
        saved.addProperty("mapX", place.x);
        saved.addProperty("mapY", place.y);
        saved.addProperty("rooms", rooms);
        saved.addProperty("bigMapKey", bigMapKey);
        saved.addProperty("zoomInKey", zoomInKey);
        saved.addProperty("zoomOutKey", zoomOutKey);
        saved.addProperty("zoomResetKey", zoomResetKey);
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temporary, saved.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception failed) {
            OptimalZoneMod.log("Could not save settings: " + failed.getClass().getSimpleName());
        }
    }
}
