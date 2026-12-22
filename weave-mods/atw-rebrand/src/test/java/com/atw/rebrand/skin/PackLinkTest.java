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
}
