//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.crowd.Skins;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pictures on their way to the graphics card, for {@link Skins}. The first call can go through the second. */
@Mixin(NativeImage.class)
public class SkinMixin {
    @Inject(method = "writeToGpuTexture(Lcom/mojang/renderpearl/api/commands/CommandEncoder;Lcom/mojang/renderpearl/api/textures/GpuTexture;)V", at = @At("TAIL"))
    private void atw$sent(CommandEncoder encoder, GpuTexture texture, CallbackInfo info) { Skins.sent(texture, (NativeImage) (Object) this); }

    @Inject(method = "writeToGpuTexture(Lcom/mojang/renderpearl/api/commands/CommandEncoder;Lcom/mojang/renderpearl/api/textures/GpuTexture;IIII)V", at = @At("HEAD"))
    private void atw$changed(CommandEncoder encoder, GpuTexture texture, int level, int depth, int x, int y, CallbackInfo info) { Skins.changed(texture); }
}
