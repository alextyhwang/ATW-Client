package com.atw.optimalzone.map;

/** Orthographic HUD projection shared by the height field and every world marker. */
public enum MapProjection {
    FLAT(1, 1, 0),
    CORNER(1.22, 0.80, 0.60),
    EXPANDED(1.35, 0.80, 0.60);

    public final double scale, depth, lift;

    MapProjection(double scale, double depth, double lift) {
        this.scale = scale;
        this.depth = depth;
        this.lift = lift;
    }

    public double screenY(double ground, double height) {
        return depth * ground - lift * height;
    }

    public double groundY(double screen) {
        return screen / depth;
    }

    /** How many blocks away the farthest place on a map is. radius is half of its side in map pixels, blocks is what one of them spans. */
    public int sight(double radius, double blocks) {
        return (int) Math.ceil(radius * blocks / scale / depth);
    }

    // Preserve the horizontal detection range while keeping edge markers inside the frame.
    public float markerFit(float x, float y, float radius, boolean circle) {
        if (this == FLAT) return 1;
        float limit = radius - 11;
        double distance = circle ? Math.sqrt(x * x + y * y) : Math.max(Math.abs(x), Math.abs(y));
        return distance > limit ? (float) (limit / distance) : 1;
    }
}
