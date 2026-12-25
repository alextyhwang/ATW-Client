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
    private List<Map<String, Object>> rows() {
        return OverlaySettings.describe(mod).stream().flatMap(module -> ((List<Map<String, Object>>) module.get("settings")).stream()).toList();
    }

    private Map<String, Object> module(String id) {
        return OverlaySettings.describe(mod).stream().filter(module -> module.get("id").equals(id)).findFirst().orElseThrow();
    }

    private Map<String, Object> row(String name) {
        return rows().stream().filter(row -> row.get("name").equals(name)).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static void choose(Map<String, Object> row, Object value) { ((Consumer<Object>) row.get("set")).accept(value); }

    private static Object now(Map<String, Object> row) { return ((Supplier<?>) row.get("get")).get(); }

    @Test void everythingStartsAsItAlwaysDid() {
        assertTrue(mod.isChamsEnabled() && mod.isMinimapEnabled() && mod.isOptimalZoneEnabled() && mod.isProjectilesEnabled() && mod.isInvisOverlayEnabled());
        assertEquals("diorama", mod.minimap().mapStyle());
        assertEquals(Keyboard.KEY_M, mod.config().bigMapKey);
        assertFalse(Files.exists(file), "looking changes nothing");
    }

    @Test void everySettingStandsAtItsDefaultAndCanBeRead() {
        // Lunar is not here, so what is asked of its minimap has no answer.
        for (Map<String, Object> row : rows())
            if (row.containsKey("default") && !List.of("Reuse player boxes for paths", "Animals and monsters").contains(row.get("name"))) assertEquals(row.get("default"), now(row), row.get("name").toString());
    }

    @Test void eachPartIsAModWithItsOwnSwitch() {
        assertEquals(List.of("atw-outlines", "atw-aim", "atw-paths", "atw-alerts", "minimap"), OverlaySettings.describe(mod).stream().map(module -> module.get("id")).toList());
        choose(module("atw-aim"), false);
        choose(module("atw-alerts"), false);
        assertFalse(mod.isOptimalZoneEnabled() || mod.config().alerts);
        assertTrue(mod.isChamsEnabled() && mod.isProjectilesEnabled() && mod.isMinimapEnabled());
        choose(module("atw-outlines"), false);
        assertFalse(mod.isChamsEnabled() || mod.isInvisOverlayEnabled());
        mod.toggleChams();
        assertTrue(mod.isChamsEnabled() && Boolean.TRUE.equals(now(module("atw-outlines"))), "the command switches the mod on with it");
        assertFalse(mod.isInvisOverlayEnabled(), "and nothing else");
        assertEquals("minimap", module("minimap").get("lunar"));
        OverlayConfig next = OverlayConfig.load(file);
        assertFalse(next.optimalZone || next.alerts || next.invisible);
        assertTrue(next.outlines && next.chams);
    }

    @Test void theOneSwitchOfBeforeBecomesOneForEach() throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"enabled\":false,\"chams\":true,\"invisible\":true,\"optimalZone\":false,\"projectiles\":true,\"minimap\":true}");
        OverlayConfig off = OverlayConfig.load(file);
        assertFalse(off.outlines || off.optimalZone || off.projectiles || off.alerts || off.minimap);
        off.save();
        OverlayConfig next = OverlayConfig.load(file);
        assertTrue(next.flipAll());
        assertTrue(next.outlines && next.projectiles && next.minimap && next.alerts, "what was on comes back");
        assertFalse(next.optimalZone, "and what was off stays off");
        Files.writeString(file, "{\"enabled\":true,\"chams\":false,\"invisible\":false}");
        OverlayConfig outlines = OverlayConfig.load(file);
        assertFalse(outlines.outlines);
        assertTrue(outlines.chams && outlines.invisible, "its switch shows both kinds again");
        Files.writeString(file, "{\"enabled\":false,\"chams\":false,\"invisible\":false,\"optimalZone\":false,\"projectiles\":false,\"alerts\":false,\"minimap\":false}");
        assertFalse(OverlayConfig.load(file).projectiles, "nothing was on, so nothing goes on");
    }

    @Test void commandsAndMenuChangeTheSameSettingAndItLasts() {
        Map<String, Object> chams = row("Show players through walls"), style = row("Map style");
        mod.toggleChams();
        assertEquals(false, now(chams));
        choose(chams, true);
        assertEquals("Shape", now(row("Behind walls")));
        choose(row("Behind walls"), "Whole player");
        assertEquals(0, mod.config().behindWalls);
        choose(row("Behind walls"), "Outline");
        assertTrue(mod.isChamsEnabled());
        choose(chams, false);
        mod.setMinimapStyle("classic");
        assertEquals("Flat", now(style));
        mod.toggleMinimapTerrain();
        assertEquals("No blocks", now(style));
        assertFalse(mod.minimap().isTerrainEnabled());
        choose(row("Big map"), Keyboard.KEY_B);
        OverlayConfig next = OverlayConfig.load(file);
        assertFalse(next.chams || next.diorama || next.terrain);
        assertEquals(2, next.behindWalls);
        assertTrue(next.outlines && next.minimap);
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
        Map<String, Object> small = row("Zoom"), big = row("Big map zoom");
        mod.minimap().zoom("in");
        assertEquals("Normal", now(small), "one step in from automatic");
        choose(small, "Closest");
        assertEquals(1, mod.minimap().zoomLevel(false));
        choose(big, "Normal");
        mod.minimap().zoom("auto");
        assertEquals("Automatic", now(small));
        assertEquals("Farthest", now(big));
        choose(small, "Close");
        choose(big, "Far");
        mod.minimap().zoom("auto");
        mod.changed();
        assertEquals("Automatic", now(small), "the key counts until the page says something else");
        OverlayConfig next = OverlayConfig.load(file);
        assertEquals(2, next.smallZoom);
        assertEquals(3, next.bigZoom);
    }
}
