package com.atw.optimalzone;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.optimalzone.render.PlayerMinimapRenderer;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.input.Keyboard;

class OverlaySettingsTest {
    @TempDir Path folder;
    private Path file;
    private OptimalZoneMod mod;

    @BeforeEach void start() throws Exception {
        file = folder.resolve(".weave/atw-overlay.json");
        mod = new OptimalZoneMod();
        set("config", OverlayConfig.load(file));
        set("minimapRenderer", new PlayerMinimapRenderer(mod, null));
    }

    private void set(String name, Object value) throws Exception {
        Field field = OptimalZoneMod.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(mod, value);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> row(String name) {
        return ((List<Map<String, Object>>) OverlaySettings.describe(mod).get("settings")).stream().filter(row -> row.get("name").equals(name)).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static void choose(Map<String, Object> row, Object value) { ((Consumer<Object>) row.get("set")).accept(value); }

    private static Object now(Map<String, Object> row) { return ((Supplier<?>) row.get("get")).get(); }

    @Test void everythingStartsAsItAlwaysDid() {
        assertTrue(mod.isEnabled() && mod.isChamsEnabled() && mod.isMinimapEnabled() && mod.isOptimalZoneEnabled() && mod.isProjectilesEnabled() && mod.isInvisOverlayEnabled());
        assertEquals("diorama", mod.minimap().mapStyle());
        assertEquals(Keyboard.KEY_M, mod.config().bigMapKey);
        assertFalse(Files.exists(file), "looking changes nothing");
    }

    @SuppressWarnings("unchecked")
    @Test void everySettingStandsAtItsDefaultAndCanBeRead() {
        for (Map<String, Object> row : (List<Map<String, Object>>) OverlaySettings.describe(mod).get("settings"))
            if (row.containsKey("default") && !row.get("name").equals("Reuse player boxes for paths")) assertEquals(row.get("default"), now(row), row.get("name").toString());
    }

    @Test void commandsAndMenuChangeTheSameSettingAndItLasts() {
        Map<String, Object> chams = row("Show players through walls"), style = row("Map style"), terrain = row("Blocks on the map");
        mod.toggleChams();
        assertEquals(false, now(chams));
        choose(chams, true);
        assertTrue(mod.isChamsEnabled());
        choose(chams, false);
        mod.setMinimapStyle("classic");
        assertEquals("Flat", now(style));
        mod.toggleMinimapTerrain();
        assertEquals(false, now(terrain));
        assertFalse(mod.minimap().isTerrainEnabled());
        choose(row("Big map"), Keyboard.KEY_B);
        OverlayConfig next = OverlayConfig.load(file);
        assertFalse(next.chams || next.diorama || next.terrain);
        assertTrue(next.enabled && next.minimap);
        assertEquals(Keyboard.KEY_B, next.bigMapKey);
    }

    @Test void damagedFilesAndBadKeysFallBack() throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"chams\":false,");
        assertTrue(OverlayConfig.load(file).chams);
        Files.writeString(file, "{\"chams\":false,\"bigMapKey\":9999}");
        assertFalse(OverlayConfig.load(file).chams);
        assertEquals(Keyboard.KEY_M, OverlayConfig.load(file).bigMapKey);
    }

    @Test void anOldFileWithoutAMapStyleGetsTheAngledMap() throws Exception {
        Files.createDirectories(file.getParent());
        Files.write(file, "{\"enabled\":true,\"minimap\":true,\"terrain\":true}".getBytes());
        assertTrue(OverlayConfig.load(file).diorama);
        Files.write(file, "{\"diorama\":false}".getBytes());
        assertFalse(OverlayConfig.load(file).diorama, "a choice stays");
    }

    @Test void cavesAndRoomsStartAutomaticAndStayOffOnceOff() throws Exception {
        assertEquals("Automatic", now(row("Caves and rooms")));
        choose(row("Caves and rooms"), "Off");
        assertFalse(OverlayConfig.load(file).rooms);
        Files.write(file, "{\"diorama\":true}".getBytes());
        assertTrue(OverlayConfig.load(file).rooms, "a file from before the setting");
    }

    @Test void zoomChoicesFollowTheKeys() {
        Map<String, Object> small = row("Map zoom"), big = row("Big map zoom");
        mod.minimap().zoom("in");
        assertEquals("Normal", now(small), "one step in from automatic");
        choose(small, "Closest");
        assertEquals(1, mod.minimap().zoomLevel(false));
        choose(big, "Normal");
        mod.minimap().zoom("auto");
        assertEquals("Automatic", now(small));
        assertEquals("Farthest", now(big));
    }
}
