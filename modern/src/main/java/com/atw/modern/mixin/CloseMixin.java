package com.atw.modern.mixin;

import com.atw.rebrand.skin.Show;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The window's X ends the game like Quit does, so the launcher can fade its last picture. */
@Mixin(Minecraft.class)
public class CloseMixin {
    @Redirect(method = "runTick", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;shouldClose()Z"), require = 0)
    private boolean atw$close(Window window) {
        if (window.shouldClose()) Show.leave();
        return false;
    }
}
