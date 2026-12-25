package com.atw.rebrand.skin;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * The pictures of the looks: LOOK-PLACE.jpg for the preview, LOOK-card.jpg for the page, "off" being Minecraft without shaders.
 * The launcher names their folder (-Datw.shaders). They are read and cut to size on another thread, and only the ones on
 * screen stay in memory. Without them everything works and shows colors instead.
 */
final class ShaderPictures {
    /** Names that begin with "mods/" are the pictures of what a mod does ({@link ModAbout}) and lie in a folder of their own. */
    private static final String FOLDER = System.getProperty("atw.shaders", ""), MODS = System.getProperty("atw.mods", "");
    private static final long KEEP = 2_000_000_000L;
    private static final ExecutorService READER = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "ATW shader pictures");
        thread.setDaemon(true);
        return thread;
    });

    private record Key(String name, int width, int height) {}

    private static final class Entry {
        final CompletableFuture<BufferedImage> file;
        DynamicTexture texture;
        long used;

        Entry(CompletableFuture<BufferedImage> file) { this.file = file; }
    }

    private static final Map<Key, Entry> ENTRIES = new HashMap<>();
    private static final Map<String, Boolean> THERE = new HashMap<>();
    private static boolean uploaded;

    private ShaderPictures() {}

    static boolean has(String name) { return THERE.computeIfAbsent(name, key -> !(key.startsWith("mods/") ? MODS : FOLDER).isEmpty() && Files.isRegularFile(file(key))); }

    private static Path file(String name) { return name.startsWith("mods/") ? Path.of(MODS, name.substring(5) + ".jpg") : Path.of(FOLDER, name + ".jpg"); }

    /** The picture filling this many real pixels, or 0 while it is read and when there is none. */
    static int texture(String name, int width, int height) {
        if (width < 1 || height < 1 || !has(name)) return 0;
        Entry entry = ENTRIES.computeIfAbsent(new Key(name, width, height), key -> new Entry(CompletableFuture.supplyAsync(() -> read(key), READER)));
        entry.used = System.nanoTime();
        if (entry.texture == null) {
            // One in a frame: handing a large picture to the graphics card takes a few milliseconds.
            if (uploaded || !entry.file.isDone()) return 0;
            BufferedImage picture = entry.file.join();
            if (picture == null) return 0;
            uploaded = true;
            entry.texture = new DynamicTexture(picture);
        }
        return entry.texture.getGlTextureId();
    }

    /** Whether {@link #texture} has none only because it is still being read. */
    static boolean soon(String name, int width, int height) {
        Entry entry = ENTRIES.get(new Key(name, width, height));
        return entry != null && entry.texture == null && (!entry.file.isDone() || entry.file.join() != null);
    }

    /** Once in a frame: lets go of what is no longer shown. */
    static void frame() {
        uploaded = false;
        long now = System.nanoTime();
        for (Iterator<Entry> all = ENTRIES.values().iterator(); all.hasNext(); ) {
            Entry entry = all.next();
            if (now - entry.used < KEEP || !entry.file.isDone()) continue;
            if (entry.texture != null) entry.texture.deleteGlTexture();
            all.remove();
        }
    }

    static void reset() {
        for (Entry entry : ENTRIES.values()) if (entry.texture != null) entry.texture.deleteGlTexture();
        ENTRIES.clear();
        THERE.clear();
    }

    /** Covers the size without stretching, so that it can be drawn pixel by pixel. */
    private static BufferedImage read(Key key) {
        try {
            BufferedImage from = ImageIO.read(file(key.name).toFile());
            if (from == null) return null;
            double scale = Math.max(key.width / (double) from.getWidth(), key.height / (double) from.getHeight());
            int width = (int) Math.ceil(from.getWidth() * scale), height = (int) Math.ceil(from.getHeight() * scale);
            // Halving first keeps small copies of large pictures clean.
            while (from.getWidth() >= 2 * width) from = drawn(from, from.getWidth() / 2, from.getHeight() / 2, 0, 0, from.getWidth() / 2, from.getHeight() / 2);
            return drawn(from, key.width, key.height, (key.width - width) / 2, (key.height - height) / 2, width, height);
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError unreadable) {
            com.atw.rebrand.ATWRebrand.log("Shader picture " + key.name + " unavailable: " + unreadable);
            return null;
        }
    }

    private static BufferedImage drawn(BufferedImage from, int across, int down, int x, int y, int width, int height) {
        BufferedImage to = new BufferedImage(across, down, BufferedImage.TYPE_INT_RGB);
        Graphics2D out = to.createGraphics();
        out.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        out.drawImage(from, x, y, width, height, null);
        out.dispose();
        return to;
    }
}
