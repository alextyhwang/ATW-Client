package com.atw.optimalzone.lunar;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Our packages up to v14 put Lunar's Armor Status around the hotbar, but counted leggings and boots from the right edge of the screen. That was right at one width only: at others they
 * lay over the hotbar. Where nobody has moved any of the four, those two now stand as far to the right of the middle as helmet and chestplate do to the left.
 */
public final class ArmorPlaces {
    private static final String[] PIECES = {"HELMET", "CHESTPLATE", "LEGGINGS", "BOOTS"};
    private static final double[][] OLD = {{-116.900085, -19.369507}, {-118.50006, 1.0348701}, {-474.78003, -19.315369}, {-473.78006, 1.6445923}};
    /** Lunar's names: the first counts a piece's left edge from the middle of the screen, the second its right edge. */
    private static final String FROM_LEFT_EDGE = "bottomCenterRight", FROM_RIGHT_EDGE = "bottomCenterLeft", OLD_RIGHT = "bottomRight";

    private ArmorPlaces() {}

    /** What a profile of Lunar's says about the mod, just before Lunar reads it. */
    public static void loading(JsonObject saved) {
        try { repair(saved); }
        catch (RuntimeException strange) { System.out.println("[ATW Overlay] Armor Status keeps its places: " + strange); }
    }

    static boolean repair(JsonObject saved) {
        if (saved == null) return false;
        JsonObject[] pieces = new JsonObject[4];
        for (int i = 0; i < 4; i++) {
            JsonElement piece = saved.get("ARMORSTATUS_" + PIECES[i] + "_CHILD");
            if (piece == null || !piece.isJsonObject()) return false;
            pieces[i] = piece.getAsJsonObject();
            if (!is(pieces[i], "x", OLD[i][0]) || !is(pieces[i], "y", OLD[i][1]) || !pieces[i].has("position") || !pieces[i].get("position").getAsString().equals(i < 2 ? FROM_LEFT_EDGE : OLD_RIGHT)) return false;
        }
        for (int i = 2; i < 4; i++) {
            pieces[i].addProperty("position", FROM_RIGHT_EDGE);
            pieces[i].addProperty("x", -OLD[i - 2][0]);
            pieces[i].addProperty("y", OLD[i - 2][1]);
        }
        return true;
    }

    private static boolean is(JsonObject piece, String name, double value) { return piece.has(name) && Math.abs(piece.get(name).getAsDouble() - value) < 0.001; }
}
