//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import com.mojang.blaze3d.shaders.ShaderType;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our vertex shaders are made from the game's when somebody asks for them, so a resource pack's change is in them. */
@Mixin(ShaderManager.class)
public abstract class OldCopyShaderMixin {
    @Shadow public abstract String getShader(Identifier id, ShaderType type);

    @Inject(method = "getShader", at = @At("HEAD"), cancellable = true)
    private void atw$copies(Identifier id, ShaderType type, CallbackInfoReturnable<String> info) {
        String ours = CopiesOld.shader(id, type, game -> getShader(game, type));
        if (ours != null) info.setReturnValue(ours);
    }
}
