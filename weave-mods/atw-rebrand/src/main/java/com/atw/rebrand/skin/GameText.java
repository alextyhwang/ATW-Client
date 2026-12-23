package com.atw.rebrand.skin;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * Labels in the resource pack's own font, for Minecraft's screens. They follow the GUI scale like
 * the titles and lists around them, so every font pixel is a whole number of real ones.
 */
final class GameText {
    /** Rows a capital takes of the font's eight. */
    private static final int CAPITALS = 7;
    private static final Field TEXTURE = texture();

    private GameText() {}

    /** The font's own picture is its first instance field of this type, also with OptiFine. Null leaves its filter alone. */
    private static Field texture() {
        for (Field field : FontRenderer.class.getDeclaredFields()) try {
            if (field.getType() != ResourceLocation.class || Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            return field;
        } catch (RuntimeException closed) {
            return null;
        }
        return null;
    }

    /** Whole pixels per font pixel: the GUI scale, or less for words that would leave the button. */
    static int scale(int words, float room, float unit) {
        int scale = Math.max(1, Math.round(unit));
        while (scale > 1 && words * scale > room) scale--;
        return scale;
    }

    /** Centers a label on a face, in real pixels. unit is the GUI scale. */
    static void label(String text, float x, float y, float width, float height, float unit, int color) {
        FontRenderer font = Minecraft.getMinecraft().fontRendererObj;
        float room = width - 4 * unit;
        int scale = scale(font.getStringWidth(text), room, unit);
        if (font.getStringWidth(text) * scale > room)
            text = font.trimStringToWidth(text, Math.max(0, (int) (room / scale) - font.getStringWidth("..."))).trim() + "...";
        // The last letter's gap and half of the shadow count, or the words look off center.
        float left = Math.round(x + (width - (font.getStringWidth(text) - 1) * scale) / 2), top = Math.round(y + (height - (CAPITALS + 0.5f) * scale) / 2);
        GlStateManager.pushMatrix();
        GlStateManager.translate(left, top, 0);
        GlStateManager.scale(scale, scale, 1);
        int filter = soften(font);
        font.drawString(text, 0, 1, Surface.TEXT_SHADOW, false);
        font.drawString(text, 0, 0, color, false);
        if (filter != 0) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GlStateManager.popMatrix();
    }

    /** A detailed font drawn smaller than its picture would lose rows; this averages them. Returns the filter to put back. */
    private static int soften(FontRenderer font) {
        if (TEXTURE == null) return 0;
        try {
            Minecraft.getMinecraft().getTextureManager().bindTexture((ResourceLocation) TEXTURE.get(font));
        } catch (IllegalAccessException closed) {
            return 0;
        }
        int filter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        return filter;
    }
}
