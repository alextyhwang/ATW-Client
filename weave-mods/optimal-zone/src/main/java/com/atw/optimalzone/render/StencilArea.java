package com.atw.optimalzone.render;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.weavemc.api.event.RenderLivingEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Clears a player's marks where that player is, not on the whole screen. Every outlined player needs two clears, and in the middle of a picture
 * a graphics chip that draws in tiles, as Apple's do, pays for each of them by the pixel.
 */
final class StencilArea {
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    private static final IntBuffer VIEW = BufferUtils.createIntBuffer(16);
    private static final float[] MODEL = new float[16], PROJECTION = new float[16];
    private static final int[] AREA = new int[4], SCREEN = new int[4];
    private static Object camera;

    private StencilArea() {}

    static void clear(RenderLivingEvent event) {
        boolean small = RenderOptions.STENCIL_AREA && find(event);
        if (small) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(AREA[0], AREA[1], AREA[2], AREA[3]);
        }
        GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
        if (small) GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    private static boolean find(RenderLivingEvent event) {
        Object now = ActiveRenderInfo.getPosition();
        if (now == null || GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) return false;
        if (now != camera) {
            // One view for a whole pass, as in DualStencilResolve.
            read(GL11.GL_MODELVIEW_MATRIX, MODEL);
            read(GL11.GL_PROJECTION_MATRIX, PROJECTION);
            VIEW.clear();
            GL11.glGetInteger(GL11.GL_VIEWPORT, VIEW);
            for (int i = 0; i < 4; i++) SCREEN[i] = VIEW.get(i);
            camera = now;
        }
        return area(MODEL, PROJECTION, SCREEN, (float) event.getX(), (float) event.getY(), (float) event.getZ(), AREA);
    }

    private static void read(int which, float[] to) {
        MATRIX.clear();
        GL11.glGetFloat(which, MATRIX);
        for (int i = 0; i < 16; i++) to[i] = MATRIX.get(i);
    }

    /** The pixels around the same box that {@link OccludedPlayerRenderer} colors. False when a corner is behind the eye. */
    static boolean area(float[] model, float[] projection, int[] screen, float x, float y, float z, int[] area) {
        float left = Float.MAX_VALUE, down = Float.MAX_VALUE, right = -Float.MAX_VALUE, up = -Float.MAX_VALUE;
        for (int corner = 0; corner < 8; corner++) {
            float a = x + ((corner & 1) == 0 ? -1.3f : 1.3f), b = y + ((corner & 2) == 0 ? -0.5f : 2.5f), c = z + ((corner & 4) == 0 ? -1.3f : 1.3f);
            float ex = model[0] * a + model[4] * b + model[8] * c + model[12], ey = model[1] * a + model[5] * b + model[9] * c + model[13];
            float ez = model[2] * a + model[6] * b + model[10] * c + model[14], ew = model[3] * a + model[7] * b + model[11] * c + model[15];
            float w = projection[3] * ex + projection[7] * ey + projection[11] * ez + projection[15] * ew;
            if (!(w > 0.05f)) return false;
            float px = (projection[0] * ex + projection[4] * ey + projection[8] * ez + projection[12] * ew) / w;
            float py = (projection[1] * ex + projection[5] * ey + projection[9] * ez + projection[13] * ew) / w;
            left = Math.min(left, px);
            right = Math.max(right, px);
            down = Math.min(down, py);
            up = Math.max(up, py);
        }
        int l = edge(left, screen[2], false), r = edge(right, screen[2], true), d = edge(down, screen[3], false), u = edge(up, screen[3], true);
        area[0] = screen[0] + l;
        area[1] = screen[1] + d;
        area[2] = Math.max(0, r - l);
        area[3] = Math.max(0, u - d);
        return true;
    }

    private static int edge(float at, int size, boolean end) {
        double pixel = (Math.max(-2, Math.min(2, at)) + 1) / 2 * size;
        return (int) Math.max(0, Math.min(size, end ? Math.ceil(pixel) + 2 : Math.floor(pixel) - 2));
    }
}
