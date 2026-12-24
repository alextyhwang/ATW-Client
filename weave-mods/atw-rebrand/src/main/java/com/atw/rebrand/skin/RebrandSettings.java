package com.atw.rebrand.skin;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** This menu's own card. Both settings live in config/theme.json, shared with the launcher. */
final class RebrandSettings {
    private RebrandSettings() {}

    static Map<String, Object> describe() {
        return Map.of("id", "atw-rebrand", "name", "ATW Menu", "about", "Sets the color of the menus and turns button sounds on or off.", "settings", List.of(
                Map.of("type", "accent", "name", "Accent color",
                        "get", (Supplier<Object>) Theme::accent, "set", (Consumer<Object>) color -> { if (!Theme.choose((Theme.Accent) color)) throw new IllegalArgumentException("Couldn't save the color"); }, "default", Theme.Accent.BLUE),
                Map.of("type", "switch", "name", "Interface sounds",
                        "get", (Supplier<Object>) Theme::sounds, "set", (Consumer<Object>) on -> { if (!Theme.sounds((Boolean) on)) throw new IllegalArgumentException("Couldn't save this"); }, "default", true)));
    }
}
