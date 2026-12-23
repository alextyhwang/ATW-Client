package com.atw.modern.game;

import com.atw.optimalzone.map.MapSheet;

/** A texture of the map in this Minecraft, sent in parts. */
public final class Sheet implements MapSheet {
    private final Pixels pixels;
    private final int[] data;

    public Sheet(String name, int width, int height) {
        pixels = new Pixels("map_" + name, width, height);
        data = new int[width * height];
    }

    /** As the canvas names it. */
    public Object id() {
        return pixels.id;
    }

    @Override
    public int[] data() {
        return data;
    }

    @Override
    public void upload(int x, int y, int width, int height) {
        pixels.part(data, x, y, width, height);
    }
}
