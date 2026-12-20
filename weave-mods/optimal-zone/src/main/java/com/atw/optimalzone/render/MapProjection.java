package com.atw.optimalzone.render;

/** Orthographic HUD projection shared by the height field and every world marker. */
enum MapProjection {
    FLAT(1, 1, 0),
    CORNER(1.20, 0.80, 0.60),
    EXPANDED(1.35, 0.80, 0.60);

    // Bound the ray and leave room for rotation inside the existing ring caches.
    static final double MAX_RISE = 10;
    final double scale, depth, lift;

    MapProjection(double scale, double depth, double lift) {
        this.scale = scale;
        this.depth = depth;
        this.lift = lift;
    }

    double screenY(double ground, double height) {
        return depth * ground - lift * Math.max(-MAX_RISE, Math.min(MAX_RISE, height));
    }

    double groundY(double screen) {
        return screen / depth;
    }

    // Preserve the horizontal detection range while keeping edge markers inside the frame.
    float markerFit(float x, float y, float radius, boolean circle) {
        if (this == FLAT) return 1;
        float limit = radius - 9;
        double distance = circle ? Math.sqrt(x * x + y * y) : Math.max(Math.abs(x), Math.abs(y));
        return distance > limit ? (float) (limit / distance) : 1;
    }
}
