package com.github.koxx12dev;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Raw Input's page in the ATW menu, which finds it at runtime. The format is in weave-mods/MODULE_SETTINGS.md. */
public final class RawInputSettings {
    private RawInputSettings() {}

    public static Map<String, Object> describe() {
        boolean windows = System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("windows");
        if (RawInput.isLinux())
            return Map.of("id", "rawinput", "name", "Raw Input", "about", "Reads your mouse directly, so your desktop's pointer speed and acceleration do not change your aim.", "settings", List.of());
        return Map.of("id", "rawinput", "name", "Raw Input",
                "about", windows ? "Reads your mouse directly, so Windows pointer speed and acceleration do not change your aim." : "Reads the mouse directly on Windows. It does nothing on this computer.",
                "settings", !windows ? List.of() : List.of(
                        Map.of("type", "button", "name", "Mouse", "text", "Use this after plugging in another mouse, then move it.", "label", "Find again",
                                "note", (Supplier<Object>) () -> RawInput.mouse == null ? "Move your mouse in a world" : "Found",
                                "press", (Supplier<Object>) () -> {
                                    RawInput.rescan();
                                    return "";
                                })));
    }
}
