package com.atw.rebrand.skin;

import java.nio.FloatBuffer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

/**
 * Draws in real pixels. The design is a 1440 x 810 page; {@link #s} is how many
 * real pixels one design pixel takes in this window, as the page itself scales.
 */
final class Paint {
    static final float DESIGN_WIDTH = 1440, DESIGN_HEIGHT = 810;
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    static float s = 1;
    /** Part of {@link #s}: below 1 while the main and game menu draw, which are a step smaller than the design page. */
    private static float notch = 1;
    private static float unit = 1;
    /** Applied to everything drawn while a menu arrives or leaves. */
    static float alpha = 1, lift = 0;

    private Paint() {}

    /** A window of this size for tests that have none: then nothing is drawn, only marked. */
    static float[] pretended;

    static boolean dry() { return pretended != null; }

    static float windowWidth() { return dry() ? pretended[0] : Display.getWidth(); }

    static float windowHeight() { return dry() ? pretended[1] : Display.getHeight(); }

    /** Design x measured from the middle, so wide windows keep the layout centered. */
    static float x(float design) { return windowWidth() / 2 + (design - DESIGN_WIDTH / 2) * s; }

    static float y(float design) { return windowHeight() / 2 + (design - DESIGN_HEIGHT / 2) * s; }

    /** Real pixels per unit of the current matrix. Lunar and Minecraft screens differ. */
    static float unit() {
        MATRIX.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX);
        float model = MATRIX.get(0);
        MATRIX.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, MATRIX);
        float scale = Math.abs(model * MATRIX.get(0)) * windowWidth() / 2f;
        return scale > 0.05f && scale < 64f ? scale : 1f;
    }

    /** Set while the window with the tabs draws or is clicked. Below the design's size it takes the margin around it too, because letters stay as large as they are. */
    private static boolean roomy;
    /** What was drawn where, for the tests; null in the game. */
    static java.util.List<Mark> marks;

    /** Real pixels. what is "text", "button", "switch", "slider" or "icon". */
    record Mark(String what, String words, float x, float y, float width, float height) {}

    static void mark(String what, String words, float x, float y, float width, float height) { if (marks != null) marks.add(new Mark(what, words, x, y, width, height)); }

    static void roomy(boolean on) {
        roomy = on;
        measure();
    }

    static float scale(float width, float height, boolean window) {
        float page = Math.min(width / DESIGN_WIDTH, height / DESIGN_HEIGHT);
        return Math.max(0.35f, window && page < 1 ? Math.max(page, Math.min(1, Math.min(width / 1136, height / 696))) : page);
    }

    static void measure() { s = notch * scale(windowWidth(), windowHeight(), roomy); }

    static float notch() { return notch; }

    /** The scale without the notch, as the loading screen has it. */
    static float full() { return s / notch; }

    /** Runs a painter with everything this much smaller around the window's middle and corners. */
    static void at(float size, Runnable painter) {
        float was = notch;
        notch = size;
        measure();
        try { painter.run(); }
        finally { notch = was; measure(); }
    }

    /** Switches the current matrix to real pixels and returns how many made one unit. */
    static float open() {
        measure();
        unit = unit();
        GlStateManager.pushMatrix();
        GlStateManager.scale(1 / unit, 1 / unit, 1);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableAlpha();
        return unit;
    }

    static void close() {
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.popMatrix();
    }

    // ---- Shapes. Call between begin() and end(); they go out as one batch. ----

    static void begin() {
        if (dry()) return;
        GlStateManager.disableTexture2D();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        Tessellator.getInstance().getWorldRenderer().begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
    }

    static void end() {
        if (dry()) return;
        Tessellator.getInstance().draw();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.enableTexture2D();
        GlStateManager.color(1, 1, 1, 1);
    }

    static void rect(float x, float y, float width, float height, int argb) { gradient(x, y, width, height, argb, argb); }

    /** Edges snap to whole pixels, as a browser does. */
    static void gradient(float x, float y, float width, float height, int top, int bottom) {
        float left = Math.round(x), up = Math.round(y), right = Math.round(x + width), down = Math.round(y + height);
        if (right <= left || down <= up) return;
        quad(left, up, right, down, top, top, bottom, bottom);
    }

    static void outline(float x, float y, float width, float height, float line, int argb) {
        rect(x, y, width, line, argb);
        rect(x, y + height - line, width, line, argb);
        rect(x, y + line, line, height - 2 * line, argb);
        rect(x + width - line, y + line, line, height - 2 * line, argb);
    }

    /** CSS box-shadow: a rectangle blurred by a Gaussian whose deviation is half the blur. */
    static void softShadow(float x, float y, float width, float height, float blur, int argb) {
        float deviation = Math.max(0.5f, blur / 2);
        mesh(steps(x - 3 * deviation, x + width + 3 * deviation, 6 * deviation, deviation / 2),
                steps(y - 3 * deviation, y + height + 3 * deviation, 6 * deviation, deviation / 2), x, y, width, height, deviation, argb, false);
    }

    /** CSS inset box-shadow without an offset. */
    static void innerGlow(float x, float y, float width, float height, float blur, float spread, int argb) {
        float deviation = Math.max(0.5f, blur / 2), band = spread + 3 * deviation;
        mesh(steps(x, x + width, band, deviation / 2), steps(y, y + height, band, deviation / 2),
                x + spread, y + spread, width - 2 * spread, height - 2 * spread, deviation, argb, true);
    }

    /** Fine steps near both ends, one long step between them. */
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

    /** Cumulative normal distribution (Abramowitz and Stegun 26.2.17). */
    private static float normal(float z) {
        double t = 1 / (1 + 0.2316419 * Math.abs(z));
        double tail = 0.3989423 * Math.exp(-z * z / 2) * t * (0.3193815 + t * (-0.3565638 + t * (1.781478 + t * (-1.821256 + t * 1.330274))));
        return (float) (z > 0 ? 1 - tail : tail);
    }

    private static void quad(float left, float up, float right, float down, int leftTop, int rightTop, int rightBottom, int leftBottom) {
        if (dry()) return;
        WorldRenderer out = Tessellator.getInstance().getWorldRenderer();
        vertex(out, right, up, rightTop);
        vertex(out, left, up, leftTop);
        vertex(out, left, down, leftBottom);
        vertex(out, right, down, rightBottom);
    }

    private static void vertex(WorldRenderer out, float x, float y, int argb) {
        out.pos(x, y + lift, 0).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, Math.round((argb >>> 24) * alpha)).endVertex();
    }

    /** Rows of '#' cells, each cell in real pixels. */
    static void cells(String[] rows, float x, float y, float cell, int argb) {
        for (int row = 0; row < rows.length; row++) {
            int end = row;
            while (end + 1 < rows.length && rows[end + 1].equals(rows[row])) end++;
            for (int from = 0; from < rows[row].length(); from++) {
                if (rows[row].charAt(from) != '#') continue;
                int to = from;
                while (to < rows[row].length() && rows[row].charAt(to) == '#') to++;
                // Shared edges come from the same sum, or rounding can leave a hairline between rows.
                float left = Math.round(x + from * cell), up = Math.round(y + row * cell), right = Math.round(x + to * cell), down = Math.round(y + (end + 1) * cell);
                if (right > left && down > up) quad(left, up, right, down, argb, argb, argb, argb);
                from = to;
            }
            row = end;
        }
    }

    // ---- Textures ----

    static void texture(int id, float x, float y, float width, float height, float u0, float v0, float u1, float v1, int argb) {
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(id);
        GlStateManager.color((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f * alpha);
        y += lift;
        WorldRenderer out = Tessellator.getInstance().getWorldRenderer();
        out.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        out.pos(x, y + height, 0).tex(u0, v1).endVertex();
        out.pos(x + width, y + height, 0).tex(u1, v1).endVertex();
        out.pos(x + width, y, 0).tex(u1, v0).endVertex();
        out.pos(x, y, 0).tex(u0, v0).endVertex();
        Tessellator.getInstance().draw();
        GlStateManager.color(1, 1, 1, 1);
    }

    // ---- Colors ----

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
