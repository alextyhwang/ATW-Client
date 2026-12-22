package com.terraformersmc.modmenu.api;

import java.util.Map;

/** From Mod Menu's public API (MIT, TerraformersMC). */
public interface ModMenuApi {
    default ConfigScreenFactory<?> getModConfigScreenFactory() {
        return screen -> null;
    }

    default Map<String, ConfigScreenFactory<?>> getProvidedConfigScreenFactories() {
        return Map.of();
    }
}
