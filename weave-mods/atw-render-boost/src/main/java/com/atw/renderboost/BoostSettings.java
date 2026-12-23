package com.atw.renderboost;

import com.atw.renderboost.cache.ForwardHoverRuntime;
import com.atw.renderboost.cache.NameEncodingRuntime;
import com.atw.renderboost.cache.NameParseRuntime;
import com.atw.renderboost.cache.NamePrepRuntime;
import com.atw.renderboost.terrain.TerrainControl;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;

/**
 * Render Boost's page in the ATW menu, which finds it at runtime. The format is in
 * weave-mods/MODULE_SETTINGS.md. As with the commands, nothing here is saved.
 */
public final class BoostSettings {
    private BoostSettings() {}

    public static Map<String, Object> describe() {
        return map("id", "atw-render-boost", "name", "Render Boost",
                "about", "Makes frames faster. Most of it works by itself from the moment the game starts. What you change here lasts until you close the game.",
                "settings", Arrays.asList(
                        toggle("Reuse player names", "Works out each name tag once instead of on every frame.", true,
                                () -> NameParseRuntime.requested, NameParseRuntime::request),
                        map("type", "fold", "name", "Tests"),
                        toggle("Fewer driver checks", "Asks the graphics driver for errors four times a second, not twice a frame, and reuses letters.", false,
                                RenderRuntime::enabled, RenderRuntime::choose),
                        toggle("Reuse terrain setup", "Keeps the setup for each piece of terrain between frames.", false,
                                TerrainControl::requested, TerrainControl::request),
                        toggle("Reuse team names", "Keeps team colors and prefixes that have not changed.", false,
                                NamePrepRuntime::requested, NamePrepRuntime::request),
                        toggle("Reuse name details", "Keeps the hidden details behind each name.", false,
                                () -> NameEncodingRuntime.requested, NameEncodingRuntime::request),
                        toggle("Reuse hover details", "Keeps what a name shows when you point at it in chat.", false,
                                () -> ForwardHoverRuntime.requested, ForwardHoverRuntime::request),
                        map("type", "fold", "name", "Advanced"),
                        map("type", "button", "name", "Everything kept so far", "text", "Forgets it all and starts over. Try this if names or letters look wrong.",
                                "label", "Clear", "press", (Supplier<Object>) () -> {
                                    RenderRuntime.invalidate();
                                    return "Cleared";
                                }),
                        map("type", "button", "name", "Render Boost status", "text", "Writes what is on and how often it helped to chat.",
                                "label", "Write to chat", "press", (Supplier<Object>) () -> {
                                    if (Minecraft.getMinecraft().thePlayer == null) return "Join a world first";
                                    RenderRuntime.message(RenderRuntime.status());
                                    return "Written to chat";
                                })));
    }

    private static Map<String, Object> toggle(String name, String text, boolean standard, Supplier<Object> get, Consumer<Boolean> set) {
        return map("type", "switch", "name", name, "text", text, "default", standard, "get", get, "set", (Consumer<Object>) on -> {
            RenderRuntime.cancelBenchmark(name + " changed");
            set.accept((Boolean) on);
        });
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
}
