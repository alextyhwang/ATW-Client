package com.atw.modern.mixin;

import com.atw.rebrand.skin.Version;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Minecraft and Lunar name the window after themselves, the server and the world. */
@Mixin(Window.class)
public class TitleBarMixin {
    @ModifyVariable(method = "setTitle", at = @At("HEAD"), argsOnly = true)
    private String atw$name(String title) {
        return Version.TITLE;
    }
}
