package com.atw.rebrand.look;

import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft's player and cape as plain boxes, for the game's page and the launcher's. One unit is one
 * skin pixel: x runs to the viewer's right, y down from the top of the head, z toward the viewer.
 */
public final class Body {
    /** Four corners as x, y, z, u, v, and the direction the side faces. u and v count texture pixels. */
    public record Side(float[][] corners, float nx, float ny, float nz) {}

    public static final float TALL = 32;
    private static final double LEAN = Math.toRadians(11);

    private Body() {}

    /** Head, body, arms and legs; outer is the second layer of the skin around them. */
    public static List<Side> player(boolean slim, boolean outer) {
        List<Side> out = new ArrayList<>();
        int arm = slim ? 3 : 4;
        float grow = outer ? 0.25f : 0, shoulder = slim ? 8.5f : 8;
        box(out, outer ? 32 : 0, 0, 8, 8, 8, -4, 0, -4, outer ? 0.5f : 0);
        box(out, 16, outer ? 32 : 16, 8, 12, 4, -4, 8, -2, grow);
        // The player's right side is on the viewer's left.
        box(out, 40, outer ? 32 : 16, arm, 12, 4, -4 - arm, shoulder, -2, grow);
        box(out, outer ? 48 : 32, 48, arm, 12, 4, 4, shoulder, -2, grow);
        box(out, 0, outer ? 32 : 16, 4, 12, 4, -4, 20, -2, grow);
        box(out, outer ? 0 : 16, 48, 4, 12, 4, 0, 20, -2, grow);
        return out;
    }

    /** Hangs from the shoulders with its front turned outwards, a little away from the back. */
    public static List<Side> cape() {
        List<Side> flat = new ArrayList<>(), out = new ArrayList<>();
        box(flat, 0, 0, 10, 16, 1, -5, 0, 0, 0);
        float cos = (float) Math.cos(LEAN), sin = (float) Math.sin(LEAN);
        for (Side side : flat) {
            float[][] corners = new float[4][];
            for (int i = 0; i < 4; i++) {
                float[] c = side.corners[i];
                float z = -c[2];
                corners[i] = new float[]{-c[0], 8 + c[1] * cos + z * sin, -2 + z * cos - c[1] * sin, c[3], c[4]};
            }
            out.add(new Side(corners, -side.nx, side.ny * cos - side.nz * sin, -side.nz * cos - side.ny * sin));
        }
        return out;
    }

    /** One box with Minecraft's texture layout, its first texture pixel at u, v and its least corner at x, y, z. */
    private static void box(List<Side> out, float u, float v, float w, float h, float d, float x, float y, float z, float grow) {
        float x0 = x - grow, x1 = x + w + grow, y0 = y - grow, y1 = y + h + grow, z0 = z - grow, z1 = z + d + grow;
        side(out, 0, 0, 1, u + d, v + d, w, h, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        side(out, 0, 0, -1, u + 2 * d + w, v + d, w, h, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        side(out, -1, 0, 0, u, v + d, d, h, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        side(out, 1, 0, 0, u + d + w, v + d, d, h, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        side(out, 0, -1, 0, u + d, v, w, d, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        side(out, 0, 1, 0, u + d + w, v, w, d, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
    }

    private static void side(List<Side> out, float nx, float ny, float nz, float u, float v, float w, float h, float... at) {
        float[] us = {u, u + w, u + w, u}, vs = {v, v, v + h, v + h};
        float[][] corners = new float[4][];
        for (int i = 0; i < 4; i++) corners[i] = new float[]{at[3 * i], at[3 * i + 1], at[3 * i + 2], us[i], vs[i]};
        out.add(new Side(corners, nx, ny, nz));
    }

    /** How bright a side is, from 0 to 1, once turned; the light comes from the viewer's upper left. */
    public static float light(float nx, float ny, float nz) { return Math.min(1, 0.6f + 0.46f * Math.max(0, -0.3f * nx - 0.45f * ny + 0.84f * nz)); }
}
