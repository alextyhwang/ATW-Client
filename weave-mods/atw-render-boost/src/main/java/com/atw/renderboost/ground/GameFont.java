package com.atw.renderboost.ground;

import com.atw.fast.crowd.Letters;
import java.lang.reflect.Field;
import java.util.Arrays;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.ResourceLocation;

/** The game's font as our layout of letters sees it. OptiFine changes two fields, so they are asked by name. */
final class GameFont implements Letters.Font {
    private static final ResourceLocation[] PAGES = new ResourceLocation[256];
    private final FontRenderer from;
    private final float[] advance;
    private final float thick;
    private static Field widths, bold;

    private GameFont(FontRenderer from) throws ReflectiveOperationException {
        this.from = from;
        if (widths == null) {
            widths = FontRenderer.class.getField("charWidthFloat");
            bold = FontRenderer.class.getField("offsetBold");
        }
        advance = (float[]) widths.get(from);
        thick = bold.getFloat(from);
    }

    /** Null: another OptiFine. */
    static GameFont of(FontRenderer font) {
        try { return new GameFont(font); } catch (ReflectiveOperationException other) { return null; }
    }

    /** Another number when text has to be laid out anew: another pack, Unicode on or off. */
    int mark() {
        float[] now;
        try { now = (float[]) widths.get(from); } catch (ReflectiveOperationException other) { return 0; }
        return (Arrays.hashCode(now) * 31 + System.identityHashCode(now)) * 4 + (from.getUnicodeFlag() ? 2 : 0) + (from.getBidiFlag() ? 1 : 0);
    }

    static ResourceLocation picture(FontRenderer font, int page) {
        if (page < 0) return font.locationFontTexture;
        if (PAGES[page] == null) PAGES[page] = new ResourceLocation(String.format("textures/font/unicode_page_%02x.png", page));
        return PAGES[page];
    }

    @Override public float advance(int letter) { return advance[letter]; }
    @Override public int columns(char sign) { return from.glyphWidth[sign] & 255; }
    @Override public boolean pagesOnly() { return from.getUnicodeFlag(); }
    @Override public float bold() { return thick; }
    @Override public int code(int number) { return from.colorCode[number]; }
}
