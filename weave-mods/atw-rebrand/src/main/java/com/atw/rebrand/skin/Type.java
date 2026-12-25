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

/** The launcher's Minecraft face. Sizes are real pixels; one small texture is kept per label. */
final class Type {
    private static final int LIMIT = 700, PAD = 1;
    private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private static final Font FONT = load();
    private static final Map<String, Label> LABELS = new LinkedHashMap<>(64, 0.75f, true);

    private Type() {}

    private record Label(DynamicTexture texture, int width, int height) {}

    private static Font load() {
        try (InputStream in = Type.class.getResourceAsStream("/atw-rebrand/Minecraft.ttf")) {
            return in == null ? null : Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception unavailable) {
            return null;
        }
    }

    /** False for accents and other scripts the face lacks; callers keep the original text then. */
    static boolean canDraw(String text) { return FONT != null && !text.isEmpty() && FONT.canDisplayUpTo(text) < 0; }

    /**
     * The sizes there are, in design pixels: small words such as descriptions and buttons, a row with its values, a title, and the name on a large
     * picture. {@link #of} takes whatever a page asks for to the nearest of them, so that a list cannot have two. BAR is for what leads through a
     * page: its sections, its search, the groups at its side. They are quieter than the rows they lead to.
     */
    static final float NOTE = 17, ROW = 20, TITLE = 24, HEAD = 28, BAR = NOTE;
    /** What belongs to the font: its stems are an eighth of its size, so only multiples of GRID real pixels give all of them the same whole width. Below LEAST nobody can read it. */
    static final int GRID = 8, LEAST = 16;
    /** How much larger than the design a size may come out: hardly at all for small words, of which there are many, more for the few of a title or on a large button. */
    static float over(float step) { return step == NOTE ? 0.07f : step == ROW ? 0.1f : 0.12f; }

    static float step(float design) { return design < 19.5f ? NOTE : design < 23 ? ROW : design < 26 ? TITLE : HEAD; }

    /** The real pixels for a size of the design in this window. */
    static float of(float design) { return of(design, Paint.s); }

    private static float of(float design, float s) { return below(step(design) * s * (1 + over(step(design)))); }

    /** The largest size of the font that is hardly larger than this. The next one up where none is close would make small windows shout. */
    static float size(float wanted) { return below(wanted * (1 + over(NOTE))); }

    static float large(float wanted) { return below(wanted * (1 + over(HEAD))); }

    private static float below(float most) { return Math.max(LEAST, GRID * (float) Math.floor(most / GRID)); }

    /** For Minecraft's own screens, where everything follows its GUI scale and the smallest one is small. */
    static float small(float wanted) {
        float up = Math.max(1, (float) Math.ceil(wanted / GRID - 0.01f)) * GRID;
        if (up == 2 * GRID) return wanted < 1.5f * GRID ? GRID : up;
        return up <= GRID || up <= wanted * 1.12f || up - GRID < wanted * 0.85f ? up : up - GRID;
    }

    /** One size for words that belong together, such as tabs: the largest, up to the design's, at which each fits its room. All in real pixels. */
    static float together(float design, float room, String... words) {
        float size = of(design);
        for (String word : words) while (size > LEAST && canDraw(word) && width(word, size) > room) size -= GRID;
        return size;
    }

    /** All words of the loading screen are as large as the main menu's small ones. s is the page's scale; the launcher has the same (src/launch/launchshow.cpp). */
    static float loading(float s) { return of(ROW, s * MainMenu.SIZE); }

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

    private static float measured(String text, float size) {
        if (!onGrid(size)) return (float) FONT.deriveFont(size).getStringBounds(text, CONTEXT).getWidth();
        int width = 0;
        for (int i = 0; i < text.length(); i++) width += advance(text.charAt(i), size);
        return width;
    }

    /** Whole pixels, or every letter after a narrow one would start between two. */
    private static int advance(char letter, float size) { return Math.round(size * (float) FONT.deriveFont(1024f).getStringBounds(String.valueOf(letter), CONTEXT).getWidth() / 1024); }

    /** A letter with every corner moved to a whole pixel. Stems span two of the face's sixteen steps, so all keep the same width. */
    private static Path2D letter(char letter, float size, double x, double y) {
        Path2D out = new Path2D.Double();
        double[] at = new double[6];
        for (PathIterator path = FONT.deriveFont(1024f).createGlyphVector(CONTEXT, String.valueOf(letter)).getOutline().getPathIterator(new AffineTransform(), 1); !path.isDone(); path.next()) {
            int kind = path.currentSegment(at);
            double px = x + Math.floor(at[0] * size / 1024 + 0.501), py = y + Math.floor(at[1] * size / 1024 + 0.501);
            if (kind == PathIterator.SEG_MOVETO) out.moveTo(px, py);
            else if (kind == PathIterator.SEG_LINETO) out.lineTo(px, py);
            else out.closePath();
        }
        return out;
    }

    /** x, y is the top left of the capitals; they are three quarters of the size tall. */
    static void draw(String text, float size, float x, float y, int argb) {
        if (Paint.marks != null) {
            // Every letter ends with a gap of an eighth of its size.
            Paint.mark("text", text, Math.round(x), Math.round(y), width(text, size) - size / 8, size * 0.75f);
            if (Paint.dry()) return;
        }
        Label label = label(text, size);
        Paint.texture(label.texture.getGlTextureId(), Math.round(x) - PAD, Math.round(y) - PAD, label.width, label.height, 0, 0, 1, 1, argb);
    }

    static void draw(String text, float size, float x, float y, int argb, float drop, int shadow) {
        if (drop > 0) draw(text, size, x, y + Math.max(1, Math.round(drop)), shadow);
        draw(text, size, x, y, argb);
    }

    private static Label label(String text, float size) {
        String key = size + ":" + text;
        Label existing = LABELS.get(key);
        if (existing != null) return existing;
        if (LABELS.size() >= LIMIT) {
            var oldest = LABELS.values().iterator();
            oldest.next().texture.deleteGlTexture();
            oldest.remove();
        }
        BufferedImage image = raster(text, size);
        Label created = new Label(new DynamicTexture(image), image.getWidth(), image.getHeight());
        LABELS.put(key, created);
        return created;
    }

    static BufferedImage raster(String text, float size) {
        BufferedImage image = new BufferedImage((int) Math.ceil(width(text, size)) + 2 * PAD, (int) Math.ceil(size * 1.05f) + 2 * PAD, BufferedImage.TYPE_INT_ARGB);
        Graphics2D out = image.createGraphics();
        out.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        out.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        out.setFont(FONT.deriveFont(size));
        out.setColor(Color.WHITE);
        int left = PAD, line = PAD + Math.round(size * 0.75f);
        if (!onGrid(size)) out.drawString(text, left, line);
        else for (int i = 0; i < text.length(); i++) {
            out.fill(letter(text.charAt(i), size, left, line));
            left += advance(text.charAt(i), size);
        }
        out.dispose();
        // Fully transparent pixels stay white so filtering never darkens an edge.
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++)
            image.setRGB(x, y, image.getRGB(x, y) | 0xFFFFFF);
        return image;
    }
}
