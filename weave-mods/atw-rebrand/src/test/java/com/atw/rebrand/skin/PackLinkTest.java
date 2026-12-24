package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Reads what src/core/packs/packservice.cpp writes. */
class PackLinkTest {
    @Test void rowsAndIconsArriveAsTheLauncherSendsThem() throws Exception {
        PackLink link = new PackLink();
        link.take("{\"icon\":\"a1\",\"is\":\"icon\",\"png\":\"iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==\"}");
        assertNotNull(link.icon("a1"));
        assertNull(link.state(), "an icon alone changes no row");
        link.take("{\"busy\":false,\"hint\":\"Search 2 packs\",\"incompatible\":[],\"is\":\"rows\",\"packs\":[\"!  \\u00a7bOne.zip\"],\"rows\":["
                + "{\"kind\":\"header\",\"text\":\"In use\"},"
                + "{\"active\":true,\"description\":\"two\\nlines\",\"first\":true,\"icon\":\"a1\",\"installed\":\"!  \\u00a7bOne.zip\",\"key\":\"!  \\u00a7bOne.zip\",\"kind\":\"pack\",\"last\":true,"
                + "\"name\":[{\"bold\":true,\"color\":5636095,\"text\":\"One\"},{\"bold\":false,\"color\":-1,\"text\":\" pack\"}],\"note\":\"Downloads\",\"tip\":\"C:\\\\x\",\"usable\":true,\"version\":\"1.6 - 1.8.9\",\"warn\":false}"
                + "],\"status\":\"ok\"}");
        PackLink.State state = link.state();
        assertEquals(List.of("!  \u00a7bOne.zip"), state.packs());
        assertEquals("Search 2 packs", state.hint());
        assertFalse(state.rows().get(0).pack());
        PackLink.Row row = state.rows().get(1);
        assertTrue(row.pack() && row.active && row.first && row.last && row.usable && !row.warn);
        assertEquals("One pack", row.plain());
        assertEquals(new PackLink.Span("One", 0x55FFFF, true), row.name.get(0));
        assertEquals("two lines", row.about, "one line in the list");
    }

    private static final String DOT = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";

    @Test void aCloserLookHasThePicturesThatThePackHas() throws Exception {
        PackLink link = new PackLink();
        assertNull(link.look());
        link.look("C:/packs/One.zip");
        link.take("{\"is\":\"look\",\"path\":\"C:/packs/Late.zip\",\"png\":\"\",\"items\":[],\"blocks\":[]}");
        assertNull(link.look(), "an answer about a pack that is no longer open");
        link.take("{\"is\":\"look\",\"path\":\"C:/packs/One.zip\",\"png\":\"\",\"items\":[\"" + DOT + "\"],\"blocks\":[]}");
        PackLooks.Look look = link.look();
        assertEquals("C:/packs/One.zip", look.path());
        assertNull(look.icon());
        assertEquals(1, look.items().size());
        assertFalse(look.empty());
        assertEquals("", link.size("C:/packs/One.zip"));
        link.take("{\"is\":\"size\",\"path\":\"C:/packs/One.zip\",\"text\":\"12 MB\"}");
        assertEquals("12 MB", link.size("C:/packs/One.zip"));
        assertEquals("", link.size("C:/packs/Two.zip"));
        assertNull(link.state(), "a look changes no row");
    }

    @Test void theBlocksLieBelowTheItems() {
        java.awt.image.BufferedImage red = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB), blue = new java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 256; i++) red.setRGB(i % 16, i / 16, 0xFFFF0000);
        for (int i = 0; i < 1024; i++) blue.setRGB(i % 32, i / 32, 0xFF0000FF);
        java.awt.image.BufferedImage picture = PackLooks.scene(new PackLooks.Look("", null, List.of(red), List.of(blue), null), 340, 191);
        for (int x : new int[] {0, 170, 339}) assertEquals(0xFF0000FF, picture.getRGB(x, 190), "the blocks reach from edge to edge");
        assertEquals(0xFFFF0000, picture.getRGB(170, 60), "one item is in the middle");
        assertNotEquals(0xFFFF0000, picture.getRGB(20, 60));
    }

    private static java.awt.image.BufferedImage filled(int width, int height, int color) {
        java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) out.setRGB(x, y, color);
        return out;
    }

    @Test void theItemsOfAnOverlayFillRowsAndASkyFillsTheRoom() {
        java.awt.image.BufferedImage red = filled(16, 16, 0xFFFF0000);
        for (float scale : new float[] {0.6f, 1, 2.1f}) {
            int width = Math.round(340 * scale), height = Math.round(191 * scale);
            java.awt.image.BufferedImage many = PackLooks.scene(new PackLooks.Look("", null, java.util.Collections.nCopies(18, red), List.of(), null), width, height);
            for (int row = 0; row < 3; row++) for (int column = 0; column < 6; column++)
                assertEquals(0xFFFF0000, many.getRGB(Math.round(width * (column + 0.5f) / 6), Math.round(height * (row + 0.5f) / 3)), column + " " + row + " at " + scale);
            assertNotEquals(0xFFFF0000, many.getRGB(Math.round(width / 6f), height / 2), "they keep apart");
            java.awt.image.BufferedImage sky = PackLooks.scene(new PackLooks.Look("", null, List.of(), List.of(), filled(56, 32, 0xFF0000FF)), width, height);
            for (int x : new int[] {1, width - 2}) for (int y : new int[] {1, height - 2}) assertEquals(0xFF0000FF, sky.getRGB(x, y));
            java.awt.image.BufferedImage page = PackLooks.scene(new PackLooks.Look("", null, List.of(), List.of(), filled(176, 166, 0xFF00FF00)), width, height);
            assertEquals(0xFF00FF00, page.getRGB(width / 2, height / 2));
            assertNotEquals(0xFF00FF00, page.getRGB(2, height / 2), "a page of the interface is shown whole");
        }
    }

    @Test void picturesOfAPackKeepSquarePixels() {
        for (float about : new float[] {36, 52, 68, 120, 156}) for (int pixels : new int[] {16, 32, 64, 128}) {
            int side = PackLooks.side(pixels, about);
            assertTrue(side % pixels == 0 || pixels % side == 0, pixels + " as " + side);
            assertTrue(side > about * 0.6f && side < about * 1.5f, pixels + " as " + side + " for " + about);
        }
    }
}
