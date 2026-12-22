package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import com.atw.modern.old.DynamicTexture;
import com.atw.modern.old.Minecraft;
import com.atw.rebrand.ATWRebrand;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/** The pictures behind the menus, cut to the window once so they need no filter, and the softened game behind menus in a world. */
final class Backdrop {
    private static final Map<String, BufferedImage> FILES = new HashMap<>();
    private static final Map<String, DynamicTexture> CUT = new HashMap<>();
    private static int width, height;

    private Backdrop() {}

    static void home() { picture("home"); }

    /** Square by square over the loading picture, in the order the launcher uses (LaunchShow::plan). */
    static void arriving(float progress) {
        if (progress >= 1) { home(); return; }
        picture("loading");
        DynamicTexture home = cut("home");
        if (home == null) return;
        float width = Paint.windowWidth(), height = Paint.windowHeight(), size = 72 * Paint.s, middle = width / 2, center = height / 2;
        int columns = (int) Math.ceil(middle / size), rows = (int) Math.ceil(center / size);
        double most = 0;
        for (int row = -rows; row < rows; row++) for (int column = -columns; column < columns; column++) most = Math.max(most, order(column, row));
        for (int row = -rows; row < rows; row++) for (int column = -columns; column < columns; column++) {
            float shown = Math.min(1, (progress - (float) (0.06 + order(column, row) / most * 0.86)) / 0.075f);
            if (shown <= 0) continue;
            shown = Reveal.out(shown);
            float left = Math.max(0, Math.round(middle + column * size)), top = Math.max(0, Math.round(center + row * size));
            float right = Math.min(width, Math.round(middle + (column + 1) * size)), bottom = Math.min(height, Math.round(center + (row + 1) * size));
            float gap = Show.CALM ? 0 : 0.1f * (1 - shown), dx = (right - left) * gap, dy = (bottom - top) * gap;
            Paint.texture(home.getGlTextureId(), left + dx, top + dy, right - left - 2 * dx, bottom - top - 2 * dy,
                    left / width, top / height, right / width, bottom / height, Math.round(shown * 255) << 24 | 0xFFFFFF);
        }
    }

    static double order(int column, int row) {
        int h = column * 73856093 ^ row * 19349663;
        h ^= h >>> 13;
        h *= 1274126177;
        h ^= h >>> 16;
        return Math.hypot(column + 0.5, (row + 0.5) * 1.3) / 12 + (h & 0x7FFFFFFF) / 2147483647.0 * 0.42;
    }

    /** Behind windows. */
    static void window() {
        if (Mc.mc().level == null) { picture("dim"); return; }
        boolean soft = Minecraft.canvas.blur();
        Paint.begin();
        Paint.rect(0, 0, Paint.windowWidth(), Paint.windowHeight(), soft ? 0x800B0D1F : 0xB00B0D1F);
        Paint.end();
    }

    private static void picture(String name) {
        DynamicTexture picture = cut(name);
        if (picture != null) {
            Paint.texture(picture.getGlTextureId(), 0, 0, Paint.windowWidth(), Paint.windowHeight(), 0, 0, 1, 1, 0xFFFFFFFF);
            return;
        }
        Paint.begin();
        Paint.rect(0, 0, Paint.windowWidth(), Paint.windowHeight(), 0xFF1A1822);
        Paint.end();
    }

    private static DynamicTexture cut(String name) {
        int w = Math.round(Paint.windowWidth()), h = Math.round(Paint.windowHeight());
        if (w != width || h != height) {
            CUT.values().forEach(old -> { if (old != null) old.deleteGlTexture(); });
            CUT.clear();
            width = w;
            height = h;
        }
        if (CUT.containsKey(name)) return CUT.get(name);
        DynamicTexture made = null;
        try {
            BufferedImage from = FILES.computeIfAbsent(name, Backdrop::load);
            if (from != null) {
                BufferedImage to = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                double scale = Math.max(w / (double) from.getWidth(), h / (double) from.getHeight());
                int iw = (int) Math.ceil(from.getWidth() * scale), ih = (int) Math.ceil(from.getHeight() * scale);
                Graphics2D out = to.createGraphics();
                out.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                out.drawImage(from, (w - iw) / 2, (h - ih) / 2, iw, ih, null);
                out.dispose();
                made = new DynamicTexture(to);
            }
        } catch (RuntimeException | OutOfMemoryError failed) {
            ATWRebrand.log("Menu background unavailable: " + failed);
        }
        CUT.put(name, made);
        return made;
    }

    private static BufferedImage load(String name) {
        try {
            Path own = Theme.folder().resolve("background.png");
            if (name.equals("home") && Files.isRegularFile(own)) return ImageIO.read(own.toFile());
            try (InputStream in = Backdrop.class.getResourceAsStream("/atw-rebrand/menu/" + name + ".jpg")) { return in == null ? null : ImageIO.read(in); }
        } catch (java.io.IOException | RuntimeException failed) {
            ATWRebrand.log("Menu background unavailable: " + failed);
            return null;
        }
    }
}
