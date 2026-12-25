package com.atw.optimalzone;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import com.atw.optimalzone.map.MapPlace;
import org.lwjgl.input.Keyboard;

/** What the player chose, kept in .weave/atw-overlay.json. Read once at startup and written on each change. */
public final class OverlayConfig {
    /** Player Outlines has a switch of its own over two kinds of players. */
    public boolean outlines = true, chams = true, invisible = true;
    /** How somebody behind a wall is shown: 0 with all they wear, 1 as one flat shape, 2 only its edge ({@code crowd.Bodies}). */
    public int behindWalls = 1;
    public boolean optimalZone = true;
    public boolean projectiles = true;
    public boolean alerts = true;
    /** Only until the minimap has become one with Lunar's, whose switch counts from then on. See joined. */
    public boolean minimap = true;
    public boolean terrain = true;
    public boolean diorama = true;
    /** The map changes to the cave or the building the player is in. */
    public boolean rooms = true;
    /** The zooms a game starts with, as in {@link com.atw.optimalzone.map.MapZoom#level}. */
    public int smallZoom = 0, bigZoom = 4;
    public int bigMapKey = Keyboard.KEY_M;
    public int zoomInKey = Keyboard.KEY_EQUALS;
    public int zoomOutKey = Keyboard.KEY_MINUS;
    public int zoomResetKey = Keyboard.KEY_BACKSLASH;
    /** Frees the pointer on the big map. */
    public int pointerKey = Keyboard.KEY_RETURN;
    /** Where the map was before Lunar's minimap had it. */
    public final MapPlace place = new MapPlace(0, 0, 0);
    /** Whether the choices for the two minimaps have become one. */
    public boolean joined;
    /** What "/atwoverlay toggle" switched off and will bring back. */
    public final List<String> before = new ArrayList<>();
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
        optimalZone = flag(saved, "optimalZone", optimalZone);
        projectiles = flag(saved, "projectiles", projectiles);
        chams = flag(saved, "chams", chams);
        if (saved.has("behindWalls")) behindWalls = Math.max(0, Math.min(2, saved.get("behindWalls").getAsInt()));
        minimap = flag(saved, "minimap", minimap);
        invisible = flag(saved, "invisible", invisible);
        alerts = flag(saved, "alerts", alerts);
        // From when both kinds had no switch above them.
        if (!saved.has("outlines") && !chams && !invisible) {
            outlines = false;
            chams = invisible = true;
        } else outlines = flag(saved, "outlines", outlines);
        terrain = flag(saved, "terrain", terrain);
        diorama = flag(saved, "diorama", diorama);
        if (saved.has("mapCorner")) {
            MapPlace kept = new MapPlace(saved.get("mapCorner").getAsInt(), saved.get("mapX").getAsFloat(), saved.get("mapY").getAsFloat());
            place.corner = kept.corner;
            place.x = kept.x;
            place.y = kept.y;
        }
        rooms = flag(saved, "rooms", rooms);
        joined = flag(saved, "joined", joined);
        smallZoom = level(saved, "smallZoom", smallZoom);
        bigZoom = level(saved, "bigZoom", bigZoom);
        bigMapKey = key(saved, "bigMapKey", bigMapKey);
        zoomInKey = key(saved, "zoomInKey", zoomInKey);
        zoomOutKey = key(saved, "zoomOutKey", zoomOutKey);
        zoomResetKey = key(saved, "zoomResetKey", zoomResetKey);
        pointerKey = key(saved, "pointerKey", pointerKey);
        if (saved.has("before")) for (JsonElement each : saved.getAsJsonArray("before")) before.add(each.getAsString());
        // Overlay was one mod with one switch. Off means that each of its parts is off now, and the command brings them back.
        if (!flag(saved, "enabled", true) && (outlines || optimalZone || projectiles || alerts || minimap)) flipAll();
    }

    private static boolean flag(JsonObject saved, String name, boolean fallback) {
        return saved.has(name) ? saved.get(name).getAsBoolean() : fallback;
    }

    private static int level(JsonObject saved, String name, int fallback) {
        int level = saved.has(name) ? saved.get(name).getAsInt() : fallback;
        return level >= 0 && level <= 4 ? level : fallback;
    }

    private static int key(JsonObject saved, String name, int fallback) {
        int code = saved.has(name) ? saved.get(name).getAsInt() : fallback;
        return code >= 0 && code < Keyboard.KEYBOARD_SIZE ? code : fallback;
    }

    /** Everything off, or what was on before that back on. The minimap is Lunar's to switch once the two are one. Returns whether anything is on now. */
    boolean flipAll() {
        List<String> on = new ArrayList<>();
        if (outlines) on.add("outlines");
        if (optimalZone) on.add("optimalZone");
        if (projectiles) on.add("projectiles");
        if (alerts) on.add("alerts");
        if (minimap) on.add("minimap");
        boolean off = !on.isEmpty();
        List<String> back = before.isEmpty() ? List.of("outlines", "optimalZone", "projectiles", "alerts", "minimap") : List.copyOf(before);
        outlines = !off && back.contains("outlines");
        optimalZone = !off && back.contains("optimalZone");
        projectiles = !off && back.contains("projectiles");
        alerts = !off && back.contains("alerts");
        minimap = !off && back.contains("minimap");
        before.clear();
        before.addAll(on);
        return !off;
    }

    public void save() {
        if (file == null) return;
        JsonObject saved = new JsonObject();
        saved.addProperty("outlines", outlines);
        saved.addProperty("chams", chams);
        saved.addProperty("behindWalls", behindWalls);
        saved.addProperty("invisible", invisible);
        saved.addProperty("optimalZone", optimalZone);
        saved.addProperty("projectiles", projectiles);
        saved.addProperty("alerts", alerts);
        saved.addProperty("minimap", minimap);
        saved.addProperty("terrain", terrain);
        saved.addProperty("diorama", diorama);
        saved.addProperty("mapCorner", place.corner);
        saved.addProperty("mapX", place.x);
        saved.addProperty("mapY", place.y);
        saved.addProperty("rooms", rooms);
        saved.addProperty("joined", joined);
        saved.addProperty("smallZoom", smallZoom);
        saved.addProperty("bigZoom", bigZoom);
        saved.addProperty("bigMapKey", bigMapKey);
        saved.addProperty("zoomInKey", zoomInKey);
        saved.addProperty("zoomOutKey", zoomOutKey);
        saved.addProperty("zoomResetKey", zoomResetKey);
        saved.addProperty("pointerKey", pointerKey);
        if (!before.isEmpty()) {
            JsonArray names = new JsonArray();
            for (String each : before) names.add(new com.google.gson.JsonPrimitive(each));
            saved.add("before", names);
        }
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
