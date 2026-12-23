package com.atw.renderboost;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.renderboost.cache.NameParseRuntime;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class BoostSettingsTest {
    @SuppressWarnings("unchecked")
    @Test void everySwitchReadsAndSetsItsOwnRequestAndStartsAtItsDefault() {
        Map<String, Object> page = BoostSettings.describe();
        assertFalse(page.containsKey("set"), "always on");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) page.get("settings");
        Object[] switches = rows.stream().filter(row -> row.get("type").equals("switch")).toArray();
        assertEquals(6, switches.length);
        for (Object item : switches) {
            Map<String, Object> row = (Map<String, Object>) item;
            Supplier<Object> get = (Supplier<Object>) row.get("get");
            Consumer<Object> set = (Consumer<Object>) row.get("set");
            Object standard = row.get("default");
            assertEquals(standard, get.get(), row.get("name").toString());
            set.accept(!(Boolean) standard);
            assertEquals(!(Boolean) standard, get.get());
            for (Object other : switches) if (other != item)
                assertEquals(((Map<String, Object>) other).get("default"), ((Supplier<Object>) ((Map<String, Object>) other).get("get")).get(), "only one changes");
            set.accept(standard);
        }
        assertTrue(NameParseRuntime.requested);
    }
}
