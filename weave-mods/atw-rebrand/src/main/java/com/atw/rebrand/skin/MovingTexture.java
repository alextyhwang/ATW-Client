package com.atw.rebrand.skin;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/** A texture that is sent in parts. The newer versions have one of the same name. */
final class MovingTexture {
    private static IntBuffer buffer;
    private final int id = GL11.glGenTextures();

    MovingTexture(String name, int width, int height) {
        GlStateManager.bindTexture(id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, (ByteBuffer) null);
        this.width = width;
    }

    private final int width;

    /** Whether it may be drawn larger than it is without steps. */
    static boolean smooth() { return true; }

    int id() { return id; }

    /** Takes a part out of a picture as wide as this one. */
    void part(int[] argb, int x, int y, int wide, int high) {
        if (buffer == null || buffer.capacity() < wide * high) buffer = BufferUtils.createIntBuffer(Math.max(1 << 18, wide * high));
        buffer.clear();
        for (int row = 0; row < high; row++) buffer.put(argb, (y + row) * width + x, wide);
        buffer.flip();
        GlStateManager.bindTexture(id);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, wide, high, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buffer);
    }

    void drop() { GlStateManager.deleteTexture(id); }
}
