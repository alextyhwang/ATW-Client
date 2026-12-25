package com.atw.rebrand.skin;

import com.atw.modern.game.Faces;
import com.atw.modern.old.DynamicTexture;
import com.atw.modern.old.Minecraft;
import com.atw.modern.old.Textures;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/** The 24 x 24 color icons, and players' faces. */
final class Sprites {
    private static final int SHADOW = 0xFF1D1C28;
    private static final Map<String, DynamicTexture[]> SPRITES = new HashMap<>();

    private Sprites() {}

    static boolean has(String id) { return textures(id) != null; }

    static void draw(String id, float x, float y, float size, boolean shadow) {
        DynamicTexture[] pair = textures(id);
        if (pair == null) pair = textures("missing");
        if (pair == null) return;
        if (shadow) Paint.texture(pair[1].getGlTextureId(), Math.round(x), Math.round(y + Math.min(Paint.cell(), Math.max(1, Math.round(size / 24)))), Math.round(size), Math.round(size), 0, 0, 1, 1, SHADOW);
        Paint.texture(pair[0].getGlTextureId(), Math.round(x), Math.round(y), Math.round(size), Math.round(size), 0, 0, 1, 1, 0xFFFFFFFF);
    }

    private static DynamicTexture[] textures(String id) {
        if (Paint.dry()) return null;
        if (SPRITES.containsKey(id)) return SPRITES.get(id);
        DynamicTexture[] pair = null;
        try (InputStream in = Sprites.class.getResourceAsStream("/atw-rebrand/icons/" + id + ".png")) {
            if (in != null) {
                BufferedImage image = ImageIO.read(in), shape = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) shape.setRGB(x, y, image.getRGB(x, y) | 0xFFFFFF);
                pair = new DynamicTexture[]{new DynamicTexture(image), new DynamicTexture(shape)};
            }
        } catch (java.io.IOException unreadable) { }
        SPRITES.put(id, pair);
        return pair;
    }

    /** The signed-in player's face in the design's dark frame. */
    static void face(float x, float y, float size) { face(Faces.own(), x, y, size); }

    /** A face from a skin texture; the stock avatar until there is one. */
    static void face(Object skin, float x, float y, float size) {
        if (skin == null) {
            DynamicTexture[] pair = textures("avatar");
            // The stock face without its frame, 18 of its 24 pixels.
            if (pair != null) Paint.texture(pair[0].getGlTextureId(), Math.round(x), Math.round(y), size, size, 3 / 24f, 3 / 24f, 21 / 24f, 21 / 24f, 0xFFFFFFFF);
            return;
        }
        float in = size / 18, side = size - 2 * in;
        Paint.begin();
        Paint.rect(x, y, size, size, 0xFF15151F);
        Paint.end();
        int id = Textures.game(skin);
        Paint.texture(id, x + in, y + in, side, side, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f, 0xFFFFFFFF);
        Paint.texture(id, x + in, y + in, side, side, 40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f, 0xFFFFFFFF);
    }
}
