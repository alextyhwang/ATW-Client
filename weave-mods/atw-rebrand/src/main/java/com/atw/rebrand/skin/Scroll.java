package com.atw.rebrand.skin;

import org.lwjgl.input.Mouse;

/** A list's position, eased toward where the wheel sent it, and its slim bar. Design pixels. */
final class Scroll {
    private float at, target, limit, grip = Float.NaN;
    private long last = System.nanoTime();

    float at() { return at; }

    void reset() { at = target = 0; }

    void wheel(int amount) { target = clamp(target - amount * 0.9f); }

    /** Glides there; the next measure keeps it inside the list. */
    void to(float place) { target = place; }

    /** Is there at once. */
    void jump(float place) { at = target = place; }

    /** One row for each notch, and always to the top of a row, so none is left cut in half. */
    void wheel(int amount, float row) { if (amount != 0) target = clamp((Math.round(target / row) - Integer.signum(amount)) * row); }

    /** Brings a row into view if it is not. */
    void reveal(float top, float row, float view) {
        if (top < target || top + row > target + view) target = Math.max(0, Math.round((top - (view - row) / 2) / row) * row);
    }

    void by(float distance) { target = clamp(target + distance); }

    /** Call before drawing the list. */
    void measure(float content, float view) {
        limit = Math.max(0, content - view);
        target = clamp(target);
        long now = System.nanoTime();
        float share = 1 - (float) Math.exp(-(now - last) / 45_000_000.0);
        last = now;
        at = Math.abs(target - at) < 0.4f ? target : at + (target - at) * share;
        at = clamp(at);
        // Whole pixels, or every line of text shimmers while it moves.
        at = Math.round(at * Paint.s) / Paint.s;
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
        if (!Float.isNaN(grip)) at = target = clamp((pointer - grip - y) / travel * limit);
        Page.rect(x, y, 6, height, 0xFF19191D);
        Page.rect(x, y + travel * at / limit, 6, thumb, 0xFF000000 | (hovered || !Float.isNaN(grip) ? Theme.accent().top : Theme.accent().middle));
    }

    boolean dragging() { return !Float.isNaN(grip); }
}
