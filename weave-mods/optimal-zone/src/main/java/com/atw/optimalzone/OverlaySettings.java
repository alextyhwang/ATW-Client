package com.atw.optimalzone;

import com.atw.optimalzone.lunar.LunarMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;

/** Overlay's mods in the ATW menu, which finds them at runtime. The format is in weave-mods/MODULE_SETTINGS.md. */
public final class OverlaySettings {
    private static final List<String> STYLES = List.of("3D", "Flat", "No blocks");
    private static final List<String> ROOMS = List.of("Automatic", "Off");
    private static final List<String> SHAPES = List.of("Square", "Round");
    private static final List<String> SIZES = List.of("50%", "75%", "100%", "125%", "150%");
    private static final List<String> SMALL_ZOOMS = List.of("Automatic", "Closest", "Close", "Normal", "Far");
    private static final List<String> BIG_ZOOMS = List.of("Closest", "Close", "Normal", "Far", "Farthest");
    private static final int WHITE = 0xFFFFFFFF;
    private static final List<Integer> COLORS = List.of(WHITE, 0xFF15151F, 0xFFFF5C5C, 0xFFFFAA3C, 0xFFFFE066, 0xFF6BEF94, 0xFF54DAFE, 0xFFC38BFF);
    static OptimalZoneMod mod;

    private static final List<String> BEHIND = List.of("Shape", "Outline", "Whole player");
    private static final List<Integer> BEHIND_ORDER = List.of(1, 2, 0);

    private OverlaySettings() {}

    public static List<Map<String, Object>> describe() {
        return mod == null ? null : describe(mod);
    }

    static List<Map<String, Object>> describe(OptimalZoneMod mod) {
        OverlayConfig config = mod.config();
        return List.of(
                module("atw-outlines", "Player Outlines", "Shows players behind walls and invisible ones.", () -> config.outlines, on -> { config.outlines = on; mod.changed(); }, List.of(
                        toggle(mod, "Show players through walls", "Fills in hidden players with their team color.", () -> config.chams, on -> config.chams = on),
                        row("choice", "Behind walls", "Shape is the fastest. Whole player also shows skin and armor.",
                                () -> BEHIND.get(BEHIND_ORDER.indexOf(config.behindWalls)), how -> { config.behindWalls = BEHIND_ORDER.get(BEHIND.indexOf(how)); mod.changed(); }, "default", BEHIND.get(0), "choices", BEHIND),
                        toggle(mod, "Show invisible players", "Draws a cyan shape where an invisible player stands.", () -> config.invisible, on -> config.invisible = on),
                        Map.of("type", "fold", "name", "Advanced"),
                        button("Player in the crosshair", "Writes what is known about them to chat and the game log.", mod::debugTargetEntity))),
                module("atw-aim", "Aim Point", "Marks the closest part of a player while you fight.", () -> config.optimalZone, on -> { config.optimalZone = on; mod.changed(); }, List.of()),
                module("atw-paths", "Arrow Path", "Shows where your arrow or pearl will land.", () -> config.projectiles, on -> { config.projectiles = on; mod.changed(); }, List.of(
                        Map.of("type", "fold", "name", "Advanced"),
                        row("switch", "Reuse player boxes for paths", "A test with no proven gain. Turns off when you leave a world.",
                                mod::isTrajectoryPreparationOn, on -> mod.setTrajectoryPreparation((Boolean) on), "default", false))),
                module("atw-alerts", "Base Alerts", "Warns you in Bed Wars when someone comes toward your base.", () -> config.alerts, on -> { config.alerts = on; mod.changed(); }, List.of()),
                minimap(mod, config));
    }

    /** Lunar's minimap mod keeps its card, its switch and its place in the HUD editor. This is the page behind the card. */
    private static Map<String, Object> minimap(OptimalZoneMod mod, OverlayConfig config) {
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(Map.of("type", "group", "name", "Map"));
        rows.add(row("choice", "Map style", "3D shows buildings from an angle. Flat looks straight down.",
                () -> STYLES.get(!config.terrain ? 2 : config.diorama ? 0 : 1), style -> {
                    config.terrain = !STYLES.get(2).equals(style);
                    if (config.terrain) config.diorama = STYLES.get(0).equals(style);
                    mod.changed();
                }, "default", STYLES.get(0), "choices", STYLES));
        rows.add(row("choice", "Caves and rooms", "Shows the cave or building you are in instead of what is above it.",
                () -> ROOMS.get(config.rooms ? 0 : 1), choice -> { config.rooms = ROOMS.get(0).equals(choice); mod.changed(); }, "default", ROOMS.get(0), "choices", ROOMS));
        rows.add(row("choice", "Shape", "The big map is always round.",
                () -> SHAPES.get(LunarMap.round() ? 1 : 0), shape -> LunarMap.set("mapShape", SHAPES.get(1).equals(shape) ? "circle" : "square"), "default", SHAPES.get(0), "choices", SHAPES));
        rows.add(lunar("Turn with me", "Up is always where you look. When off, north stays at the top.", "rotateWithPlayer"));
        rows.add(row("choice", "Zoom", "Automatic moves closer when players are near.",
                () -> SMALL_ZOOMS.get(mod.minimap().zoomLevel(false)), zoom -> zoom(mod, false, SMALL_ZOOMS.indexOf(zoom)), "default", SMALL_ZOOMS.get(0), "choices", SMALL_ZOOMS));
        rows.add(row("choice", "Big map zoom", "How far the big map reaches.",
                () -> BIG_ZOOMS.get(mod.minimap().zoomLevel(true)), zoom -> zoom(mod, true, BIG_ZOOMS.indexOf(zoom)), "default", BIG_ZOOMS.get(4), "choices", BIG_ZOOMS));
        rows.add(row("choice", "Size", "",
                () -> Math.round((LunarMap.get("scale") instanceof Float scale ? scale : 1) * 100) + "%", size -> LunarMap.set("scale", Integer.parseInt(((String) size).replace("%", "")) / 100F), "default", "100%", "choices", SIZES));
        rows.add(Map.of("type", "button", "name", "Move the map", "text", "", "label", "Move it", "opens", "hud", "press", (Supplier<Object>) () -> ""));
        rows.add(Map.of("type", "group", "name", "On the map"));
        rows.add(lunar("Far waypoints", "Waypoints beyond the map stay at its edge and point the way.", "showDistantWaypoints"));
        rows.add(row("switch", "Animals and monsters", "Only in your own worlds, never on a server.",
                () -> mod.minimap().creatures(), on -> LunarMap.set("entityMarkerType", (Boolean) on ? "head" : "none"), "default", true));
        rows.add(lunar("Compass", "", "compass"));
        rows.add(color("Compass color", "compassColor"));
        rows.add(lunar("Coordinates", "", "showCoordinates"));
        rows.add(lunar("Border", "", "border"));
        rows.add(color("Border color", "borderColor"));
        rows.add(Map.of("type", "group", "name", "Keys"));
        rows.add(key(mod, "Big map", "Switches between the small and the big map.", () -> config.bigMapKey, code -> config.bigMapKey = code, Keyboard.KEY_M));
        rows.add(key(mod, "Pointer on the big map", "Lets you click to add and edit waypoints, and drag the map.", () -> config.pointerKey, code -> config.pointerKey = code, Keyboard.KEY_RETURN));
        rows.add(key(mod, "Zoom in", "Zooms the map on screen in.", () -> config.zoomInKey, code -> config.zoomInKey = code, Keyboard.KEY_EQUALS));
        rows.add(key(mod, "Zoom out", "Zooms the map on screen out.", () -> config.zoomOutKey, code -> config.zoomOutKey = code, Keyboard.KEY_MINUS));
        rows.add(key(mod, "Reset zoom", "Puts both maps back to their usual zoom.", () -> config.zoomResetKey, code -> config.zoomResetKey = code, Keyboard.KEY_BACKSLASH));
        rows.add(Map.of("type", "fold", "name", "Advanced"));
        rows.add(button("Map timings", "Writes the map's drawing times to chat.", mod::sendMinimapPerformance));
        Map<String, Object> module = module("minimap", "Minimap", "", mod::isMinimapEnabled, mod::turnMinimap, rows);
        module.put("lunar", "minimap");
        module.put("credit", "Modified by ATW Overlay");
        return module;
    }

    private static void zoom(OptimalZoneMod mod, boolean big, int level) {
        mod.minimap().setZoomLevel(big, level);
        if (big) mod.config().bigZoom = level;
        else mod.config().smallZoom = level;
        mod.changed();
    }

    private static Map<String, Object> module(String id, String name, String about, Supplier<Object> get, Consumer<Boolean> set, List<Map<String, Object>> rows) {
        return new LinkedHashMap<>(Map.of("id", id, "name", name, "about", about, "get", get, "set", (Consumer<Object>) on -> set.accept((Boolean) on), "settings", rows));
    }

    private static Map<String, Object> toggle(OptimalZoneMod mod, String name, String text, Supplier<Object> get, Consumer<Boolean> set) {
        return row("switch", name, text, get, on -> { set.accept((Boolean) on); mod.changed(); }, "default", true);
    }

    /** One of Lunar's switches, which are all on at first. */
    private static Map<String, Object> lunar(String name, String text, String id) {
        return row("switch", name, text, () -> LunarMap.flag(id, true), on -> LunarMap.set(id, on), "default", true);
    }

    private static Map<String, Object> color(String name, String id) {
        return row("color", name, "", () -> LunarMap.color(id) == 0 ? WHITE : LunarMap.color(id), color -> {
            if (color.equals(WHITE)) LunarMap.reset(id);
            else LunarMap.set(id, color);
        }, "default", WHITE, "choices", COLORS);
    }

    private static Map<String, Object> key(OptimalZoneMod mod, String name, String text, Supplier<Object> get, Consumer<Integer> set, int standard) {
        return row("key", name, text, get, code -> { set.accept((Integer) code); mod.changed(); }, "default", standard);
    }

    private static Map<String, Object> button(String name, String text, Runnable action) {
        return Map.of("type", "button", "name", name, "text", text, "label", "Write to chat", "press", (Supplier<Object>) () -> {
            if (Minecraft.getMinecraft().thePlayer == null) return "Join a world first";
            action.run();
            return "Written to chat";
        });
    }

    private static Map<String, Object> row(String type, String name, String text, Supplier<Object> get, Consumer<Object> set, Object... more) {
        Map<String, Object> row = new LinkedHashMap<>(Map.of("type", type, "name", name, "text", text, "get", get, "set", set));
        for (int i = 0; i < more.length; i += 2) row.put((String) more[i], more[i + 1]);
        return row;
    }
}
