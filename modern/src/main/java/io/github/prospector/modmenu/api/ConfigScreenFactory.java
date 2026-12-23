//#only MC < 11700
package io.github.prospector.modmenu.api;

import net.minecraft.client.gui.screens.Screen;

/** The first name of Mod Menu's API (MIT), still used by mods for 1.16. */
@FunctionalInterface
public interface ConfigScreenFactory<S extends Screen> {
    S create(Screen parent);
}
