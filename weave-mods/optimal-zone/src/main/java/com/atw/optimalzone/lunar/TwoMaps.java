package com.atw.optimalzone.lunar;

import com.atw.optimalzone.OverlayConfig;
import com.atw.optimalzone.map.MapArt;
import com.atw.optimalzone.map.MapPlace;
import com.google.gson.JsonObject;
import org.lwjgl.input.Keyboard;

/**
 * There were two minimaps, ours and Lunar's, each with its own choices. Once, they become one: the map the player had on keeps its place,
 * size and look. With both on, ours counts, because it lay over the other. All of it is what a profile of Lunar's says about the mod.
 */
public final class TwoMaps {
    /** What Lunar itself leaves free at the edges of the screen, before its own offset. */
    private static final float EDGE = 2;

    private TwoMaps() {}

    /** width and height are those of the screen in interface pixels. */
    public static void join(JsonObject saved, OverlayConfig ours, float width, float height) {
        JsonObject options = saved.has("options") && saved.get("options").isJsonObject() ? saved.getAsJsonObject("options") : new JsonObject();
        boolean lunar = !ours.minimap && saved.has("enabled") && saved.get("enabled").getAsBoolean();
        if (lunar) {
            // Lunar's corner was the upper right, and it only writes down another one.
            if (!saved.has("position")) saved.addProperty("position", "topRight");
            options.addProperty("scale", String.valueOf(Math.max(0.5F, Math.min(1.5F, number(options, "scale", 1) * number(options, "mapWidth", 8) / 8))));
            if (number(options, "mapZoom", 1) >= 1.5F) ours.smallZoom = 2;
            int key = options.has("fullView") ? Keyboard.getKeyIndex(options.get("fullView").getAsString().replaceFirst("^KEY_", "")) : Keyboard.KEY_NONE;
            if (key != Keyboard.KEY_NONE) ours.bigMapKey = key;
        } else {
            saved.addProperty("enabled", ours.minimap);
            place(saved, ours.place, width, height);
            for (String looks : new String[] {"scale", "mapShape", "rotateWithPlayer", "border", "borderColor"}) options.remove(looks);
        }
        // Ours has one size and one zoom of its own, and its key.
        for (String gone : new String[] {"mapWidth", "mapHeight", "mapZoom", "fullView"}) options.remove(gone);
        saved.add("options", options);
    }

    /** For a profile in which nobody has moved it. */
    public static void place(JsonObject saved, MapPlace place, float width, float height) {
        float size = MapArt.SMALL, left = place.left(width, size), top = place.top(height, size, MapArt.MARGIN);
        boolean right = left + size / 2 > width / 2, low = top + size / 2 > height / 2;
        saved.addProperty("position", (low ? "bottom" : "top") + (right ? "Right" : "Left"));
        saved.addProperty("x", right ? left + size + EDGE - width : left - EDGE);
        saved.addProperty("y", low ? top + size + EDGE - height : top - EDGE);
    }

    public static boolean placed(JsonObject saved) { return saved.has("position") || saved.has("x") || saved.has("y"); }

    private static float number(JsonObject from, String name, float otherwise) {
        try { return from.has(name) ? Float.parseFloat(from.get(name).getAsString()) : otherwise; }
        catch (NumberFormatException unreadable) { return otherwise; }
    }
}
