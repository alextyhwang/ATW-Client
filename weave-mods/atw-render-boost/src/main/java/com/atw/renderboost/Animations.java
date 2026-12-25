package com.atw.renderboost;

import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Water, fire, compass, clock and the other moving block pictures. Minecraft sends the new ones of a tick to the graphics card at once, in the one frame of a tick that has the most to do.
 * Here the same ones go out in the same order, all in the third frame after it. Not spread over more: with Zink the first change to a texture in a frame costs as much as all of them.
 */
public final class Animations {
    /** Can change while the game runs. */
    public static boolean spread = Boolean.parseBoolean(System.getProperty("atw.renderboost.spreadAnimations", "true"));
    /** Off: over the frames of half a tick, as before. */
    public static boolean together = Boolean.parseBoolean(System.getProperty("atw.renderboost.animationsTogether", "true"));
    static final long TIME = 25_000_000L;
    static final int FRAMES = 3;

    private static final class Picture {
        int[][] sizes;
        int width, height, x, y;
    }

    private static Picture[] waiting = new Picture[64];
    private static int count, sent, texture, frames;
    private static long since;
    private static boolean open;
    private static IntBuffer pixels;

    private Animations() {}

    /** From here on a tick's pictures for this texture come. */
    public static void open(int id) {
        // Where frames are slow, some are left. One picture's memory may be used again for its next, so they go first.
        send(count);
        count = sent = frames = 0;
        texture = id;
        since = System.nanoTime();
        open = spread && !Minecraft.getMinecraft().gameSettings.anaglyph;
    }

    public static void close() { open = false; }

    /** In the place of TextureUtil.uploadTextureMipmap. */
    public static void upload(int[][] sizes, int width, int height, int x, int y, boolean blur, boolean clamp) {
        if (!open || blur || clamp) {
            TextureUtil.uploadTextureMipmap(sizes, width, height, x, y, blur, clamp);
            return;
        }
        if (count == waiting.length) waiting = java.util.Arrays.copyOf(waiting, count * 2);
        Picture picture = waiting[count];
        if (picture == null) waiting[count] = picture = new Picture();
        count++;
        picture.sizes = sizes;
        picture.width = width;
        picture.height = height;
        picture.x = x;
        picture.y = y;
    }

    /** At the beginning of a frame, on the game's thread. */
    public static void frame() {
        frames++;
        if (sent == count) return;
        long after = System.nanoTime() - since;
        // Where frames are long, half a tick is over first.
        send(!together ? due(count, after) : frames >= FRAMES || after >= TIME ? count : 0);
    }

    /** How many have to be out after so long. */
    static int due(int count, long after) {
        return after >= TIME ? count : (int) Math.min(count, 1 + count * Math.max(0, after) / TIME);
    }

    /** The block texture is made anew: these are of the old one. Not for anything less, or a picture would be missing until its next one. */
    public static void forget() {
        for (Picture picture : waiting) if (picture != null) picture.sizes = null;
        count = sent = 0;
    }

    private static void send(int until) {
        if (sent >= until) return;
        GlStateManager.bindTexture(texture);
        for (boolean first = true; sent < until; sent++, first = false) {
            Picture picture = waiting[sent];
            // The first of a frame goes Minecraft's way, which also sets how the texture is read. For the others that still holds.
            if (first) TextureUtil.uploadTextureMipmap(picture.sizes, picture.width, picture.height, picture.x, picture.y, false, false);
            else for (int level = 0; level < picture.sizes.length; level++) {
                int[] size = picture.sizes[level];
                int width = picture.width >> level, height = picture.height >> level;
                if (width == 0 || height == 0) continue;
                if (pixels == null || pixels.capacity() < size.length) pixels = BufferUtils.createIntBuffer(Math.max(size.length, 1024));
                pixels.clear();
                pixels.put(size, 0, width * height).flip();
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, level, picture.x >> level, picture.y >> level, width, height, 0x80E1, 0x8367, pixels);
            }
            picture.sizes = null;
        }
    }
}
