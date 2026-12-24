package com.atw.rebrand.look;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import javax.imageio.ImageIO;

/** One skin: the file as it is sent, the 64 x 64 picture as the game draws it, and the arms. */
public final class SkinImage {
    /** Minecraft's own skin for the account, which has no file. */
    public static final SkinImage DEFAULT = new SkinImage("default", null, null, false);

    /** Generous for a skin file; it only stops someone from opening a photo by mistake. */
    static final int MOST_BYTES = 1 << 20;
    /** Larger uploads are reported to be refused, so the picture is packed again without extras. */
    static final int SENT_BYTES = 24_576;
    private static final int[] SIGNATURE = {0x89, 'P', 'N', 'G', 13, 10, 26, 10};

    public final String id;
    public final boolean slim;
    public final BufferedImage picture;
    final byte[] png;
    private BufferedImage front;

    private SkinImage(String id, byte[] png, BufferedImage picture, boolean slim) {
        this.id = id; this.png = png; this.picture = picture; this.slim = slim;
    }

    /** Says in plain words why a file cannot be a skin. */
    public static final class Unusable extends IOException {
        Unusable(String message) { super(message); }
    }

    /** Reads a skin and guesses its arms from the pixels only Classic arms use. */
    public static SkinImage read(byte[] file) throws Unusable {
        int[] size = size(file);
        if (size[0] != 64 || size[1] != 64 && size[1] != 32)
            throw new Unusable("A skin must be 64x64 or 64x32 pixels. This picture is " + size[0] + "x" + size[1] + ".");
        BufferedImage image = decode(file);
        if (image.getWidth() != size[0] || image.getHeight() != size[1]) throw new Unusable("This file is damaged.");
        byte[] sent = file;
        if (file.length > SENT_BYTES) try {
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            ImageIO.write(copy(image, size[1]), "png", packed);
            sent = packed.toByteArray();
        } catch (IOException impossible) { throw new Unusable("This picture could not be read."); }
        boolean slim = size[1] == 64 && empty(image, 54, 20, 56, 32);
        return new SkinImage(id(image, size[1]), sent, drawable(image), slim);
    }

    /** Capes are drawn as they come; only their size is checked. */
    static BufferedImage cape(byte[] file) throws Unusable {
        int[] size = size(file);
        if (size[0] < 22 || size[1] < 17 || size[0] > 2048 || size[1] > 2048) throw new Unusable("Not a cape.");
        return copy(decode(file), size[1]);
    }

    public SkinImage withArms(boolean slim) { return slim == this.slim || png == null ? this : new SkinImage(id, png, picture, slim); }

    /** The skin and its arms as one word. */
    String key() { return id + (slim ? "-slim" : "-classic"); }

    public boolean same(SkinImage other) { return other != null && id.equals(other.id) && slim == other.slim; }

    // ---- Small flat pictures for the lists ----

    /** The front of the player, 16 x 32 pixels. */
    public synchronized BufferedImage front() {
        if (front != null || picture == null) return front;
        BufferedImage out = new BufferedImage(16, 32, BufferedImage.TYPE_INT_ARGB);
        int arm = slim ? 3 : 4;
        for (int layer = 0; layer < 2; layer++) {
            boolean outer = layer == 1;
            piece(out, outer ? 40 : 8, 8, 8, 8, 4, 0);
            piece(out, 20, outer ? 36 : 20, 8, 12, 4, 8);
            piece(out, 44, outer ? 36 : 20, arm, 12, 4 - arm, 8);
            piece(out, outer ? 52 : 36, 52, arm, 12, 12, 8);
            piece(out, 4, outer ? 36 : 20, 4, 12, 4, 20);
            piece(out, outer ? 4 : 20, 52, 4, 12, 8, 20);
        }
        return front = out;
    }

    private void piece(BufferedImage out, int u, int v, int w, int h, int atX, int atY) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int color = picture.getRGB(u + x, v + y);
            // The game leaves out pixels this faint and blends the rest.
            if (color >>> 24 > 25) out.setRGB(atX + x, atY + y, over(color, out.getRGB(atX + x, atY + y)));
        }
    }

    private static int over(int top, int below) {
        int a = top >>> 24, b = (below >>> 24) * (255 - a) / 255, sum = a + b, result = sum << 24;
        if (sum == 0) return 0;
        for (int shift = 0; shift < 24; shift += 8) result |= ((top >> shift & 255) * a + (below >> shift & 255) * b) / sum << shift;
        return result;
    }

    /** The outside of a cape: 10 x 16 pixels, or as many times that as the picture is larger. */
    public static BufferedImage outside(BufferedImage cape) {
        int size = Math.max(1, cape.getWidth() / 64);
        BufferedImage out = new BufferedImage(10 * size, 16 * size, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < out.getHeight(); y++) for (int x = 0; x < out.getWidth(); x++)
            if (x + size < cape.getWidth() && y + size < cape.getHeight()) out.setRGB(x, y, cape.getRGB(x + size, y + size));
        return out;
    }

    /** Width and height from the file's header, before anything is unpacked. */
    private static int[] size(byte[] file) throws Unusable {
        if (file.length > MOST_BYTES) throw new Unusable("This file is too large for a skin.");
        boolean png = file.length > 33;
        for (int i = 0; png && i < SIGNATURE.length; i++) png = (file[i] & 255) == SIGNATURE[i];
        if (!png || file[12] != 'I' || file[13] != 'H' || file[14] != 'D' || file[15] != 'R') throw new Unusable("This is not a PNG picture.");
        return new int[]{number(file, 16), number(file, 20)};
    }

    private static int number(byte[] file, int at) {
        return (file[at] & 255) << 24 | (file[at + 1] & 255) << 16 | (file[at + 2] & 255) << 8 | file[at + 3] & 255;
    }

    private static BufferedImage decode(byte[] file) throws Unusable {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(file));
            if (image != null) return image;
        } catch (IOException | RuntimeException damaged) { }
        throw new Unusable("This file is damaged.");
    }

    private static BufferedImage copy(BufferedImage image, int height) {
        BufferedImage out = new BufferedImage(image.getWidth(), height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < Math.min(height, image.getHeight()); y++) for (int x = 0; x < image.getWidth(); x++) out.setRGB(x, y, image.getRGB(x, y));
        return out;
    }

    // ---- What Minecraft does to every skin before drawing it ----

    private static final int[][] OPAQUE = {{0, 0, 32, 16}, {0, 16, 64, 32}, {16, 48, 48, 64}};
    private static final int[][] LAYERS = {{32, 0, 64, 16}, {0, 32, 16, 48}, {16, 32, 40, 48}, {40, 32, 56, 48}, {0, 48, 16, 64}, {48, 48, 64, 64}};
    /** Old skins draw one arm and one leg; the other side is a mirror image. To x, to y, from x, from y, width, height. */
    private static final int[][] MIRRORED = {{20, 48, 4, 16, 4, 4}, {24, 48, 8, 16, 4, 4}, {16, 52, 8, 20, 4, 12}, {20, 52, 4, 20, 4, 12}, {24, 52, 0, 20, 4, 12}, {28, 52, 12, 20, 4, 12},
            {36, 48, 44, 16, 4, 4}, {40, 48, 48, 16, 4, 4}, {32, 52, 48, 20, 4, 12}, {36, 52, 44, 20, 4, 12}, {40, 52, 40, 20, 4, 12}, {44, 52, 52, 20, 4, 12}};

    private static BufferedImage drawable(BufferedImage image) {
        BufferedImage out = copy(image, 64);
        if (image.getHeight() == 32) for (int[] m : MIRRORED) for (int y = 0; y < m[5]; y++) for (int x = 0; x < m[4]; x++)
            out.setRGB(m[0] + x, m[1] + y, image.getRGB(m[2] + m[4] - 1 - x, m[3] + y));
        // A layer painted without any transparency was never meant to be worn; a full black hat is the usual case.
        for (int[] layer : LAYERS) if (solid(out, layer)) paint(out, layer, 0, 0xFFFFFF);
        for (int[] part : OPAQUE) paint(out, part, 0xFF000000, -1);
        return out;
    }

    private static void paint(BufferedImage image, int[] area, int or, int and) {
        for (int y = area[1]; y < area[3]; y++) for (int x = area[0]; x < area[2]; x++) image.setRGB(x, y, image.getRGB(x, y) & and | or);
    }

    private static boolean solid(BufferedImage image, int[] area) {
        for (int y = area[1]; y < area[3]; y++) for (int x = area[0]; x < area[2]; x++) if (image.getRGB(x, y) >>> 24 < 128) return false;
        return true;
    }

    private static boolean empty(BufferedImage image, int left, int top, int right, int bottom) {
        for (int y = top; y < bottom; y++) for (int x = left; x < right; x++) if (image.getRGB(x, y) >>> 24 != 0) return false;
        return true;
    }

    /** From what is seen, so a file that Minecraft or a painting program packed again is still the same skin. */
    private static String id(BufferedImage image, int height) {
        java.nio.ByteBuffer pixels = java.nio.ByteBuffer.allocate(64 * height * 4);
        for (int color : image.getRGB(0, 0, 64, height, null, 0, 64)) pixels.putInt(color >>> 24 == 0 ? 0 : color);
        return hash(pixels.array());
    }

    static String hash(byte[] bytes) {
        try {
            StringBuilder out = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) if (out.length() < 24) out.append(String.format("%02x", b));
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
