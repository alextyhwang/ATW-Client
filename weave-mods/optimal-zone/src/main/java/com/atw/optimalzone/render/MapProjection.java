package com.atw.optimalzone.render;

/** Orthographic HUD projection shared by the height field and every world marker. */
enum MapProjection {
    FLAT(1, 1, 0),
    CORNER(1.22, 0.80, 0.60),
    EXPANDED(1.35, 0.80, 0.60);

    // Bound the ray and leave room for rotation inside the existing ring caches.
    static final double MAX_RISE = 200;
    final double scale, depth, lift;

    MapProjection(double scale, double depth, double lift) {
        this.scale = scale;
        this.depth = depth;
        this.lift = lift;
    }

    double screenY(double ground, double height) {
        return depth * ground - lift * relief(height);
    }

    // Keep steps and bridges at true scale. Farther floors share the remaining
    // vertical space with a continuous slope, so tall buildings keep their shape.
    static double relief(double height) {
        double h = Math.min(MAX_RISE, Math.abs(height));
        return Math.copySign(Math.min(h, 6) + Math.max(h - 6, 0) * 0.07, height);
    }

    double groundY(double screen) {
        return screen / depth;
    }

    // Preserve the horizontal detection range while keeping edge markers inside the frame.
    float markerFit(float x, float y, float radius, boolean circle) {
        if (this == FLAT) return 1;
        float limit = radius - 11;
        double distance = circle ? Math.sqrt(x * x + y * y) : Math.max(Math.abs(x), Math.abs(y));
        return distance > limit ? (float) (limit / distance) : 1;
    }
}
