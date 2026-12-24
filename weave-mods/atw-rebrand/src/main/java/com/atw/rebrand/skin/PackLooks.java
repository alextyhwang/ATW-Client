package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * The pictures of the pack that is open: a few of its blocks in a row with some of its items above them, and its icon. Both are put
 * together on another thread in exactly the size they have on the screen, so every pixel of the pack stays square.
 */
final class PackLooks {
    /** What the launcher read from a pack. icon can be null and the lists empty. */
    record Look(String path, BufferedImage icon, List<BufferedImage> items, List<BufferedImage> blocks) {
        boolean empty() { return items.isEmpty() && blocks.isEmpty(); }
    }

    private static final ExecutorService MAKER = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "ATW pack pictures");
        thread.setDaemon(true);
        return thread;
    });
    private static final int TOP = 0xFF3A3A40, BOTTOM = 0xFF242428;

    private static final class Made {
        final Look look;
        final int width, height;
        final CompletableFuture<BufferedImage> picture;
        DynamicTexture texture;

        Made(Look look, int width, int height, CompletableFuture<BufferedImage> picture) {
            this.look = look;
            this.width = width;
            this.height = height;
            this.picture = picture;
        }

        void drop() { if (texture != null) texture.deleteGlTexture(); }
    }

    /** The picture and the icon of the open pack; the last one stays until the next is ready, so that nothing blinks. */
    private static final Made[] SHOWN = new Made[2], NEXT = new Made[2];

    private PackLooks() {}

    static int picture(Look look, int width, int height) { return texture(0, look, width, height, () -> scene(look, width, height)); }

    /** The picture of the pack before, for the moment in which the next one is read. */
    static int before(int width, int height) {
        Made shown = SHOWN[0];
        return shown == null || shown.width != width || shown.height != height ? 0 : shown.texture.getGlTextureId();
    }

    static int icon(Look look, int side) { return texture(1, look, side, side, () -> fitted(look.icon, side)); }

    /** 0 while there is nothing to show yet. */
    private static int texture(int which, Look look, int width, int height, java.util.function.Supplier<BufferedImage> make) {
        Made next = NEXT[which];
        if (next == null || next.look != look || next.width != width || next.height != height) {
            next = NEXT[which] = new Made(look, width, height, CompletableFuture.supplyAsync(() -> {
                try { return make.get(); }
                catch (RuntimeException | OutOfMemoryError broken) {
                    ATWRebrand.log("The pictures of a resource pack are unavailable: " + broken);
                    return null;
                }
            }, MAKER));
        }
        if (next.texture == null && next.picture.isDone() && next.picture.join() != null) {
            next.texture = new DynamicTexture(next.picture.join());
            if (SHOWN[which] != null) SHOWN[which].drop();
            SHOWN[which] = next;
        }
        // A picture of another size would be stretched.
        Made shown = SHOWN[which];
        return shown == null || shown.width != width || shown.height != height || shown != next && (which == 1 || next.picture.isDone()) ? 0 : shown.texture.getGlTextureId();
    }

    static void reset() {
        for (int i = 0; i < 2; i++) {
            if (SHOWN[i] != null) SHOWN[i].drop();
            SHOWN[i] = NEXT[i] = null;
        }
    }

    /** The size for a square picture that should be about this large: a whole multiple of it, or a half, a quarter... */
    static int side(int pixels, float about) {
        while (pixels > about * 1.3f && pixels > 1) pixels /= 2;
        return pixels * Math.max(1, Math.round(about / pixels));
    }

    static BufferedImage scene(Look look, int width, int height) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pen = out.createGraphics();
        pen.setPaint(new GradientPaint(0, 0, new Color(TOP), 0, height, new Color(BOTTOM)));
        pen.fillRect(0, 0, width, height);
        int free = height, block = 0;
        if (!look.blocks.isEmpty()) {
            block = side(look.blocks.get(0).getWidth(), width / 5f);
            int count = (width + block - 1) / block, left = (width - count * block) / 2;
            free = look.items.isEmpty() ? (height + block) / 2 : height;
            for (int i = 0; i < count; i++) pen.drawImage(sized(look.blocks.get(i % look.blocks.size()), block), left + i * block, free - block, null);
            free -= block;
        }
        int items = look.items.size();
        for (int i = 0; i < items; i++) {
            BufferedImage item = look.items.get(i);
            int side = side(item.getWidth(), width / 6.6f), middle = Math.round(width * (i + 0.5f) / items);
            pen.drawImage(sized(item, side), middle - side / 2, (free - side) / 2, null);
        }
        pen.dispose();
        return out;
    }

    /** Larger pixel by pixel, smaller by halves, which mixes each four pixels into one. */
    private static BufferedImage sized(BufferedImage from, int side) {
        while (from.getWidth() > side && from.getWidth() / 2 >= side) from = drawn(from, from.getWidth() / 2, true);
        return from.getWidth() == side ? from : drawn(from, side, from.getWidth() > side || side % from.getWidth() != 0);
    }

    /** An icon in any size, without gaps between its pixels where there are enough of them. */
    private static BufferedImage fitted(BufferedImage from, int side) { return from.getWidth() == from.getHeight() ? sized(from, side) : drawn(from, side, true); }

    private static BufferedImage drawn(BufferedImage from, int side, boolean smooth) {
        BufferedImage to = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pen = to.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_INTERPOLATION, smooth ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        pen.drawImage(from, 0, 0, side, side, null);
        pen.dispose();
        return to;
    }
}
