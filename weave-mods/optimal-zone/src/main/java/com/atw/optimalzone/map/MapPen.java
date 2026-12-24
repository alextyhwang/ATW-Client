package com.atw.optimalzone.map;

/** Draws plain shapes over the map. Four corners in order; a triangle repeats its last one. */
public interface MapPen {
    void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb);

    default void rect(float left, float top, float right, float bottom, int argb) {
        quad(left, bottom, right, bottom, right, top, left, top, argb);
    }

    /** Shapes that always look the same around their place. A pen may keep them under their key and only move them. */
    default void stamp(long key, float x, float y, Stamp shapes) {
        shapes.draw(this, x, y);
    }

    interface Stamp {
        void draw(MapPen pen, float x, float y);
    }

    default void triangle(float x1, float y1, float x2, float y2, float x3, float y3, int argb) {
        quad(x1, y1, x2, y2, x3, y3, x3, y3, argb);
    }
}
