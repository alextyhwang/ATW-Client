package io.github.nilsen84.nohitdelay;

import java.util.Map;

/** No Hit Delay's page in the ATW menu, which finds it at runtime. The format is in weave-mods/MODULE_SETTINGS.md. */
public final class NoHitDelaySettings {
    private NoHitDelaySettings() {}

    public static Map<String, Object> describe() {
        return Map.of("id", "nohitdelay", "name", "No Hit Delay",
                "about", "Removes the short wait Minecraft adds after a missed click. It is set up while the game starts, so adding or removing it takes a restart.");
    }
}
