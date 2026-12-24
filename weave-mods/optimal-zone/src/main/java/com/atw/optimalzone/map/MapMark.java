package com.atw.optimalzone.map;

/** A waypoint of Lunar's as the map draws it. The list is read a few times a second, never while drawing. */
public final class MapMark {
    /** Lunar's own object, for editing it. */
    public final Object of;
    public final String name;
    public final char letter;
    /** RGB. */
    public final int color;
    public final double x, y, z;
    /** Where the last frame drew it, and whether that was at the edge or not at all. */
    public float shownX, shownY;
    public boolean shown;

    public MapMark(Object of, String name, int color, double x, double y, double z) {
        this.of = of;
        this.name = name;
        // A dark one could not be told from its outline.
        int shown = color & 0xFFFFFF;
        for (int i = 0; i < 2 && light(shown) < 0.3; i++) shown = MapArt.bright(shown);
        this.color = shown;
        this.x = x;
        this.y = y;
        this.z = z;
        char first = name.isEmpty() ? 'W' : Character.toUpperCase(name.charAt(0));
        letter = MapLetters.has(first) ? first : ' ';
    }

    /** 0 to 1, as the eye sees it. */
    static double light(int rgb) { return ((rgb >> 16 & 255) * 3 + (rgb >> 8 & 255) * 6 + (rgb & 255)) / 2550.0; }

    /** One the pointer is on. */
    public boolean under(float x, float y) {
        return shown && Math.abs(x - shownX) <= MapArt.MARK && Math.abs(y - shownY) <= MapArt.MARK;
    }
}
