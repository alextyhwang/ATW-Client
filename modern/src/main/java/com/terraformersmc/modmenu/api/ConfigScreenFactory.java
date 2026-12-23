package com.terraformersmc.modmenu.api;

import net.minecraft.client.gui.screens.Screen;

/** From Mod Menu's public API (MIT, TerraformersMC), so that mods made for it can hand us their settings. */
@FunctionalInterface
//#if MC >= 11700
public interface ConfigScreenFactory<S extends Screen> {
//#else
public interface ConfigScreenFactory<S extends Screen> extends io.github.prospector.modmenu.api.ConfigScreenFactory<S> {
//#endif
    S create(Screen parent);
}
