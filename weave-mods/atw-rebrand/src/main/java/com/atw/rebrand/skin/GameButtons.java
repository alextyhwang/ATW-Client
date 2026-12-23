package com.atw.rebrand.skin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSelectWorld;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Minecraft's own buttons: pause, options, worlds, servers and the rest. */
public final class GameButtons {
    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");
    private static final java.lang.reflect.Field HEIGHT = height();

    /** The only non-static int fields are id, x, y, width and height; it is the protected one set to 20. */
    private static java.lang.reflect.Field height() {
        GuiButton sample = new GuiButton(1, 2, 3, 4, 5, "");
        for (java.lang.reflect.Field field : GuiButton.class.getDeclaredFields()) try {
            if (field.getType() != int.class || java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            if (field.getInt(sample) == 5) return field;
        } catch (IllegalAccessException next) { }
        throw new IllegalStateException("No height field");
    }

    private GameButtons() {}

    public static void background(GuiScreen screen, int offset) { background(screen); }

    /** OptiFine's lines in the corners of Video Settings. Lunar's mark already stands where the game's version would go. */
    public static void corner(net.minecraft.client.gui.Gui screen, net.minecraft.client.gui.FontRenderer font, String text, int x, int y, int color) {
        if (LunarButtons.failed() || !text.startsWith("Minecraft ")) screen.drawString(font, text, x, y, color);
    }

    private static boolean drawn;

    /** The blurred village, or the softened game while a world is open. */
    public static void background(GuiScreen screen) {
        if (!LunarButtons.failed()) try {
            drawn = true;
            Paint.open();
            try { Backdrop.window(); }
            finally { Paint.close(); }
            return;
        } catch (RuntimeException | LinkageError error) {
            LunarButtons.fail(error);
        }
        screen.drawDefaultBackground();
    }

    /** Stands in for the last step of a list's dirt background; the shape is already queued in the tessellator. */
    public static void listBackground(Tessellator queued, int left, int right, int top, int bottom) {
        if (LunarButtons.failed()) { queued.draw(); return; }
        queued.getWorldRenderer().finishDrawing();
        queued.getWorldRenderer().reset();
        float unit = Paint.open();
        // Some screens leave the whole background to their 
        if (!drawn) Backdrop.window();
        drawn = false;
        Paint.begin();
        Paint.rect(left * unit, top * unit, (right - left) * unit, (bottom - top) * unit, 0x99141418);
        Paint.end();
        Paint.close();
    }

    /** The strips above and below a list, which cover rows that scrolled out of it. */
    public static boolean listEdge(int left, int right, int from, int to) {
        if (LunarButtons.failed()) return false;
        float unit = Paint.open(), height = Paint.windowHeight();
        boolean clipped = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (!clipped) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(Math.round(left * unit), Math.round(height - to * unit), Math.round((right - left) * unit), Math.round((to - from) * unit));
        }
        Backdrop.repeat();
        if (!clipped) GL11.glDisable(GL11.GL_SCISSOR_TEST);
        Paint.close();
        return true;
    }

    /** Draws the body. The caller then runs the button's own drag code and {@link #label}. */
    public static boolean panel(GuiButton button, int width, int height, boolean hovered) {
        if (LunarButtons.failed()) return false;
        try {
            float unit = Paint.open();
            try {
                boolean over = hovered && button.enabled;
                lit = Surface.hover(button, over);
                scale(height, unit);
                if (SLIDERS.contains(button.getClass())) Surface.groove(button.xPosition * unit, button.yPosition * unit, width * unit, height * unit, button.enabled);
                else Surface.raised(button.xPosition * unit, button.yPosition * unit, width * unit, face(height, unit), Surface.Size.SMALL, primary(button) ? Theme.accent() : null,
                        lit, Surface.pressed(over), button.enabled);
            } finally { Paint.close(); }
            // Some subclasses draw more of the old texture next and expect it to be bound.
            Minecraft.getMinecraft().getTextureManager().bindTexture(WIDGETS);
            return true;
        } catch (RuntimeException | LinkageError error) {
            return LunarButtons.fail(error);
        }
    }

    /** Classes that have drawn a slider's handle; their body is a groove instead of a button. */
    private static final java.util.Set<Class<?>> SLIDERS = new java.util.HashSet<>();
    private static float lit;

    /** Edge, glow and shadow follow the GUI scale here, not the window: an edge of two units on a button of twenty. */
    private static void scale(int height, float unit) { Paint.s = unit / 2 * Math.min(1, height / 16f); }

    private static float face(int height, float unit) { return height * unit - Math.max(1, Math.round(Surface.Size.SMALL.edge * Paint.s)); }

    public static void label(GuiButton button, int width, int height, boolean hovered) {
        if (button.displayString == null || button.displayString.isEmpty()) return;
        // Resource packs color these labels one by one; here they all match.
        String text = EnumChatFormatting.getTextWithoutFormattingCodes(button.displayString);
        boolean slider = SLIDERS.contains(button.getClass()), pressed = !slider && Surface.pressed(hovered && button.enabled);
        float unit = Paint.open();
        scale(height, unit);
        int color = slider ? button.enabled ? Paint.mix(Surface.TEXT, Surface.LIT, lit) : Surface.OFF : Surface.ink(Surface.light(lit, pressed), button.enabled);
        GameText.label(text, button.xPosition * unit, button.yPosition * unit + (pressed ? Math.max(1, Math.round(3 * Paint.s)) : 0), width * unit, face(height, unit), unit, color);
        Paint.close();
    }

    /** Replaces the two textured halves of an option slider's handle. */
    public static void handle(Object slider, int x, int y, int textureX, int textureY, int width, int height) {
        if (textureX != 0) return;
        SLIDERS.add(slider.getClass());
        // A fifth darker than a button at rest: the label runs across it.
        float unit = Paint.open();
        scale(height, unit);
        Surface.raised(x * unit, y * unit, width * 2 * unit, face(height, unit), Surface.Size.SMALL, Theme.accent(), lit - 1, false, true);
        Paint.close();
    }

    /** GuiButton keeps its height protected. */
    static void setHeight(GuiButton button, int height) {
        try { HEIGHT.setInt(button, height); }
        catch (IllegalAccessException error) { throw new IllegalStateException(error); }
    }

    /** The one action a screen is there for. */
    private static boolean primary(GuiButton button) {
        GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        return screen instanceof GuiIngameMenu ? button.id == 4
                : (screen instanceof GuiMultiplayer || screen instanceof GuiSelectWorld) && button.id == 1;
    }
}
