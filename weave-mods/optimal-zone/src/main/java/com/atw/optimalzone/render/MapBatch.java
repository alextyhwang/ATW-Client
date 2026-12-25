package com.atw.optimalzone.render;

import com.atw.optimalzone.map.MapArt;
import com.atw.optimalzone.map.MapPen;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Everything on the map as one list of corners, sent in one draw instead of five calls for each corner. A corner is x, y, u, v and its color, 20 bytes. Plain shapes take
 * their color from the white texel of the faces' picture, so that faces and shapes need no change of texture between them.
 */
final class MapBatch implements MapPen {
    static final int CORNER = 5;
    /** The way back, also while the game runs: corner by corner, as OpenGL's oldest calls do it. */
    static boolean arrays = Boolean.parseBoolean(System.getProperty("atwoverlay.mapArrays", "false"));
    private static final int WHITE_U = Float.floatToRawIntBits(1 - 0.5F / HeadAtlas.WIDTH), WHITE_V = Float.floatToRawIntBits(1 - 0.5F / HeadAtlas.HEIGHT);
    private static final boolean LITTLE = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    /** What always looks the same around its place, by its key. */
    private final Map<Long, int[]> stamps = new HashMap<>();
    private int[] data = new int[2048 * CORNER];
    private int used;
    private ByteBuffer bytes;
    private IntBuffer sent;

    /** The four bytes red, green, blue, alpha as they lie in memory. */
    static int bytes(int argb) {
        return LITTLE ? argb & 0xFF00FF00 | argb >> 16 & 255 | (argb & 255) << 16 : argb << 8 | argb >>> 24;
    }

    /** What a frame that broke off has left. */
    void clear() { used = 0; }

    int corners() { return used / CORNER; }

    int[] data() { return data; }

    private void room(int more) {
        if (used + more > data.length) data = Arrays.copyOf(data, Math.max(used + more, data.length * 2));
    }

    private void put(float x, float y, int u, int v, int color) {
        int at = used;
        data[at] = Float.floatToRawIntBits(x);
        data[at + 1] = Float.floatToRawIntBits(y);
        data[at + 2] = u;
        data[at + 3] = v;
        data[at + 4] = color;
        used = at + CORNER;
    }

    void corner(float x, float y, float u, float v, int argb) {
        room(CORNER);
        put(x, y, Float.floatToRawIntBits(u), Float.floatToRawIntBits(v), bytes(argb));
    }

    @Override public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb) {
        room(4 * CORNER);
        int color = bytes(argb);
        put(x1, y1, WHITE_U, WHITE_V, color);
        put(x2, y2, WHITE_U, WHITE_V, color);
        put(x3, y3, WHITE_U, WHITE_V, color);
        put(x4, y4, WHITE_U, WHITE_V, color);
    }

    /** Eight by eight texels from (x, y) of a picture of that size. */
    void face(float left, float top, int x, int y, float width, float height) {
        float right = left + MapArt.HEAD, bottom = top + MapArt.HEAD, u1 = x / width, v1 = y / height, u2 = (x + 8) / width, v2 = (y + 8) / height;
        corner(left, bottom, u1, v2, -1);
        corner(right, bottom, u2, v2, -1);
        corner(right, top, u2, v1, -1);
        corner(left, top, u1, v1, -1);
    }

    @Override public void stamp(long key, float x, float y, Stamp shapes) {
        int[] kept = stamps.get(key);
        if (kept == null) {
            // Each color a player tries out leaves one behind.
            if (stamps.size() >= 256) stamps.clear();
            int from = used;
            // A stamp inside of another lands in both.
            shapes.draw(this, 0, 0);
            stamps.put(key, kept = Arrays.copyOfRange(data, from, used));
            used = from;
        }
        room(kept.length);
        int[] to = data;
        int at = used;
        System.arraycopy(kept, 0, to, at, kept.length);
        for (int end = at + kept.length; at < end; at += CORNER) {
            to[at] = Float.floatToRawIntBits(Float.intBitsToFloat(to[at]) + x);
            to[at + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(to[at + 1]) + y);
        }
        used = at;
    }

    /** Draws what was collected. texture is the picture of the faces, or 0 where there are only plain shapes. */
    void flush(int texture) {
        if (used == 0) return;
        if (texture == 0) GL11.glDisable(GL11.GL_TEXTURE_2D);
        else {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        }
        draw(GL11.GL_QUADS);
    }

    /** With the texture and the shader that are set now. */
    void draw(int mode) {
        int length = used;
        used = 0;
        if (length == 0) return;
        if (arrays) arrays(mode, length);
        else single(mode, length);
    }

    /** As Minecraft draws its own: no buffer is bound and no array is on between two draws. */
    private void arrays(int mode, int length) {
        if (sent == null || sent.capacity() < length) {
            bytes = BufferUtils.createByteBuffer(data.length * 4);
            sent = bytes.asIntBuffer();
        }
        sent.clear();
        sent.put(data, 0, length);
        bytes.position(0);
        GL11.glVertexPointer(2, GL11.GL_FLOAT, CORNER * 4, bytes);
        bytes.position(8);
        GL11.glTexCoordPointer(2, GL11.GL_FLOAT, CORNER * 4, bytes);
        bytes.position(16);
        GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, CORNER * 4, bytes);
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        try {
            GL11.glDrawArrays(mode, 0, length / CORNER);
        } finally {
            GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
            GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        }
    }

    private void single(int mode, int length) {
        GL11.glBegin(mode);
        for (int at = 0; at < length; at += CORNER) {
            int color = data[at + 4];
            if (LITTLE) GL11.glColor4ub((byte) color, (byte) (color >> 8), (byte) (color >> 16), (byte) (color >> 24));
            else GL11.glColor4ub((byte) (color >> 24), (byte) (color >> 16), (byte) (color >> 8), (byte) color);
            GL11.glTexCoord2f(Float.intBitsToFloat(data[at + 2]), Float.intBitsToFloat(data[at + 3]));
            GL11.glVertex2f(Float.intBitsToFloat(data[at]), Float.intBitsToFloat(data[at + 1]));
        }
        GL11.glEnd();
    }
}
