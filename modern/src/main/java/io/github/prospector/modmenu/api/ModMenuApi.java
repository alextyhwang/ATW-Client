//#only MC < 11700
package io.github.prospector.modmenu.api;

import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.gui.screens.Screen;

/** The first name of Mod Menu's API (MIT), still used by mods for 1.16. */
public interface ModMenuApi extends com.terraformersmc.modmenu.util.ModMenuApiMarker {
    static Screen createModsScreen(Screen previous) {
        return com.terraformersmc.modmenu.api.ModMenuApi.createModsScreen(previous);
    }

    default String getModId() {
        return "";
    }

    default Function<Screen, ? extends Screen> getConfigScreenFactory() {
        return screen -> null;
    }

    default ConfigScreenFactory<?> getModConfigScreenFactory() {
        return screen -> getConfigScreenFactory().apply(screen);
    }

    default Map<String, ConfigScreenFactory<?>> getProvidedConfigScreenFactories() {
        return Map.of();
    }
}
