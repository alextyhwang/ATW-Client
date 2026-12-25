package com.atw.modern.game;

import com.atw.modern.Atw;
import com.atw.rebrand.skin.Loading;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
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
    private static volatile boolean over;
    private static ReloadInstance reload;
    private static Raster raster;
    /** The one that goes to the window, and the one that is painted meanwhile. */
    private static NativeImage image, next;
    /** Painting takes longer than the game's own steps in between, so another thread does it. True when next is a new picture. */
    private static FutureTask<Boolean> painting;
    private static boolean dull;
    private static volatile Thread painter;
    private static long painted, counted;

    private FirstFrames() {}

    /** Is this the thread that paints them? */
    public static boolean painting() { return Thread.currentThread() == painter; }

    /** How large the window is while the game does not know it yet, and how wide in the points of its screen. */
    public static volatile int width, height, points;

    /** The window is there. The first picture takes half a second, so it is begun here, and is ready when the game has one to show. */
    public static void opened(int wide, int high, int across) {
        if (over || raster != null || com.atw.modern.menu.Menus.plain() || wide < 64 || high < 64) return;
        width = wide;
        height = high;
        points = across;
        Atw.guard("First frames", () -> begin(wide, high));
    }

    /** Minecraft starts to load its files. */
    public static void loads(ReloadInstance started) {
        if (over || reload != null) return;
        reload = started;
        // Lunar's own menu opens under ours until Menus takes its place, see Patch.later.
        if (!com.atw.modern.menu.Menus.plain()) System.setProperty("atw.lunar.starting", "true");
        com.atw.rebrand.skin.Pictures.ahead();
        Thread thread = new Thread(() -> news(started), "ATW loading news");
        thread.setDaemon(true);
        thread.start();
    }

    /** While the launcher's picture covers ours: how far it is and with what, also in the seconds in which the game draws no frame. */
    private static void news(ReloadInstance started) {
        try {
            while (!over && !started.isDone()) {
                Loading.step(Steps.of(started));
                if (!Loading.hidden(started.getActualProgress())) return;
                Thread.sleep(100);
            }
        } catch (InterruptedException | RuntimeException | LinkageError unusual) {
            // The frames tell it too.
        }
    }

    /** The game draws its own frames from here on. */
    public static void over() {
        if (over) return;
        over = true;
        finished();
        reload = null;
        raster = null;
        for (NativeImage each : new NativeImage[] {image, next, plain}) if (each != null) each.close();
        image = next = plain = null;
    }

    /** Waits for the thread, and takes its picture. From here on this thread may use everything it used. */
    private static void finished() {
        if (painting == null) return;
        try {
            if (painting.get()) {
                NativeImage old = image;
                image = next;
                next = old;
            } else {
                dull = true;
            }
        } catch (InterruptedException | ExecutionException broken) {
            dull = true;
            Atw.log("First frames left to the game: " + broken);
        }
        painting = null;
        painter = null;
    }

    private static boolean paint(int width, int height) {
        if (width != Mc.mc().getWindow().getWidth() || height != Mc.mc().getWindow().getHeight() || width < 64 || height < 64) return false;
        if (counted != 0 && System.nanoTime() - counted < PAUSE) return false;
        counted = 0;
        Loading.step(Steps.of(reload));
        hidden = false;
        if (Loading.hidden(reload == null ? 0 : reload.getActualProgress())) {
            counted = System.nanoTime();
            return !(hidden = true);
        }
        if (painting != null && painting.isDone()) finished();
        if (raster != null && (raster.width != width || raster.height != height)) {
            finished();
            for (NativeImage each : new NativeImage[] {image, next}) if (each != null) each.close();
            image = next = null;
            raster = null;
        }
        if (dull) return false;
        if (painting == null && (image == null || System.nanoTime() - painted >= PAUSE)) {
            begin(width, height);
        }
        // The first one is worth waiting for: what lies under it is not ours.
        if (image == null) finished();
        return image != null;
    }

    /** The launcher's window covers ours, so nobody sees what the game shows. */
    private static boolean hidden;
    private static NativeImage plain;

    /** One color, for a frame without a picture of ours: the window has just changed its size, or painting failed. Under it is Lunar's own start. */
    private static NativeImage plain(int width, int height) {
        if (plain != null && plain.getWidth() == width && plain.getHeight() == height) return plain;
        if (plain != null) plain.close();
        plain = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) Pixels.set(plain, x, y, 0xFF1B1B21);
        return plain;
    }

    private static void begin(int width, int height) {
        if (raster == null) raster = new Raster(width, height);
        if (next == null) next = new NativeImage(width, height, false);
        painted = System.nanoTime();
        float progress = reload == null ? 0 : reload.getActualProgress();
        Raster on = raster;
        NativeImage to = next;
        painting = new FutureTask<>(() -> {
            if (!Loading.draw(on, progress)) return false;
            // The renderers keep their pictures upside down.
            for (int y = 0, at = 0; y < height; y++) for (int x = 0; x < width; x++, at++) Pixels.set(to, x, height - 1 - y, on.pixels[at]);
            return true;
        });
        Thread thread = new Thread(painting, "ATW loading screen");
        thread.setDaemon(true);
        painter = thread;
        thread.start();
    }

    //#if MC >= 12105
    /** This picture is about to go to the window. */
    public static void cover(GpuTexture texture) {
        if (over || com.atw.modern.menu.Menus.plain()) return;
        Atw.guard("First frames", () -> {
            boolean ours = paint(texture.getWidth(0), texture.getHeight(0));
            if (!ours && hidden) return;
            NativeImage image = ours ? FirstFrames.image : plain(texture.getWidth(0), texture.getHeight(0));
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
            boolean ours = paint(target.width, target.height);
            if (!ours && hidden) return;
            NativeImage image = ours ? FirstFrames.image : plain(target.width, target.height);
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
