package io.github.nilsen84.nohitdelay;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** No Hit Delay's page in the ATW menu, which finds it at runtime. The format is in weave-mods/MODULE_SETTINGS.md. */
public final class NoHitDelaySettings {
    private NoHitDelaySettings() {}

    public static Map<String, Object> describe() {
        return Map.of("id", "nohitdelay", "name", "No Hit Delay",
                "about", "Removes the short wait Minecraft adds after a missed click.",
                "get", (Supplier<Object>) NoHitDelay::on, "set", (Consumer<Object>) on -> NoHitDelay.turn((Boolean) on));
    }
}
