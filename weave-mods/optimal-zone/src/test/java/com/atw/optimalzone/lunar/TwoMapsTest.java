package com.atw.optimalzone.lunar;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.optimalzone.OverlayConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.input.Keyboard;

class TwoMapsTest {
    @TempDir Path folder;

    private OverlayConfig ours(String saved) throws Exception {
        Path file = folder.resolve("atw-overlay.json");
        Files.writeString(file, saved);
        Method load = OverlayConfig.class.getDeclaredMethod("load", Path.class);
        load.setAccessible(true);
        return (OverlayConfig) load.invoke(null, file);
    }

    private static JsonObject lunar(String saved) { return new JsonParser().parse(saved).getAsJsonObject(); }

    @Test void ourMapKeepsItsCornerWhateverLunarsWasSetTo() throws Exception {
        JsonObject saved = lunar("{\"x\":-7.6,\"y\":7.1,\"position\":\"topRight\",\"options\":{\"scale\":\"1.27\",\"mapWidth\":\"9\",\"border\":false,\"playerMarkerType\":\"head\"}}");
        TwoMaps.join(saved, ours("{\"minimap\":true,\"mapCorner\":0,\"mapX\":0,\"mapY\":0}"), 640, 360);
        assertTrue(saved.get("enabled").getAsBoolean());
        assertEquals("topLeft", saved.get("position").getAsString());
        assertEquals(8, saved.get("x").getAsFloat());
        assertEquals(8, saved.get("y").getAsFloat());
        assertEquals("{\"playerMarkerType\":\"head\"}", saved.get("options").toString());
    }

    @Test void aDraggedMapStaysWhereItWas() throws Exception {
        JsonObject saved = new JsonObject();
        TwoMaps.join(saved, ours("{\"mapCorner\":4,\"mapX\":0.9,\"mapY\":0.8}"), 640, 360);
        assertEquals("bottomRight", saved.get("position").getAsString());
        // Lunar puts it at width - size - 2 + x.
        assertEquals(0.9F * (640 - 128), 640 - 128 - 2 + saved.get("x").getAsFloat(), 0.01);
        assertEquals(0.8F * (360 - 128), 360 - 128 - 2 + saved.get("y").getAsFloat(), 0.01);
    }

    @Test void lunarsMapWinsWhereItWasTheOneInUse() throws Exception {
        OverlayConfig ours = ours("{\"minimap\":false}");
        JsonObject saved = lunar("{\"enabled\":true,\"options\":{\"scale\":\"1.2\",\"mapWidth\":\"9\",\"mapZoom\":\"1.8\",\"mapShape\":\"circle\",\"fullView\":\"KEY_J\"}}");
        TwoMaps.join(saved, ours, 640, 360);
        assertTrue(saved.get("enabled").getAsBoolean());
        assertEquals("topRight", saved.get("position").getAsString(), "Lunar's own corner");
        assertFalse(saved.has("x"));
        JsonObject options = saved.getAsJsonObject("options");
        assertEquals(1.35F, options.get("scale").getAsFloat(), 0.001);
        assertEquals("circle", options.get("mapShape").getAsString());
        assertFalse(options.has("fullView") || options.has("mapZoom") || options.has("mapWidth"));
        assertEquals(Keyboard.KEY_J, ours.bigMapKey);
        assertEquals(2, ours.smallZoom);
    }

    @Test void bothOffStaysOff() throws Exception {
        JsonObject saved = new JsonObject();
        TwoMaps.join(saved, ours("{\"enabled\":false}"), 640, 360);
        assertFalse(saved.get("enabled").getAsBoolean());
    }
}
