package com.atw.modern.mixin;

import com.atw.modern.menu.Menus;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Minecraft's button click, replaced by the launcher's while interface sounds are on. */
@Mixin(SoundManager.class)
public class SoundMixin {
    @ModifyVariable(method = "play", at = @At("HEAD"), argsOnly = true)
    private SoundInstance atw$click(SoundInstance sound) {
        return Menus.sound(sound);
    }
}
