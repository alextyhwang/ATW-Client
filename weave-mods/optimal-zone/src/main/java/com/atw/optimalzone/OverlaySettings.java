package com.atw.optimalzone;

import com.atw.optimalzone.map.MapPlace;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;

/** Overlay's page in the ATW menu, which finds it at runtime. The format is in weave-mods/MODULE_SETTINGS.md. */
public final class OverlaySettings {
    private static final List<String> STYLES = List.of("3D", "Flat");
    private static final List<String> ROOMS = List.of("Automatic", "Off");
    private static final List<String> SMALL_ZOOMS = List.of("Automatic", "Closest", "Close", "Normal", "Far");
    private static final List<String> BIG_ZOOMS = List.of("Closest", "Close", "Normal", "Far", "Farthest");
    static OptimalZoneMod mod;

    private OverlaySettings() {}

    public static Map<String, Object> describe() {
        return mod == null ? null : describe(mod);
    }

    static Map<String, Object> describe(OptimalZoneMod mod) {
        OverlayConfig config = mod.config();
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(Map.of("type", "group", "name", "Players"));
        rows.add(toggle(mod, "Show players through walls", "Fills in hidden players with their team color.", () -> config.chams, on -> config.chams = on));
        rows.add(toggle(mod, "Show invisible players", "Draws a cyan shape where an invisible player stands.", () -> config.invisible, on -> config.invisible = on));
        rows.add(toggle(mod, "Best place to aim", "Marks the closest part of a player's hitbox while you attack.", () -> config.optimalZone, on -> config.optimalZone = on));
        rows.add(toggle(mod, "Arrow and pearl path", "Draws where a drawn bow or a held pearl would land.", () -> config.projectiles, on -> config.projectiles = on));
        rows.add(Map.of("type", "group", "name", "Map"));
        rows.add(toggle(mod, "Map", "Shows nearby players, bases and fireballs in the corner.", () -> config.minimap, on -> config.minimap = on));
        rows.add(toggle(mod, "Blocks on the map", "Off shows only the markers.", () -> config.terrain, on -> config.terrain = on));
        rows.add(row("choice", "Map style", "3D shows buildings from an angle. Flat looks straight down.",
                () -> STYLES.get(config.diorama ? 0 : 1), style -> { config.diorama = STYLES.get(0).equals(style); mod.changed(); }, "default", STYLES.get(0), "choices", STYLES));
        rows.add(row("choice", "Map position", "A corner of the screen, or the place you dragged it to.",
                config.place::name, corner -> { config.place.corner = Math.max(0, MapPlace.CORNERS.indexOf(corner)); mod.changed(); }, "default", MapPlace.CORNERS.get(0), "choices", MapPlace.CORNERS));
        rows.add(Map.of("type", "button", "name", "Move the map", "text", "Drag the map to any place on your screen.", "label", "Move it", "opens", "hud", "press", (Supplier<Object>) () -> ""));
        rows.add(row("choice", "Caves and rooms", "Shows the cave or building you are in instead of what is above it.",
                () -> ROOMS.get(config.rooms ? 0 : 1), choice -> { config.rooms = ROOMS.get(0).equals(choice); mod.changed(); }, "default", ROOMS.get(0), "choices", ROOMS));
        rows.add(row("choice", "Map zoom", "Automatic moves closer when players are near. Starts on automatic each time.",
                () -> SMALL_ZOOMS.get(mod.minimap().zoomLevel(false)), zoom -> mod.minimap().setZoomLevel(false, SMALL_ZOOMS.indexOf(zoom)), "default", SMALL_ZOOMS.get(0), "choices", SMALL_ZOOMS));
        rows.add(row("choice", "Big map zoom", "How far the big map reaches. Starts on farthest each time.",
                () -> BIG_ZOOMS.get(mod.minimap().zoomLevel(true)), zoom -> mod.minimap().setZoomLevel(true, BIG_ZOOMS.indexOf(zoom)), "default", BIG_ZOOMS.get(4), "choices", BIG_ZOOMS));
        rows.add(Map.of("type", "group", "name", "Map keys"));
        rows.add(key(mod, "Big map", "Switches between the small and the big map.", () -> config.bigMapKey, code -> config.bigMapKey = code, Keyboard.KEY_M));
        rows.add(key(mod, "Zoom in", "Zooms the map on screen in.", () -> config.zoomInKey, code -> config.zoomInKey = code, Keyboard.KEY_EQUALS));
        rows.add(key(mod, "Zoom out", "Zooms the map on screen out.", () -> config.zoomOutKey, code -> config.zoomOutKey = code, Keyboard.KEY_MINUS));
        rows.add(key(mod, "Reset zoom", "Puts both maps back to their usual zoom.", () -> config.zoomResetKey, code -> config.zoomResetKey = code, Keyboard.KEY_BACKSLASH));
        rows.add(Map.of("type", "fold", "name", "Advanced"));
        rows.add(row("switch", "Reuse player boxes for paths", "A test for the arrow path with no proven gain. Turns off when you leave a world.",
                mod::isTrajectoryPreparationOn, on -> mod.setTrajectoryPreparation((Boolean) on), "default", false));
        rows.add(button("Overlay status", "Lists what is on in chat.", mod::sendStatus));
        rows.add(button("Map timings", "Writes the map's drawing times to chat.", mod::sendMinimapPerformance));
        rows.add(button("Player in the crosshair", "Writes what Overlay knows about them to chat and the game log.", mod::debugTargetEntity));
        return Map.of("id", "atw-overlay", "name", "Overlay", "about", "A map, player outlines and aiming guides, drawn only on your screen.",
                "get", (Supplier<Object>) () -> config.enabled, "set", (Consumer<Object>) on -> { config.enabled = (Boolean) on; mod.changed(); }, "settings", rows,
                "hud", List.of(Map.of("name", "Minimap", "area", (Supplier<Object>) () -> mod.minimap().area(), "draw", (Runnable) () -> mod.minimap().drawForEditor(),
                        "move", (Consumer<float[]>) to -> mod.minimap().drag(to[0], to[1]), "done", (Runnable) mod::changed,
                        "reset", (Runnable) () -> { config.place.corner = 0; mod.changed(); })));
    }

    private static Map<String, Object> toggle(OptimalZoneMod mod, String name, String text, Supplier<Object> get, Consumer<Boolean> set) {
        return row("switch", name, text, get, on -> { set.accept((Boolean) on); mod.changed(); }, "default", true);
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
