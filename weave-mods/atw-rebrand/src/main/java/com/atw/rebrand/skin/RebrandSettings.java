package com.atw.rebrand.skin;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** This menu's own card. Both settings live in config/theme.json, shared with the launcher. */
final class RebrandSettings {
    private RebrandSettings() {}

    static Map<String, Object> describe() {
        return Map.of("id", "atw-rebrand", "name", "ATW Menu", "about", "The look and sound of these menus. The launcher uses the same color and sounds.", "settings", List.of(
                Map.of("type", "accent", "name", "Accent color", "text", "The color of main buttons and switches.",
                        "get", (Supplier<Object>) Theme::accent, "set", (Consumer<Object>) color -> { if (!Theme.choose((Theme.Accent) color)) throw new IllegalArgumentException("Couldn't save the color"); }, "default", Theme.Accent.BLUE),
                Map.of("type", "switch", "name", "Interface sounds", "text", "Soft clicks on buttons, and a sound when the game starts and closes.",
                        "get", (Supplier<Object>) Theme::sounds, "set", (Consumer<Object>) on -> { if (!Theme.sounds((Boolean) on)) throw new IllegalArgumentException("Couldn't save this"); }, "default", true)));
    }
}
