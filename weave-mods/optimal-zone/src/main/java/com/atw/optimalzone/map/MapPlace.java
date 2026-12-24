package com.atw.optimalzone.map;

import java.util.List;

/**
 * Where the small map is: in a corner, or where the player dragged it. A dragged map keeps its share of the free room, so it stays
 * on the screen in every window. Lengths are interface pixels.
 */
public final class MapPlace {
    public static final List<String> CORNERS = List.of("Top left", "Top right", "Bottom left", "Bottom right");
    public static final int OWN = 4;
    /** How close to an edge or the middle the map jumps there. */
    private static final float SNAP = 6;
    /** One of CORNERS, or OWN. x and y are for OWN: 0 is the left or upper edge, 1 the right or lower one. */
    public int corner;
    public float x, y;

    public MapPlace(int corner, float x, float y) {
        this.corner = corner < 0 || corner > OWN ? 0 : corner;
        this.x = share(x);
        this.y = share(y);
    }

    private static float share(float value) { return value >= 0 ? Math.min(1, value) : 0; }

    public String name() { return corner == OWN ? "Your own" : CORNERS.get(corner); }

    public float left(float width, float size) {
        float room = Math.max(0, width - size);
        return corner == OWN ? x * room : Math.min(room, corner % 2 == 0 ? MapArt.MARGIN : Math.max(0, room - MapArt.MARGIN));
    }

    /** above is what the upper corners leave free. */
    public float top(float height, float size, float above) {
        float room = Math.max(0, height - size);
        return corner == OWN ? y * room : Math.min(room, corner < 2 ? above : Math.max(0, room - MapArt.MARGIN));
    }

    public void drag(float left, float top, float width, float height, float size) {
        corner = OWN;
        x = snapped(left, Math.max(0, width - size));
        y = snapped(top, Math.max(0, height - size));
    }

    private static float snapped(float at, float room) {
        if (room == 0) return 0;
        for (float line : new float[] {MapArt.MARGIN, room / 2, room - MapArt.MARGIN}) if (Math.abs(at - line) <= SNAP) at = line;
        return share(Math.max(0, at) / room);
    }
}
