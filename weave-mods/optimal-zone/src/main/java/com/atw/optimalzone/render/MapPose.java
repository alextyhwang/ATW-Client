package com.atw.optimalzone.render;

import com.atw.optimalzone.map.MapProjection;

/** Where the map looks from. x, feet, z: the place in its middle. blocks: what one map pixel spans, seen from straight above. */
record MapPose(MapProjection view, double x, double feet, double z, double sin, double cos, double blocks) {
    private double span() { return blocks / view.scale; }

    /**
     * Which point of a map drawn from there shows the place that is at (mapX, mapY) on this one. Walking, jumping and zooming only move and stretch the picture, so this is true for all
     * heights then. After a turn it is true at the height of the feet, and what is higher by h blocks is off by {@link #off}.
     */
    void on(MapPose there, double mapX, double mapY, double[] out) {
        double span = span(), other = there.span();
        double ground = (mapY * span + view.lift * (there.feet - feet)) / view.depth;
        double dx = x - cos * mapX * span + sin * ground - there.x, dz = z - sin * mapX * span - cos * ground - there.z;
        out[0] = (-there.cos * dx - there.sin * dz) / other;
        out[1] = view.depth * (there.sin * dx - there.cos * dz) / other;
    }

    /** How far the top of something that high lands beside its place, in map pixels. */
    double off(MapPose there, double high) { return Math.abs(sin * there.cos - cos * there.sin) * view.lift * Math.abs(high) / span(); }
}
