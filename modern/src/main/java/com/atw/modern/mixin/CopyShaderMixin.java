//#only MC >= 260200
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our vertex shaders are made from the game's when somebody asks for them, so a resource pack's change is in them. */
//#if MC >= 260300
@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$Configs")
//#else
@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$CompilationCache")
//#endif
public abstract class CopyShaderMixin {
    //#if MC >= 260300
    @Shadow public abstract String getShader(Identifier id, ShaderType type);

    @Inject(method = "getShader", at = @At("HEAD"), cancellable = true)
    private void atw$copies(Identifier id, ShaderType type, CallbackInfoReturnable<String> info) {
        String ours = Copies.shader(id, type, game -> getShader(game, type));
        if (ours != null) info.setReturnValue(ours);
    }
    //#else
    @Shadow public abstract String getShaderSource(Identifier id, ShaderType type);

    @Inject(method = "getShaderSource", at = @At("HEAD"), cancellable = true)
    private void atw$copies(Identifier id, ShaderType type, CallbackInfoReturnable<String> info) {
        String ours = Copies.shader(id, type, game -> getShaderSource(game, type));
        if (ours != null) info.setReturnValue(ours);
    }
    //#endif
}
