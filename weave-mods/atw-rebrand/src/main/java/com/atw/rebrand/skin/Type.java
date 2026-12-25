package com.atw.rebrand.skin;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.renderer.texture.DynamicTexture;

/** ATW Pixel, the font of launcher and game (scripts/fonts). Sizes are real pixels; one small texture is kept per label. */
final class Type {
    private static final int LIMIT = 700, PAD = 1;
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private static final Font FONT = load();
    private static final Map<String, Label> LABELS = new LinkedHashMap<>(64, 0.75f, true);

    private Type() {}

    private record Label(DynamicTexture texture, int width, int height) {}

    private static Font load() {
        try (InputStream in = Type.class.getResourceAsStream("/atw-rebrand/ATW-Pixel.ttf")) {
            return in == null ? null : Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception unavailable) {
            return null;
        }
    }

    /** False for other scripts and signs the face lacks; callers keep the original text then. */
    static boolean canDraw(String text) { return FONT != null && !text.isEmpty() && FONT.canDisplayUpTo(text) < 0; }

    /** What belongs to the font: its letters are this many cells tall, with stems of one cell. Another font changes this number and the file. */
    static final int GRID = 8;
    /** How many of its cells a capital is tall. The file says it, so that a page fits whatever font there is. */
    static final int CAPITALS = FONT == null ? 6 : (int) Math.round(-FONT.deriveFont(1024f).createGlyphVector(CONTEXT, "H").getVisualBounds().getY() * GRID / 1024);
    /** Cells from one line of text to the next; letters such as l may be one cell taller than a capital, so there is one free above. */
    static final int LINE = 11;
    /**
     * The sizes there are, in design pixels. A cell of the font is one GUI pixel in everything a page says, and two in the name on a large picture.
     * What belongs together is told apart by its color: a row (ROW), what leads through a page (BAR), and small words (NOTE).
     */
    static final float NOTE = 2 * GRID, ROW = NOTE, BAR = NOTE, HEAD = 2 * NOTE;
    /** The words on the large buttons of the main menu, the Esc menu and the question before quitting. A third larger than a row, so the one size whose cells are whole real pixels and not whole GUI pixels. */
    static final float BUTTON = 1.5f * NOTE;
    /** Letters are never smaller than this, in real pixels. */
    static final int LEAST = Room.LEAST * GRID;

    static float step(float design) { return design <= ROW ? ROW : design <= BUTTON ? BUTTON : HEAD; }

    /** The real pixels for a size of the design in this window. */
    static float of(float design) {
        // The nearest whole one, 3, 4, 5, 7 and 8 for GUI pixels of 2 to 6, and then a little less.
        if (step(design) == BUTTON) return GRID * Math.max(1, (float) Math.round(Paint.cell() * 4 / 3)) - TIGHT;
        return Math.max(GRID, GRID * (float) Math.floor(step(design) * Paint.s / GRID + 0.001f));
    }

    /** The height of its capitals. */
    static float capitals(float size) { return tight(size) ? up(CAPITALS, size) : size * CAPITALS / GRID; }

    // ---- A little smaller than a whole size, for large buttons ----

    /** What such a size is less than the whole one, which marks it: no other size ends in a half. */
    private static final float TIGHT = 0.5f;

    private static boolean tight(float size) { return size % 1 == TIGHT; }

    /** Real pixels of a cell. */
    private static int cell(float size) { return (int) Math.ceil(size / GRID); }

    /** A tight letter is about 7 % smaller, and every stroke is as thick and sharp as before: only the rows and columns between strokes lose this many real pixels. */
    private static int less(float size) { return Math.max(1, Math.round(cell(size) / 4f - 0.01f)); }

    /** How high above the line the edge of a cell is. No letter has a bar in the second row from below or from above: the bars are in the rows 0, 2, 3, 4 and 6. */
    private static int up(int cells, float size) { return cells * cell(size) - (cells >= 6 ? 2 : cells >= 2 ? 1 : 0) * less(size); }

    /** How far to the right the edge of a cell is in a letter this many cells wide: the columns beside the outer stems are narrower. In a letter of three there is a stem. */
    private static int across(int cells, int wide, float size) { return cells * cell(size) - ((wide >= 4 && cells >= 2 ? 1 : 0) + (wide >= 5 && cells >= wide - 1 ? 1 : 0)) * less(size); }

    /** A letter's own cells without the gap behind it. */
    private static int cells(char letter) { return before(String.valueOf(letter), 1) / 2 - 1; }

    private static int advance(char letter, float size) { return letter == ' ' ? 3 * cell(size) - less(size) : across(cells(letter), cells(letter), size) + cell(size); }

    private static int tightly(String text, int end, float size) {
        int width = 0;
        for (int i = 0; i < end; i++) width += advance(text.charAt(i), size);
        return width;
    }

    /** How far below the upper edge of something this tall its capitals begin when they are in the middle, on a whole GUI pixel, or a real one for the letters of large buttons. Small letters weigh more at the bottom, so an odd one goes above them. */
    static float inside(float height, float size) {
        float grain = size == of(BUTTON) ? 1 : Paint.cell();
        return (float) Math.floor((height - capitals(size)) / 2 / grain + 0.01f) * grain;
    }

    /** For Minecraft's own screens, where everything follows its GUI scale and the smallest one is small. */
    static float small(float wanted) {
        float up = Math.max(1, (float) Math.ceil(wanted / GRID - 0.01f)) * GRID;
        if (up == 2 * GRID) return wanted < 1.5f * GRID ? GRID : up;
        return up <= GRID || up <= wanted * 1.12f || up - GRID < wanted * 0.85f ? up : up - GRID;
    }

    private static boolean onGrid(float size) { return size % GRID == 0; }

    /** Measuring takes far longer than drawing, and a page asks for the same words in every frame. */
    private static final java.util.Map<String, Float> WIDTHS = new java.util.concurrent.ConcurrentHashMap<>();

    static float width(String text, float size) {
        String key = size + "|" + text;
        Float known = WIDTHS.get(key);
        if (known != null) return known;
        if (WIDTHS.size() > 4000) WIDTHS.clear();
        float width = measured(text, size);
        WIDTHS.put(key, width);
        return width;
    }

    /** The same in design pixels, where a half cell is one: no rounding, and the same at every size. */
    static float share(String text, float design) {
        Integer known = SHARES.get(text);
        if (known == null) {
            if (SHARES.size() > 4000) SHARES.clear();
            SHARES.put(text, known = before(text, text.length()));
        }
        return known * step(design) / STEPS;
    }

    private static final java.util.Map<String, Integer> SHARES = new java.util.concurrent.ConcurrentHashMap<>();

    private static float measured(String text, float size) {
        if (tight(size)) return tightly(text, text.length(), size);
        if (!onGrid(size)) return (float) FONT.deriveFont(size).getStringBounds(text, CONTEXT).getWidth();
        return (float) Math.ceil(before(text, text.length()) * size / STEPS);
    }

    /** Half cells, in which the letters of the face are measured. So words take the same share of a page at every size, and a page never changes its layout with it. */
    private static final int STEPS = 2 * GRID;

    private static int before(String text, int end) {
        int width = 0;
        for (int i = 0; i < end; i++) width += Math.round(STEPS * (float) FONT.deriveFont(1024f).getStringBounds(text.substring(i, i + 1), CONTEXT).getWidth() / 1024);
        return width;
    }

    /** A letter with every corner moved to a whole pixel. Stems span two of the face's sixteen steps, so all keep the same width. */
    private static Path2D letter(char letter, float size, double x, double y) {
        Path2D out = new Path2D.Double();
        double[] at = new double[6];
        for (PathIterator path = FONT.deriveFont(1024f).createGlyphVector(CONTEXT, String.valueOf(letter)).getOutline().getPathIterator(new AffineTransform(), 1); !path.isDone(); path.next()) {
            int kind = path.currentSegment(at);
            double px = x + Math.floor(at[0] * size / 1024 + 0.501), py = y + Math.floor(at[1] * size / 1024 + 0.501);
            if (tight(size)) {
                px = x + across((int) Math.round(at[0] * GRID / 1024), cells(letter), size);
                py = y - up((int) Math.round(-at[1] * GRID / 1024), size);
            }
            if (kind == PathIterator.SEG_MOVETO) out.moveTo(px, py);
            else if (kind == PathIterator.SEG_LINETO) out.lineTo(px, py);
            else out.closePath();
        }
        return out;
    }

    /** x, y is the top left of the capitals; they are three quarters of the size tall. */
    /** For tests: which words were in bold. */
    static java.util.Set<String> bolds;

    static void draw(String text, float size, float x, float y, int argb) { draw(text, size, x, y, argb, false); }

    /** bold is for the name of a thing in a list or on a card. It is no longer than the same words without it. */
    static void draw(String text, float size, float x, float y, int argb, boolean bold) { draw(text, size, x, y, argb, bold, 0); }

    private static void draw(String text, float size, float x, float y, int argb, boolean bold, int deeper) {
        if (Paint.marks != null) {
            // Every letter ends with a gap of an eighth of its size.
            if (bold && bolds != null) bolds.add(text);
            Paint.mark("text", text, Math.round(x), Math.round(y), width(text, size) - size / GRID, capitals(size));
            if (Paint.dry()) return;
        }
        Label label = label(text, size, bold, deeper);
        Paint.texture(label.texture.getGlTextureId(), Math.round(x) - PAD, Math.round(y) - above(size), label.width, label.height, 0, 0, 1, 1, argb);
    }

    static void draw(String text, float size, float x, float y, int argb, float drop, int shadow) { draw(text, size, x, y, argb, drop, shadow, false); }

    static void draw(String text, float size, float x, float y, int argb, float drop, int shadow, boolean bold) {
        // Strong letters stand a little higher: the shadow is half a cell deeper, down to a whole pixel, and begins right below them all the same.
        if (drop > 0) draw(text, size, x, y + Math.max(1, Math.round(drop)), shadow, bold, bold ? stronger(size) : 0);
        draw(text, size, x, y, argb, bold);
    }

    private static Label label(String text, float size, boolean bold, int deeper) {
        String key = (bold ? "b" + deeper : "") + size + ":" + text;
        Label existing = LABELS.get(key);
        if (existing != null) return existing;
        if (LABELS.size() >= LIMIT) {
            var oldest = LABELS.values().iterator();
            oldest.next().texture.deleteGlTexture();
            oldest.remove();
        }
        BufferedImage image = raster(text, size, bold, deeper);
        Label created = new Label(new DynamicTexture(image), image.getWidth(), image.getHeight());
        LABELS.put(key, created);
        return created;
    }

    /** What a picture has above the capitals: four cells, for the ring of an Å. */
    private static int above(float size) { return PAD + 4 * (int) Math.ceil(size / GRID); }

    static BufferedImage raster(String text, float size) { return raster(text, size, false); }

    /** How many real pixels wider bold makes every stroke: half a cell, rounded down. So the gaps between letters stay open and nothing gets longer. */
    static int stronger(float size) { return Math.max(1, (int) (size / GRID / 2)); }

    static BufferedImage raster(String text, float size, boolean bold) { return raster(text, size, bold, 0); }

    /** deeper is for a shadow: so many real pixels further down, without a gap. */
    static BufferedImage raster(String text, float size, boolean bold, int deeper) {
        int more = bold ? stronger(size) : 0;
        BufferedImage image = new BufferedImage((int) Math.ceil(width(text, size)) + 2 * PAD + more, (int) Math.ceil(capitals(size) + size * 0.3f) + above(size) + PAD + deeper, BufferedImage.TYPE_INT_ARGB);
        Graphics2D out = image.createGraphics();
        out.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        out.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        out.setFont(FONT.deriveFont(size));
        out.setColor(Color.WHITE);
        int left = PAD, line = above(size) + Math.round(capitals(size));
        if (!onGrid(size) && !tight(size)) out.drawString(text, left, line);
        else for (int step = 0; step <= more; step++) for (int down = 0; down <= deeper; down++)
            for (int i = 0; i < text.length(); i++) out.fill(letter(text.charAt(i), size, left + step + (tight(size) ? tightly(text, i, size) : Math.round(before(text, i) * size / STEPS)), line + down));
        out.dispose();
        // Fully transparent pixels stay white so filtering never darkens an edge.
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++)
            image.setRGB(x, y, image.getRGB(x, y) | 0xFFFFFF);
        return image;
    }
}
