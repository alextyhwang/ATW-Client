package com.atw.feel;

import java.util.Map;

/** Low Ping Feel's card in the ATW menu, which finds it at runtime. The format is in weave-mods/MODULE_SETTINGS.md. Always on, so without a switch. */
public final class FeelSettings {
    private FeelSettings() {}

    public static Map<String, Object> describe() {
        return Map.of("id", "atw-feel", "name", "Low Ping Feel", "about", "Shows hits and thrown things at once instead of when the server answers.");
    }
}
