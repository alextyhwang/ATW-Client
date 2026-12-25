package com.atw.modern.game;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
//#if MC >= 260400
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
//#else
import net.minecraft.client.renderer.texture.DynamicTexture;
//#endif

/** A picture made by the client: painted pixel by pixel, or read from the jar. */
public final class Pixels {
    public final int width, height;
    public final Object id;
    private final NativeImage image;
    //#if MC >= 260400
    private final TextureResources texture;
    //#else
    private final DynamicTexture texture;
    //#endif

    public Pixels(String name, int width, int height) {
        this(name, new NativeImage(width, height, true));
    }

    private Pixels(String name, NativeImage image) {
        this.image = image;
        width = image.getWidth();
        height = image.getHeight();
        var location = Mc.id("atw", name);
        //#if MC >= 260400
        texture = TextureResources.from2dImage(() -> "ATW " + name, image);
        Minecraft.getInstance().getTextureManager().registerProvider(location, new ExternalTextureProvider(texture));
        //#else
        //#if MC >= 12105
        texture = new DynamicTexture(() -> "ATW " + name, image);
        //#else
        texture = new DynamicTexture(image);
        //#endif
        Minecraft.getInstance().getTextureManager().register(location, texture);
        //#endif
        id = location;
    }

    /** The same picture as Java keeps it. */
    public static Pixels of(String name, java.awt.image.BufferedImage from) {
        Pixels out = new Pixels(name, from.getWidth(), from.getHeight());
        out.fill(from.getRGB(0, 0, out.width, out.height, null, 0, out.width));
        return out;
    }

    /** All pixels at once, row by row. */
    public void fill(int[] argb) {
        for (int y = 0, i = 0; y < height; y++) for (int x = 0; x < width; x++) set(x, y, argb[i++]);
        upload();
    }

    /** Gives the memory back. Not to be drawn afterwards. */
    public void drop() {
        //#if MC >= 12111
        Minecraft.getInstance().getTextureManager().release((net.minecraft.resources.Identifier) id);
        //#else
        Minecraft.getInstance().getTextureManager().release((net.minecraft.resources.ResourceLocation) id);
        //#endif
    }

    /** A picture from our own jar, or null when this build has none. */
    public static Pixels load(String name, String resource) {
        try (InputStream in = Pixels.class.getResourceAsStream(resource)) {
            return in == null ? null : new Pixels(name, NativeImage.read(in));
        } catch (Exception e) {
            return null;
        }
    }

    public void set(int x, int y, int argb) {
        set(image, x, y, argb);
    }

    static void set(NativeImage image, int x, int y, int argb) {
        //#if MC >= 12102
        image.setPixel(x, y, argb);
        //#else
        image.setPixelRGBA(x, y, argb & 0xFF00FF00 | argb >> 16 & 0xFF | (argb & 0xFF) << 16);
        //#endif
    }

    public void upload() {
        //#if MC >= 260400
        image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture());
        //#else
        texture.upload();
        //#endif
    }

    /** Sends one part of a picture as large as this one. Nothing else may be painted here then: the copy in memory is not kept. */
    public void part(int[] argb, int x, int y, int w, int h) {
        //#if MC >= 12105
        java.nio.ByteBuffer bytes = org.lwjgl.system.MemoryUtil.memAlloc(4 * w * h);
        try {
            for (int row = y; row < y + h; row++) for (int i = row * width + x, end = i + w; i < end; i++) {
                int c = argb[i];
                bytes.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) (c >>> 24));
            }
            bytes.flip();
            //#if MC >= 260400
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.texture(), bytes, 0, 0, x, y, w, h);
            //#elif MC >= 260200
            com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), bytes, 0, 0, x, y, w, h);
            //#elif MC >= 12109
            com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), bytes, NativeImage.Format.RGBA, 0, 0, x, y, w, h);
            //#elif MC >= 12106
            com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), bytes.asIntBuffer(), NativeImage.Format.RGBA, 0, 0, x, y, w, h);
            //#else
            com.mojang.blaze3d.systems.RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(), bytes.asIntBuffer(), NativeImage.Format.RGBA, 0, x, y, w, h);
            //#endif
        } finally {
            org.lwjgl.system.MemoryUtil.memFree(bytes);
        }
        //#else
        for (int row = y; row < y + h; row++) for (int column = x; column < x + w; column++) set(column, row, argb[row * width + column]);
        texture.bind();
        //#if MC >= 12104
        image.upload(0, x, y, x, y, w, h, false);
        //#else
        image.upload(0, x, y, x, y, w, h, false, false);
        //#endif
        //#endif
    }

    public void draw(Canvas canvas, int x, int y, int w, int h) {
        canvas.image(id, x, y, w, h, 0, 0, width, height, width, height);
    }
}
