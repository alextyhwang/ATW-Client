package com.atw.rebrand.skin;

import org.lwjgl.input.Mouse;

/** A list's position and its slim bar. It eases to where a notch of the wheel sent it, and follows fingers on a trackpad at once. Design pixels. */
final class Scroll {
    private float at, target, limit, shown, grip = Float.NaN;
    private long last = System.nanoTime();

    /** Whole real pixels, or every line of text shimmers while it moves. */
    float at() { return shown; }

    void reset() { at = target = shown = 0; }

    void wheel(int amount) {
        if (Wheel.follows()) follow();
        else target = clamp(target - amount * 0.9f);
    }

    /** One row for each notch, and always to the top of a row, so none is left cut in half. */
    void wheel(int amount, float row) {
        if (Wheel.follows()) follow();
        else if (amount != 0) target = clamp((Math.round(target / row) - Integer.signum(amount)) * row);
    }

    private void follow() {
        float before = target;
        target = clamp(target - Wheel.distance(this));
        // What is left of an easing goes on beside it.
        at = clamp(at + target - before);
    }

    /** Brings a row into view if it is not. */
    void reveal(float top, float row, float view) {
        if (top < target || top + row > target + view) target = Math.max(0, Math.round((top - (view - row) / 2) / row) * row);
    }

    /** Goes there, as far as a list of this length allows. */
    void to(float top, float content, float view) { target = Math.max(0, Math.min(top, content - view)); }

    void by(float distance) { target = clamp(target + distance); }

    /** Call before drawing the list. */
    void measure(float content, float view) { measure(content, view, System.nanoTime()); }

    void measure(float content, float view, long now) {
        limit = Math.max(0, content - view);
        target = clamp(target);
        float share = 1 - (float) Math.exp(-(now - last) / 45_000_000.0);
        last = now;
        at = clamp(Math.abs(target - at) * Paint.s < 0.3f ? target : at + (target - at) * share);
        if (at != target) Wheel.keep();
        // A row on exactly half a pixel would be rounded up in one frame and down in the next, so none is.
        shown = (Math.round(at * Paint.s) + 0.02f) / Paint.s;
    }

    private float clamp(float value) { return Math.max(0, Math.min(limit, value)); }

    /** Sits in the panel's margin, so the list keeps the design's width. */
    void bar(float x, float y, float height) {
        if (limit <= 0) { grip = Float.NaN; return; }
        float thumb = Math.max(36, height * height / (height + limit)), travel = height - thumb, top = y + travel * at / limit;
        float pointer = (Page.mouseY - Paint.y(0)) / Paint.s;
        boolean hovered = Page.area(x - 5, y, 16, height, button -> {
            grip = pointer >= top && pointer < top + thumb ? pointer - top : thumb / 2;
        });
        if (!Mouse.isButtonDown(0)) grip = Float.NaN;
        if (dragging()) { at = target = clamp((pointer - grip - y) / travel * limit); Wheel.keep(); }
        Page.rect(x, y, 6, height, 0xFF19191D);
        Page.rect(x, y + travel * at / limit, 6, thumb, 0xFF000000 | (hovered || dragging() ? Theme.accent().top : Theme.accent().middle));
    }

    boolean dragging() { return !Float.isNaN(grip); }
}
