//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.Skins;
import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuTexture;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pictures on their way to the graphics card, for {@link Skins}. */
@Mixin(GlCommandEncoder.class)
public class OldSkinMixin {
    @Inject(method = "writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;)V", at = @At("TAIL"))
    private void atw$sent(GpuTexture texture, NativeImage picture, CallbackInfo info) { Skins.sent(texture, picture); }

    @Inject(method = "writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Lcom/mojang/blaze3d/platform/NativeImage;IIIIIIII)V", at = @At("HEAD"))
    private void atw$changed(GpuTexture texture, NativeImage picture, int a, int b, int c, int d, int e, int f, int g, int h, CallbackInfo info) { Skins.changed(texture); }

    @Inject(method = "writeToTexture(Lcom/mojang/blaze3d/textures/GpuTexture;Ljava/nio/ByteBuffer;Lcom/mojang/blaze3d/platform/NativeImage$Format;IIIIII)V", at = @At("HEAD"))
    private void atw$bytes(GpuTexture texture, ByteBuffer bytes, NativeImage.Format format, int a, int b, int c, int d, int e, int f, CallbackInfo info) { Skins.changed(texture); }
}
