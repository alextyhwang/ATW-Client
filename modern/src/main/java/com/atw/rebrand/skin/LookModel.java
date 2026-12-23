package com.atw.rebrand.skin;

import com.atw.modern.game.Pixels;
import com.atw.modern.old.Minecraft;
import com.atw.modern.old.Textures;
import com.atw.modern.game.Batch;
import com.atw.rebrand.look.Body;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;

/** Draws {@link Body} into a picture on the processor: no renderer of any version has to know about it. */
final class LookModel {
    private static final List<Body.Side> CLASSIC_INNER = Body.player(false, false), CLASSIC_OUTER = Body.player(false, true),
            SLIM_INNER = Body.player(true, false), SLIM_OUTER = Body.player(true, true), CAPE = Body.cape();
    private static final Batch BATCH = new Batch();
    private static Pixels picture;
    private static int[] colors;
    private static float[] depths;
    private static String drawn = "";

    private LookModel() {}

    static void draw(int skin, boolean slim, int cape, float x, float y, float scale, float yaw, float pitch) {
        int width = (int) Math.ceil(26 * scale) + 2, height = (int) Math.ceil(42 * scale) + 2;
        if (picture == null || picture.width != width || picture.height != height) {
            if (picture != null) picture.drop();
            picture = new Pixels("ui/player", width, height);
            colors = new int[width * height];
            depths = new float[width * height];
            drawn = "";
        }
        String wanted = skin + " " + slim + " " + cape + " " + Math.round(yaw * 4);
        if (!wanted.equals(drawn)) {
            drawn = wanted;
            Arrays.fill(colors, 0);
            Arrays.fill(depths, -Float.MAX_VALUE);
            BufferedImage look = Textures.image(skin), back = cape == 0 ? null : Textures.image(cape);
            if (look != null) sides(slim ? SLIM_INNER : CLASSIC_INNER, look, 64, scale, yaw, pitch);
            if (back != null) sides(CAPE, back, 32, scale, yaw, pitch);
            if (look != null) sides(slim ? SLIM_OUTER : CLASSIC_OUTER, look, 64, scale, yaw, pitch);
            picture.fill(colors);
        }
        float left = Math.round(x - width / 2f), top = Math.round(y - height / 2f);
        BATCH.clear();
        BATCH.picture(left, top, left + width, top + height, 0, 0, 1, 1, 0xFFFFFFFF);
        Minecraft.canvas.draw(BATCH, picture.id);
    }

    private static void sides(List<Body.Side> sides, BufferedImage texture, float tall, float scale, float yaw, float pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b);
        int width = picture.width, height = picture.height, wide = texture.getWidth(), high = texture.getHeight();
        int[] from = texture.getRGB(0, 0, wide, high, null, 0, wide);
        for (Body.Side side : sides) {
            float nz = side.nz() * ca - side.nx() * sa, nx = side.nx() * ca + side.nz() * sa, ny = side.ny() * cb + nz * sb;
            nz = nz * cb - side.ny() * sb;
            float light = Body.light(nx, ny, nz);
            float[][] at = new float[4][];
            for (int i = 0; i < 4; i++) {
                float[] c = side.corners()[i];
                float px = c[0] * ca + c[2] * sa, pz = c[2] * ca - c[0] * sa, py = c[1] - Body.TALL / 2;
                at[i] = new float[]{width / 2f + px * scale, height / 2f + (py * cb + pz * sb) * scale, pz * cb - py * sb};
            }
            // Every side is a parallelogram: a corner and two edges.
            float ex = at[1][0] - at[0][0], ey = at[1][1] - at[0][1], fx = at[3][0] - at[0][0], fy = at[3][1] - at[0][1], area = ex * fy - ey * fx;
            if (Math.abs(area) < 0.5f) continue;
            float u0 = side.corners()[0][3], v0 = side.corners()[0][4], du = side.corners()[1][3] - u0, dv = side.corners()[3][4] - v0;
            int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, x2 = 0, y2 = 0;
            for (float[] p : at) {
                x1 = Math.min(x1, (int) Math.floor(p[0]));
                y1 = Math.min(y1, (int) Math.floor(p[1]));
                x2 = Math.max(x2, (int) Math.ceil(p[0]));
                y2 = Math.max(y2, (int) Math.ceil(p[1]));
            }
            for (int y = Math.max(0, y1); y < Math.min(height, y2); y++) for (int x = Math.max(0, x1); x < Math.min(width, x2); x++) {
                float qx = x + 0.5f - at[0][0], qy = y + 0.5f - at[0][1], s = (qx * fy - qy * fx) / area, t = (ex * qy - ey * qx) / area;
                if (s < 0 || s >= 1 || t < 0 || t >= 1) continue;
                float depth = at[0][2] + s * (at[1][2] - at[0][2]) + t * (at[3][2] - at[0][2]);
                int i = y * width + x;
                if (depth <= depths[i]) continue;
                int u = Math.min(wide - 1, (int) ((u0 + s * du) * wide / 64)), v = Math.min(high - 1, (int) ((v0 + t * dv) * high / tall)), color = from[v * wide + u];
                if (color >>> 24 < 26) continue;
                depths[i] = depth;
                colors[i] = 0xFF000000 | Paint.brighten(color, light) & 0xFFFFFF;
            }
        }
    }
}
