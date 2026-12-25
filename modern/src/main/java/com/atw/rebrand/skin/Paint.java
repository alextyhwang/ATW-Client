package com.atw.rebrand.skin;

import com.atw.modern.game.Batch;
import com.atw.modern.game.Canvas;
import com.atw.modern.old.Display;
import com.atw.modern.old.Minecraft;
import com.atw.modern.old.Textures;

/**
 * The drawing layer under the shared pages, for every version but 1.8.9. Same calls, sizes and
 * formulas as weave-mods/atw-rebrand's Paint; only the way to the screen differs.
 */
final class Paint {
    static final float DESIGN_WIDTH = 1440, DESIGN_HEIGHT = 810;
    static float s = 1;
    /** Applied to everything drawn while a menu arrives or leaves. */
    static float alpha = 1, lift = 0;
    private static final Batch BATCH = new Batch(), PICTURE = new Batch();

    private Paint() {}

    /** A window of this size for tests: then nothing is drawn, only marked. */
    static float[] pretended;

    /** Real pixels for a point of the screen the window is on: 2 on a MacBook, 1 elsewhere. A test names it behind its window, or with -Datw.pointScale in a game. */
    static float screen() { return dry() ? pretended.length > 2 ? pretended[2] : 1 : Display.scale(); }

    static boolean dry() { return pretended != null; }

    static float windowWidth() { return dry() ? pretended[0] : Display.getWidth(); }

    static float windowHeight() { return dry() ? pretended[1] : Display.getHeight(); }

    /** Real pixels in one GUI pixel, of which everything is made; the design has two for each. */
    static float cell() { return 2 * s; }

    /** The nearest whole GUI pixel. */
    static float whole(float real) { return Math.round(real / cell()) * cell(); }

    /** Design x measured from the middle, so wide windows keep the layout centered. Always on a whole GUI pixel, whatever the words before it measure. */
    static float x(float design) { return (float) Math.floor(windowWidth() / 2) + whole((design - DESIGN_WIDTH / 2) * s); }

    /** The same for what moves, such as the handle of a slider. */
    static float loose(float design) { return (float) Math.floor(windowWidth() / 2) + (design - DESIGN_WIDTH / 2) * s; }

    /** A list that moves stands on whole real pixels, so this does not round. */
    static float y(float design) { return (float) Math.floor(windowHeight() / 2) + (design - DESIGN_HEIGHT / 2) * s; }

    /** The other way round, for the pointer. */
    static float design(float real, boolean across) { return (real - (float) Math.floor((across ? windowWidth() : windowHeight()) / 2)) / s + (across ? DESIGN_WIDTH : DESIGN_HEIGHT) / 2; }

    /** What was drawn where, for the tests; null in the game. */
    static java.util.List<Mark> marks;
    /** The edges of every rectangle, left, top, right and bottom, for the test that all are on whole GUI pixels. */
    static java.util.List<float[]> edges;

    /** Real pixels. what is "text", "button", "switch", "slider" or "icon". */
    record Mark(String what, String words, float x, float y, float width, float height) {}

    static void mark(String what, String words, float x, float y, float width, float height) { if (marks != null) marks.add(new Mark(what, words, x, y, width, height)); }

    static void measure() { s = Room.measure(windowWidth(), windowHeight(), screen()) / 2f; }

    /** Switches to real pixels. Returns the game's interface scale. */
    static float open() {
        measure();
        if (dry()) return 1;
        float unit = (float) Canvas.scale();
        Minecraft.canvas.push();
        Minecraft.canvas.scale(1 / unit, 1 / unit);
        return unit;
    }

    /** Between open and close a painter may take another size, as buttons on Minecraft's screens do. It ends here, or the next page would be laid out with it. */
    static void close() {
        measure();
        if (!dry()) Minecraft.canvas.pop();
    }

    static void begin() { BATCH.clear(); }

    static void end() {
        if (dry()) return;
        if (elsewhere == null) Minecraft.canvas.draw(BATCH, null);
        else elsewhere.accept(BATCH);
    }

    private static java.util.function.Consumer<Batch> elsewhere;

    /** Sends the shapes that painter draws to a picture instead of the screen. */
    static void into(java.util.function.Consumer<Batch> picture, Runnable painter) {
        elsewhere = picture;
        try { painter.run(); }
        finally { elsewhere = null; }
    }

    static void rect(float x, float y, float width, float height, int argb) { gradient(x, y, width, height, argb, argb); }

    static void gradient(float x, float y, float width, float height, int top, int bottom) {
        float left = Math.round(x), up = Math.round(y), right = Math.round(x + width), down = Math.round(y + height);
        if (edges != null) edges.add(new float[] {x, y, x + width, y + height});
        quad(left, up, right, down, top, top, bottom, bottom);
    }

    static void outline(float x, float y, float width, float height, float line, int argb) {
        rect(x, y, width, line, argb);
        rect(x, y + height - line, width, line, argb);
        rect(x, y + line, line, height - 2 * line, argb);
        rect(x + width - line, y + line, line, height - 2 * line, argb);
    }

    static void softShadow(float x, float y, float width, float height, float blur, int argb) {
        float deviation = Math.max(0.5f, blur / 2);
        mesh(steps(x - 3 * deviation, x + width + 3 * deviation, 6 * deviation, deviation / 2),
                steps(y - 3 * deviation, y + height + 3 * deviation, 6 * deviation, deviation / 2), x, y, width, height, deviation, argb, false);
    }

    static void innerGlow(float x, float y, float width, float height, float blur, float spread, int argb) {
        float deviation = Math.max(0.5f, blur / 2), band = spread + 3 * deviation;
        mesh(steps(x, x + width, band, deviation / 2), steps(y, y + height, band, deviation / 2),
                x + spread, y + spread, width - 2 * spread, height - 2 * spread, deviation, argb, true);
    }

    private static float[] steps(float from, float to, float band, float step) {
        int count = Math.max(1, (int) Math.ceil(Math.min(band, (to - from) / 2) / step));
        float reach = Math.min(band, (to - from) / 2);
        float[] out = new float[2 * count + 2];
        for (int i = 0; i <= count; i++) {
            out[i] = from + reach * i / count;
            out[out.length - 1 - i] = to - reach * i / count;
        }
        return out;
    }

    private static void mesh(float[] xs, float[] ys, float x, float y, float width, float height, float deviation, int argb, boolean inverse) {
        float[] across = new float[xs.length], down = new float[ys.length];
        for (int i = 0; i < xs.length; i++) across[i] = covered(xs[i], x, x + width, deviation);
        for (int i = 0; i < ys.length; i++) down[i] = covered(ys[i], y, y + height, deviation);
        for (int j = 0; j + 1 < ys.length; j++) for (int i = 0; i + 1 < xs.length; i++) {
            if (xs[i + 1] <= xs[i] || ys[j + 1] <= ys[j]) continue;
            int a = faded(argb, across[i] * down[j], inverse), b = faded(argb, across[i + 1] * down[j], inverse),
                    c = faded(argb, across[i + 1] * down[j + 1], inverse), d = faded(argb, across[i] * down[j + 1], inverse);
            if ((a | b | c | d) >>> 24 != 0) quad(xs[i], ys[j], xs[i + 1], ys[j + 1], a, b, c, d);
        }
    }

    private static int faded(int argb, float amount, boolean inverse) {
        return Math.round((argb >>> 24) * (inverse ? 1 - amount : amount)) << 24 | argb & 0xFFFFFF;
    }

    static float covered(float at, float from, float to, float deviation) {
        return normal((at - from) / deviation) - normal((at - to) / deviation);
    }

    private static float normal(float z) {
        double t = 1 / (1 + 0.2316419 * Math.abs(z));
        double tail = 0.3989423 * Math.exp(-z * z / 2) * t * (0.3193815 + t * (-0.3565638 + t * (1.781478 + t * (-1.821256 + t * 1.330274))));
        return (float) (z > 0 ? 1 - tail : tail);
    }

    private static int seen(int argb) { return alpha >= 1 ? argb : Math.round((argb >>> 24) * alpha) << 24 | argb & 0xFFFFFF; }

    private static void quad(float left, float up, float right, float down, int leftTop, int rightTop, int rightBottom, int leftBottom) {
        BATCH.quad(left, up + lift, right, down + lift, seen(leftTop), seen(rightTop), seen(rightBottom), seen(leftBottom));
    }

    static void cells(String[] rows, float x, float y, float cell, int argb) {
        for (int row = 0; row < rows.length; row++) {
            int end = row;
            while (end + 1 < rows.length && rows[end + 1].equals(rows[row])) end++;
            for (int from = 0; from < rows[row].length(); from++) {
                if (rows[row].charAt(from) != '#') continue;
                int to = from;
                while (to < rows[row].length() && rows[row].charAt(to) == '#') to++;
                float left = Math.round(x + from * cell), up = Math.round(y + row * cell), right = Math.round(x + to * cell), down = Math.round(y + (end + 1) * cell);
                if (right > left && down > up) quad(left, up, right, down, argb, argb, argb, argb);
                from = to;
            }
            row = end;
        }
    }

    static void texture(int id, float x, float y, float width, float height, float u0, float v0, float u1, float v1, int argb) {
        Object name = dry() ? null : Textures.name(id);
        if (name == null) return;
        PICTURE.clear();
        PICTURE.picture(x, y + lift, x + width, y + height + lift, u0, v0, u1, v1, seen(argb));
        Minecraft.canvas.draw(PICTURE, name);
    }

    static int mix(int a, int b, float t) {
        int result = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int from = a >>> shift & 255, to = b >>> shift & 255;
            result |= Math.round(from + (to - from) * t) << shift;
        }
        return result;
    }

    static int brighten(int argb, float light) {
        int result = argb & 0xFF000000;
        for (int shift = 0; shift < 24; shift += 8) result |= Math.min(255, Math.round((argb >> shift & 255) * light)) << shift;
        return result;
    }
}
