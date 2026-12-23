package com.atw.levelhead;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.atw.levelhead.config.LevelHeadConfig;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class LevelHeadSettingsTest {
    private static final String KEY = "11111111-2222-3333-4444-555555555555";
    private final ATWLevelHead mod = mock(ATWLevelHead.class);
    private final LevelHeadConfig config = new LevelHeadConfig();

    @SuppressWarnings("unchecked")
    private Map<String, Object> row(String name) {
        when(mod.getConfig()).thenReturn(config);
        return ((List<Map<String, Object>>) LevelHeadSettings.describe(mod).get("settings")).stream().filter(row -> row.get("name").equals(name)).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static void choose(Map<String, Object> row, Object value) { ((Consumer<Object>) row.get("set")).accept(value); }

    @Test void theKeyGoesInButNeverComesBackOut() {
        Map<String, Object> row = row("API key");
        choose(row, KEY);
        verify(mod).setHypixelApiKey(KEY);
        when(mod.hasHypixelApiKey()).thenReturn(true);
        assertEquals("************", ((Supplier<?>) row.get("get")).get());
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> choose(row, "not-a-key"));
        assertFalse(refused.getMessage().contains("not-a-key"));
        choose(row, "");
        verify(mod).clearHypixelApiKey();
    }

    @Test void testingWithoutAKeyAsksNobody() {
        assertEquals("Add a key first", ((Supplier<?>) row("Test the key").get("press")).get());
        verify(mod, never()).checkHypixelApiKey(any());
    }

    @Test void modeUsesTheCommandsPath() {
        Map<String, Object> row = row("Show");
        assertEquals("Bed Wars stats", ((Supplier<?>) row.get("get")).get());
        choose(row, "Network level");
        verify(mod).setDisplayMode("level");
    }

    @Test void beingOffIsSavedAndOlderFilesStayOn() {
        assertTrue(new LevelHeadConfig().isEnabled());
        LevelHeadConfig off = LevelHeadConfig.load();
        off.setEnabled(false);
        off.save();
        assertFalse(LevelHeadConfig.load().isEnabled());
        off.setEnabled(true);
        off.save();
        assertTrue(LevelHeadConfig.load().isEnabled());
    }
}
