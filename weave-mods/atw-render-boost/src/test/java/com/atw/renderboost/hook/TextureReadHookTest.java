package com.atw.renderboost.hook;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TextureReadHookTest {
    @Test void fullImagesTranslatedSubimagesAndStripsMatchJava2D() {
        Random random = new Random(189);
        int[] pixels = new int[37 * 19];
        for (int i = 0; i < pixels.length; i++) pixels[i] = random.nextInt();
        pixels[0] = 0x00123456;
        pixels[1] = 0x01123456;
        for (int type = BufferedImage.TYPE_INT_RGB; type <= BufferedImage.TYPE_BYTE_INDEXED; type++) {
            BufferedImage image = new BufferedImage(37, 19, type);
            image.setRGB(0, 0, 37, 19, pixels, 0, 37);
            compare(image, 0, 0, 37, 19, 0, 37);
            compare(image, 0, 9, 37, 10, 0, 37);
            compare(image.getSubimage(7, 5, 27, 11), 0, 3, 27, 8, 0, 27);
            compare(image, 4, 2, 13, 6, 1, 18);
        }
    }

    private static void compare(BufferedImage image, int x, int y, int w, int h, int offset, int stride) {
        int[] wanted = new int[offset + h * stride + 8];
        Arrays.fill(wanted, 0x12abcdef);
        int[] result = wanted.clone();
        image.getRGB(x, y, w, h, wanted, offset, stride);
        assertSame(result, TexturePixels.read(image, x, y, w, h, result, offset, stride));
        assertArrayEquals(wanted, result, "Image type " + image.getType());
    }

    @Test void customImageAndInvalidArgumentSemanticsStayWithJava2D() {
        BufferedImage custom = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB) {
            @Override public int[] getRGB(int x, int y, int w, int h, int[] data, int off, int stride) {
                return new int[]{42};
            }
        };
        assertArrayEquals(new int[]{42}, TexturePixels.read(custom, 0, 0, 2, 2, new int[4], 0, 2));
        BufferedImage standard = new BufferedImage(3, 3, BufferedImage.TYPE_INT_ARGB);
        assertArrayEquals(new int[9], TexturePixels.read(standard, 0, 0, 3, 3, null, 0, 3));
        assertThrows(ArrayIndexOutOfBoundsException.class,
                () -> TexturePixels.read(standard, 0, 0, 3, 3, new int[2], 0, 3));
    }

    @Test void mappedClassesVerifyAndOnlyUploadEntryPointsAreChanged() throws Exception {
        File jar = new File(System.getProperty("atwboost.namePrepMappedJar", ""));
        assumeTrue(jar.isFile());
        try (ZipFile zip = new ZipFile(jar)) {
            for (String owner : new String[]{TextureReadHook.UPLOAD, TextureReadHook.DYNAMIC}) {
                ClassNode node = new ClassNode();
                try (InputStream in = zip.getInputStream(zip.getEntry(owner + ".class"))) {
                    new ClassReader(in).accept(node, 0);
                }
                int patches = 0;
                for (MethodNode method : node.methods) {
                    assertFalse(TextureReadHook.patch("other", method));
                    if (!TextureReadHook.patch(node.name, method)) continue;
                    patches++;
                    assertFalse(TextureReadHook.patch(node.name, method));
                    new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
                }
                assertEquals(1, patches);
            }
        }
    }
}
