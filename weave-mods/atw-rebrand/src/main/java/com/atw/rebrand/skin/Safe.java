package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;

/**
 * What happens when a menu of ours cannot be drawn. An error costs one picture: the part is drawn plain, with nothing but Minecraft's own rectangles and letters, and tried
 * again with the next one. A menu that goes on failing gives way to {@link SafeScreen}. Lunar's own drawing is never the way out.
 */
public final class Safe {
    static final int GROUND = 0xFF1B1B21, FACE = 0xFF343435, OVER = 0xFF46464A, EDGE = 0xFF19191D, MAIN = 0xFF2F6FE0, TEXT = 0xFFF0F0F4;
    private static final int MOST = 5;
    private static final long TOGETHER = 1_000_000_000L;
    private static final Set<String> TOLD = new HashSet<>();
    private static int failures;
    private static long first;
    private static boolean leaving;

    private Safe() {}

    /** For a test: atw.fail names the parts that shall fail, and "once" lets each do it one time. */
    static void test(String part) {
        String wanted = System.getProperty("atw.fail");
        if (wanted == null || !(',' + wanted + ',').contains(',' + part + ',')) return;
        if (wanted.contains("once")) System.setProperty("atw.fail", wanted.replace(part, ""));
        throw new IllegalStateException("made to fail: " + part);
    }

    /** Writes each kind of error down once. Always true: whatever failed counts as handled, so that Lunar does not do it. */
    static boolean caught(Throwable error) {
        StackTraceElement[] stack = error.getStackTrace();
        if (TOLD.add(error.getClass() + (stack.length == 0 ? "" : "@" + stack[0]))) {
            ATWRebrand.log("A part of a menu failed and is tried again: " + error);
            for (StackTraceElement line : stack) if (line.getClassName().startsWith("com.atw")) ATWRebrand.log("  at " + line);
        }
        return true;
    }

    /** For what makes up a whole menu. Several errors within a second, and the plain screen opens in its place. */
    static boolean broken(Throwable error) {
        long now = System.nanoTime();
        if (now - first > TOGETHER) { first = now; failures = 0; }
        if (++failures >= MOST && !leaving) {
            leaving = true;
            // From another thread, or it would run in the middle of this picture.
            new Thread(() -> Minecraft.getMinecraft().addScheduledTask(Safe::open), "ATW menu").start();
        }
        return caught(error);
    }

    /** One error is enough here. */
    static void now(Throwable error) {
        failures = MOST;
        first = System.nanoTime();
        broken(error);
    }

    /** Right away, where no picture is being drawn. */
    static void open() {
        leaving = false;
        failures = 0;
        Minecraft.getMinecraft().displayGuiScreen(new SafeScreen());
    }

    /** One color over everything, in Minecraft's units. */
    static void ground() {
        plain(() -> {
            ScaledResolution size = new ScaledResolution(Minecraft.getMinecraft());
            Gui.drawRect(0, 0, size.getScaledWidth(), size.getScaledHeight(), GROUND);
        });
    }

    /** A plain button where Lunar has one. x and the others are in the units the caller draws in. */
    static void button(String label, float x, float y, float width, float height, boolean hovered) {
        plain(() -> {
            Gui.drawRect(Math.round(x), Math.round(y), Math.round(x + width), Math.round(y + height), hovered ? OVER : FACE);
            if (label != null) Minecraft.getMinecraft().fontRendererObj.drawStringWithShadow(label, x + (width - Minecraft.getMinecraft().fontRendererObj.getStringWidth(label)) / 2f, y + (height - 8) / 2f, TEXT);
        });
    }

    /** Lunar has set up real pixels here, so this only takes shapes that fit any of them. */
    static void loading(float done) {
        plain(() -> {
            int width = Minecraft.getMinecraft().displayWidth, height = Minecraft.getMinecraft().displayHeight, middle = width / 2, y = height / 2;
            Gui.drawRect(0, 0, width, height, GROUND);
            Gui.drawRect(middle - width / 5, y, middle + width / 5, y + height / 60, EDGE);
            Gui.drawRect(middle - width / 5, y, middle - width / 5 + Math.round(width * 2 / 5f * done), y + height / 60, MAIN);
        });
    }

    static void title(String text, int y) {
        plain(() -> {
            int width = new ScaledResolution(Minecraft.getMinecraft()).getScaledWidth();
            Minecraft.getMinecraft().fontRendererObj.drawStringWithShadow(text, (width - Minecraft.getMinecraft().fontRendererObj.getStringWidth(text)) / 2f, y, TEXT);
        });
    }

    private static void plain(Runnable drawing) {
        try {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.color(1, 1, 1, 1);
            drawing.run();
        } catch (RuntimeException | LinkageError error) {
            caught(error);
        }
    }
}
