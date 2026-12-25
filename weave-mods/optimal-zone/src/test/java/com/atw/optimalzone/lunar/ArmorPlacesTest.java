package com.atw.optimalzone.lunar;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class ArmorPlacesTest {
    /** As every package up to v14 brought it. */
    private static final String OLD = "{\"x\":-340.90002,\"y\":-60.02002,\"position\":\"bottomRight\",\"options\":{\"scale\":\"1.5\"},"
            + "\"ARMORSTATUS_HELMET_CHILD\":{\"x\":-116.900085,\"y\":-19.369507,\"position\":\"bottomCenterRight\",\"options\":{\"scale\":\"1.5\"}},"
            + "\"ARMORSTATUS_CHESTPLATE_CHILD\":{\"x\":-118.50006,\"y\":1.0348701,\"position\":\"bottomCenterRight\",\"options\":{\"scale\":\"1.47\"}},"
            + "\"ARMORSTATUS_LEGGINGS_CHILD\":{\"x\":-474.78003,\"y\":-19.315369,\"position\":\"bottomRight\",\"options\":{\"scale\":\"1.5\"}},"
            + "\"ARMORSTATUS_BOOTS_CHILD\":{\"x\":-473.78006,\"y\":1.6445923,\"position\":\"bottomRight\",\"options\":{\"scale\":\"1.5\"}}}";

    private static JsonObject read(String text) { return new JsonParser().parse(text).getAsJsonObject(); }

    @Test void theOldPlacesBecomeAMirrorAndNothingElseChanges() {
        JsonObject saved = read(OLD);
        assertTrue(ArmorPlaces.repair(saved));
        JsonObject legs = saved.getAsJsonObject("ARMORSTATUS_LEGGINGS_CHILD"), boots = saved.getAsJsonObject("ARMORSTATUS_BOOTS_CHILD");
        assertEquals("bottomCenterLeft", legs.get("position").getAsString());
        assertEquals(116.900085, legs.get("x").getAsDouble(), 1e-6);
        assertEquals(-19.369507, legs.get("y").getAsDouble(), 1e-6);
        assertEquals("bottomCenterLeft", boots.get("position").getAsString());
        assertEquals(118.50006, boots.get("x").getAsDouble(), 1e-6);
        assertEquals("1.5", legs.getAsJsonObject("options").get("scale").getAsString());
        JsonObject before = read(OLD);
        for (String same : new String[]{"x", "y", "position", "options", "ARMORSTATUS_HELMET_CHILD", "ARMORSTATUS_CHESTPLATE_CHILD"}) assertEquals(before.get(same), saved.get(same));
        assertFalse(ArmorPlaces.repair(saved), "once");
    }

    @Test void whoeverMovedOneOfThemKeepsAllOfThem() {
        for (String[] change : new String[][]{{"-116.900085", "-116.8"}, {"1.0348701", "4"}, {"-474.78003", "-474.9"}, {"1.6445923", "0"}, {"\"x\":-473.78006,\"y\":1.6445923,\"position\":\"bottomRight\"", "\"x\":-473.78006,\"y\":1.6445923,\"position\":\"bottomLeft\""}}) {
            JsonObject saved = read(OLD.replace(change[0], change[1]));
            String before = saved.toString();
            assertFalse(ArmorPlaces.repair(saved));
            assertEquals(before, saved.toString());
        }
    }

    @Test void aProfileThatSaysLessStaysAsItIs() {
        for (String text : new String[]{"{}", "{\"ARMORSTATUS_HELMET_CHILD\":{}}", OLD.replace("ARMORSTATUS_BOOTS_CHILD", "OTHER"), OLD.replace("\"x\":-474.78003", "\"x\":\"far\"")}) {
            JsonObject saved = read(text);
            String before = saved.toString();
            assertDoesNotThrow(() -> ArmorPlaces.loading(saved));
            assertEquals(before, saved.toString());
        }
        assertDoesNotThrow(() -> ArmorPlaces.loading(null));
    }
}
