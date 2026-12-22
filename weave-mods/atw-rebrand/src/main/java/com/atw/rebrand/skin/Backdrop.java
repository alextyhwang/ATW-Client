package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/** The village behind the menus, and the softened game behind menus opened in a world. */
final class Backdrop {
    private static final Map<String, Picture> PICTURES = new HashMap<>();
    private static final int[] COPY = new int[4];
    private static int copyWidth, copyHeight;

    private record Picture(DynamicTexture texture, float width, float height) {}

    private Backdrop() {}

    static void home() { picture("home"); }

    /**
     * The menu's picture arriving square by square over the loading one. The launcher shows the
     * same squares while Java starts (LaunchShow::plan), so the order and edges must stay equal.
     */
    static void arriving(float progress) {
        if (progress >= 1) { home(); return; }
        picture("loading");
        Picture home = PICTURES.computeIfAbsent("home", Backdrop::load);
        if (home.texture == null) return;
        float width = Paint.windowWidth(), height = Paint.windowHeight(), size = 72 * Paint.s, middle = width / 2, center = height / 2;
        float scale = Math.max(width / home.width, height / home.height);
        float across = width / (home.width * scale), down = height / (home.height * scale);
        int columns = (int) Math.ceil(middle / size), rows = (int) Math.ceil(center / size);
        double most = 0;
        for (int row = -rows; row < rows; row++) for (int column = -columns; column < columns; column++) most = Math.max(most, order(column, row));
        for (int row = -rows; row < rows; row++) for (int column = -columns; column < columns; column++) {
            float shown = Math.min(1, (progress - (float) (0.06 + order(column, row) / most * 0.86)) / 0.075f);
            if (shown <= 0) continue;
            shown = Reveal.out(shown);
            float left = Math.round(middle + column * size), top = Math.round(center + row * size);
            float right = Math.round(middle + (column + 1) * size), bottom = Math.round(center + (row + 1) * size);
            float gap = Show.CALM ? 0 : 0.1f * (1 - shown), dx = (right - left) * gap, dy = (bottom - top) * gap;
            Paint.texture(home.texture.getGlTextureId(), left + dx, top + dy, right - left - 2 * dx, bottom - top - 2 * dy,
                    0.5f + (left / width - 0.5f) * across, 0.5f + (top / height - 0.5f) * down,
                    0.5f + (right / width - 0.5f) * across, 0.5f + (bottom / height - 0.5f) * down, Math.round(shown * 255) << 24 | 0xFFFFFF);
        }
    }

    /** Roughly from the middle outwards, scattered so no ring is visible. */
    static double order(int column, int row) {
        int h = column * 73856093 ^ row * 19349663;
        h ^= h >>> 13;
        h *= 1274126177;
        h ^= h >>> 16;
        return Math.hypot(column + 0.5, (row + 0.5) * 1.3) / 12 + (h & 0x7FFFFFFF) / 2147483647.0 * 0.42;
    }

    /** Behind windows: the design blurs the scene by six pixels and lays a half-dark blue over it. */
    static void window() {
        if (Minecraft.getMinecraft().theWorld == null) picture("dim");
        else blurredGame();
    }

    /** The same picture again in one frame, for the parts of a list that hide what scrolled past its ends. */
    static void repeat() {
        if (Minecraft.getMinecraft().theWorld == null) picture("dim");
        else if (COPY[2] != 0) finishBlur();
    }

    /** Covers the window without stretching, like the page does. */
    private static void picture(String name) {
        Picture picture = PICTURES.computeIfAbsent(name, Backdrop::load);
        float width = Paint.windowWidth(), height = Paint.windowHeight();
        if (picture.texture == null) {
            Paint.begin();
            Paint.rect(0, 0, width, height, 0xFF1A1822);
            Paint.end();
            return;
        }
        float scale = Math.max(width / picture.width, height / picture.height);
        float u = width / (picture.width * scale) / 2, v = height / (picture.height * scale) / 2;
        Paint.texture(picture.texture.getGlTextureId(), 0, 0, width, height, 0.5f - u, 0.5f - v, 0.5f + u, 0.5f + v, 0xFFFFFFFF);
    }

    private static Picture load(String name) {
        try {
            BufferedImage image;
            Path own = Theme.folder().resolve("background.png");
            if (name.equals("home") && Files.isRegularFile(own)) image = ImageIO.read(own.toFile());
            else try (InputStream in = Backdrop.class.getResourceAsStream("/atw-rebrand/menu/" + name + ".jpg")) { image = ImageIO.read(in); }
            DynamicTexture texture = new DynamicTexture(image);
            smooth(texture.getGlTextureId());
            return new Picture(texture, image.getWidth(), image.getHeight());
        } catch (Exception | OutOfMemoryError failed) {
            ATWRebrand.log("Menu background unavailable: " + failed);
            return new Picture(null, 1, 1);
        }
    }

    private static void smooth(int texture) {
        GlStateManager.bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    /**
     * Halves the finished frame twice, blurs it across and down at quarter size, and stretches it
     * back. It uses a corner of the frame as scratch space, which the last step paints over.
     */
    private static void blurredGame() {
        int width = (int) Paint.windowWidth(), height = (int) Paint.windowHeight();
        int[] wide = {width, Math.max(1, width / 2), Math.max(1, width / 4), Math.max(1, width / 4)};
        int[] tall = {height, Math.max(1, height / 2), Math.max(1, height / 4), Math.max(1, height / 4)};
        if (COPY[0] == 0 || copyWidth != width || copyHeight != height) {
            for (int i = 0; i < COPY.length; i++) {
                if (COPY[i] != 0) GL11.glDeleteTextures(COPY[i]);
                COPY[i] = GL11.glGenTextures();
                smooth(COPY[i]);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGB8, wide[i], tall[i], 0, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
            }
            copyWidth = width;
            copyHeight = height;
        }
        GlStateManager.disableBlend();
        GlStateManager.disableDepth();
        grab(0, wide, tall);
        for (int step = 1; step <= 2; step++) {
            paste(step - 1, wide[step], tall[step], 0, 0, 1);
            grab(step, wide, tall);
        }
        float deviation = 6 * Paint.s / 4;
        int reach = Math.max(1, (int) Math.ceil(deviation * 2.5f));
        for (int pass = 0; pass < 2; pass++) {
            float sum = 0;
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            for (int i = -reach; i <= reach; i++) {
                float weight = (float) Math.exp(-i * i / (2 * deviation * deviation));
                sum += weight;
                // Each layer covers the ones before by its share of the running total.
                paste(2 + pass, wide[2], tall[2], pass == 0 ? i / (float) wide[2] : 0, pass == 1 ? i / (float) tall[2] : 0, weight / sum);
            }
            GlStateManager.disableBlend();
            grab(3 - pass, wide, tall);
        }
        finishBlur();
        GlStateManager.enableDepth();
    }

    private static void finishBlur() {
        GlStateManager.disableBlend();
        paste(2, copyWidth, copyHeight, 0, 0, 1);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        Paint.begin();
        Paint.rect(0, 0, copyWidth, copyHeight, 0x800B0D1F);
        Paint.end();
    }

    /** Copies the frame's top left corner. OpenGL counts rows from the bottom. */
    private static void grab(int copy, int[] wide, int[] tall) {
        GlStateManager.bindTexture(COPY[copy]);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, copyHeight - tall[copy], wide[copy], tall[copy]);
    }

    /** Every copy is exactly as large as its picture, so its edges repeat instead of shifting it. */
    private static void paste(int copy, float width, float height, float shiftU, float shiftV, float alpha) {
        Paint.texture(COPY[copy], 0, 0, width, height, shiftU, 1 + shiftV, 1 + shiftU, shiftV, Math.round(alpha * 255) << 24 | 0xFFFFFF);
    }
}
