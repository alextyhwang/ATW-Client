package com.atw.modern.game;

import com.atw.modern.Atw;
import com.atw.rebrand.skin.Loading;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.server.packs.resources.ReloadInstance;
//#if MC >= 260300
import com.mojang.renderpearl.api.textures.GpuTexture;
//#elif MC >= 12105
import com.mojang.blaze3d.textures.GpuTexture;
//#endif
//#if MC >= 12105
import com.mojang.blaze3d.systems.RenderSystem;
//#endif

/**
 * Lunar loads the game's files behind its own splash, before the first frame of the game, and cancels
 * Minecraft's loading screen until the menu is up. So ours is painted over the splash: each of its
 * frames is replaced on the way to the window.
 */
public final class FirstFrames {
    private static final long PAUSE = 40_000_000L;
    private static boolean over;
    private static ReloadInstance reload;
    private static Raster raster;
    private static NativeImage image;
    private static long painted, counted;

    private FirstFrames() {}

    /** Minecraft starts to load its files. */
    public static void loads(ReloadInstance started) {
        if (over || reload != null) return;
        reload = started;
        com.atw.rebrand.skin.Pictures.ahead();
    }

    /** The game draws its own frames from here on. */
    public static void over() {
        if (over) return;
        over = true;
        reload = null;
        raster = null;
        if (image != null) image.close();
        image = null;
    }

    private static boolean paint(int width, int height) {
        if (width != Mc.mc().getWindow().getWidth() || height != Mc.mc().getWindow().getHeight() || width < 64 || height < 64) return false;
        if (counted != 0 && System.nanoTime() - counted < PAUSE) return false;
        counted = 0;
        if (Loading.hidden(reload == null ? 0 : reload.getActualProgress())) {
            counted = System.nanoTime();
            return false;
        }
        if (raster == null || raster.width != width || raster.height != height) {
            raster = new Raster(width, height);
            if (image != null) image.close();
            image = new NativeImage(width, height, false);
            painted = 0;
        }
        if (painted != 0 && System.nanoTime() - painted < PAUSE) return true;
        if (!Loading.draw(raster, reload == null ? 0 : reload.getActualProgress())) return false;
        // The renderers keep their pictures upside down.
        for (int y = 0, i = 0; y < height; y++) for (int x = 0; x < width; x++, i++) Pixels.set(image, x, height - 1 - y, raster.pixels[i]);
        painted = System.nanoTime();
        return true;
    }

    //#if MC >= 12105
    /** This picture is about to go to the window. */
    public static void cover(GpuTexture texture) {
        if (over || com.atw.modern.menu.Menus.plain()) return;
        Atw.guard("First frames", () -> {
            if (!paint(texture.getWidth(0), texture.getHeight(0))) return;
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            //#if MC >= 260400
            image.writeToGpuTexture(encoder, texture);
            //#else
            encoder.writeToTexture(texture, image);
            //#endif
        });
    }
    //#else
    /** The game's picture, which is about to go to the window. */
    public static void cover(com.mojang.blaze3d.pipeline.RenderTarget target) {
        if (over || com.atw.modern.menu.Menus.plain() || target != Mc.mc().getMainRenderTarget()) return;
        Atw.guard("First frames", () -> {
            if (!paint(target.width, target.height)) return;
            //#if MC >= 11700
            com.mojang.blaze3d.systems.RenderSystem.bindTexture(target.getColorTextureId());
            //#else
            com.mojang.blaze3d.platform.GlStateManager._bindTexture(target.getColorTextureId());
            //#endif
            image.upload(0, 0, 0, false);
        });
    }
    //#endif
}
