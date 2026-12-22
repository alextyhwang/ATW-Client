package com.terraformersmc.modmenu.api;

import net.minecraft.client.gui.screens.Screen;

/** From Mod Menu's public API (MIT, TerraformersMC), so that mods made for it can hand us their settings. */
@FunctionalInterface
public interface ConfigScreenFactory<S extends Screen> {
    S create(Screen parent);
}
