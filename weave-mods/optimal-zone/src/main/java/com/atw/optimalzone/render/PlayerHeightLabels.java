package com.atw.optimalzone.render;

import org.lwjgl.opengl.GL11;

import java.util.Arrays;

/** Small, untextured HUD labels. Coordinates are relative to the map center. */
final class PlayerHeightLabels {
    // One bit per four HUD pixels, covering the largest (252 px) viewport.
    private final long[] occupied = new long[64];
    private boolean expanded;
    private float radius;
    private int left, top;

    void begin(boolean expanded, float radius) {
        this.expanded = expanded;
        this.radius = radius;
        Arrays.fill(occupied, 0);
        reserve(0, 0);
    }

    void reserve(float x, float y) {
        occupy(x - 5, y - 5, x + 5, y + 5, false);
    }

    private static int cell(float p) {
        return Math.max(0, Math.min(63, (int) ((p + 128) * 0.25F)));
    }

    private boolean occupy(float x0, float y0, float x1, float y1, boolean check) {
        long mask = (-1L << cell(x0)) & (-1L >>> (63 - cell(x1)));
        int start = cell(y0), end = cell(y1);
        if (check) {
            for (int i = start; i <= end; i++) if ((occupied[i] & mask) != 0) return false;
        }
        for (int i = start; i <= end; i++) occupied[i] |= mask;
        return true;
    }

    private boolean place(int x, int y, int width) {
        int dx = Math.max(Math.abs(x), Math.abs(x + width));
        int dy = Math.max(Math.abs(y), Math.abs(y + 7));
        if (expanded ? dx * dx + dy * dy > radius * radius : Math.max(dx, dy) > radius) return false;
        if (!occupy(x, y, x + width - 1, y + 6, true)) return false;
        left = x;
        top = y;
        return true;
    }

    boolean layout(float x, float y, int width, boolean above) {
        int cx = Math.round(x), cy = Math.round(y);
        int middle = cx - width / 2;
        return place(middle, cy + (above ? -16 : 9), width)
                || place(cx + 9, cy - 3, width)
                || place(cx - 9 - width, cy - 3, width)
                || place(middle, cy + (above ? 9 : -16), width);
    }

    static int blocks(double playerY, double localY, boolean expanded) {
        if (expanded) return (int) Math.floor(playerY);
        double delta = playerY - localY;
        return (int) Math.copySign(Math.floor(Math.abs(delta) + 0.5), delta);
    }

    // 3x5 glyphs, one octal digit per row. Draw all markers in one quad batch
    // without invoking FontRenderer or changing Minecraft's cached GL state.
    private static final int[] DIGITS = {075557, 026227, 071747, 071717, 055711,
            074717, 074757, 071222, 075757, 075717};
    private static final int Y = 055722, MINUS = 000700;

    void draw(float centerX, float centerY, float x, float y, double playerY,
              double localY, OverlayColorResolver.Color color) {
        int value = blocks(playerY, localY, expanded);
        if (!expanded && value == 0) return;
        int direction = expanded ? blocks(playerY, localY, false) : value;
        long magnitude = Math.abs((long) value);
        int divisor = 1, width = 9;
        while (divisor <= magnitude / 10) {
            divisor *= 10;
            width += 4;
        }
        if (direction != 0) width += expanded ? 6 : 2;
        if (expanded && value < 0) width += 4;
        if (!layout(x, y, width, direction >= 0)) return;

        float px = centerX + left, py = centerY + top;
        GL11.glColor4f(0.025F, 0.035F, 0.06F, 0.90F);
        quad(px, py, width, 7);
        px++;
        py++;
        if (direction != 0) {
            GL11.glColor4f(color.red, color.green, color.blue, 1);
            quad(px + 2, py, 1, 5);
            quad(px + 1, py + (direction > 0 ? 1 : 3), 3, 1);
            quad(px, py + 2, 5, 1);
            px += 6;
        }
        GL11.glColor4f(1, 1, 1, 1);
        if (expanded) {
            glyph(px, py, Y);
            px += 4;
            if (value < 0) {
                glyph(px, py, MINUS);
                px += 4;
            }
        }
        for (; divisor > 0; divisor /= 10, px += 4) glyph(px, py, DIGITS[(int) (magnitude / divisor % 10)]);
    }

    private static void glyph(float x, float y, int bits) {
        for (int row = 4; row >= 0; row--, bits >>>= 3) {
            int line = bits & 7;
            if (line == 0) continue;
            if (line == 5) {
                quad(x, y + row, 1, 1);
                quad(x + 2, y + row, 1, 1);
            } else {
                quad(x + Integer.numberOfLeadingZeros(line) - 29, y + row, Integer.bitCount(line), 1);
            }
        }
    }

    private static void quad(float x, float y, int width, int height) {
        GL11.glVertex2f(x, y);
        GL11.glVertex2f(x + width, y);
        GL11.glVertex2f(x + width, y + height);
        GL11.glVertex2f(x, y + height);
    }
}
