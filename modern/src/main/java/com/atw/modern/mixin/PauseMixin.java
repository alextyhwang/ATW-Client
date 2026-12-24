package com.atw.modern.mixin;

import com.atw.modern.menu.Menus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Esc pauses the player's own world, also now that it opens the HUD editor. */
@Mixin(Minecraft.class)
public class PauseMixin {
    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;isPauseScreen()Z"), require = 0)
    private boolean atw$pause(Screen screen) {
        return screen.isPauseScreen() || Menus.ours();
    }
}
