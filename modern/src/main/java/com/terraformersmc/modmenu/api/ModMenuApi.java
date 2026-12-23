package com.terraformersmc.modmenu.api;

import com.atw.modern.game.Mc;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * From Mod Menu's public API (MIT, TerraformersMC). With the real Mod Menu installed there are two of
 * these and the game takes either one for everybody, so ours has every method Mod Menu calls.
 */
//#if MC >= 11700
public interface ModMenuApi {
//#else
public interface ModMenuApi extends com.terraformersmc.modmenu.util.ModMenuApiMarker {
//#endif
    /** Mod Menu's own list where it is installed. */
    static Screen createModsScreen(Screen previous) {
        try {
            return (Screen) Class.forName("com.terraformersmc.modmenu.gui.ModsScreen").getConstructor(Screen.class).newInstance(previous);
        } catch (ReflectiveOperationException absent) {
            return previous;
        }
    }

    static Component createModsButtonText() {
        return Mc.words("Mods");
    }

    default ConfigScreenFactory<?> getModConfigScreenFactory() {
        return screen -> null;
    }

    default UpdateChecker getUpdateChecker() {
        return null;
    }

    default Map<String, ConfigScreenFactory<?>> getProvidedConfigScreenFactories() {
        return Map.of();
    }

    default Map<String, UpdateChecker> getProvidedUpdateCheckers() {
        return Map.of();
    }

    default void attachModpackBadges(Consumer<String> badges) {}
}
