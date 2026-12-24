package com.atw.modern.mixin;

import com.atw.modern.game.Early;
import com.atw.modern.game.FirstFrames;
import org.spongepowered.asm.mixin.Mixin;
//#if MC >= 260300
import org.spongepowered.asm.mixin.Shadow;
//#endif
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 260300
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTextureView;
//#elif MC >= 260200
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.textures.GpuTextureView;
//#elif MC >= 12106
import com.mojang.blaze3d.textures.GpuTextureView;
//#elif MC >= 12105
import com.mojang.blaze3d.textures.GpuTexture;
//#endif

/** Where a finished picture goes to the window, for {@link FirstFrames}. */
//#if MC >= 260300
@Mixin(com.mojang.renderpearl.frontend.FrontendGpuSurface.class)
//#elif MC >= 260200
@Mixin(com.mojang.blaze3d.systems.GpuSurface.class)
//#elif MC >= 260100
@Mixin(com.mojang.blaze3d.systems.CommandEncoder.class)
//#elif MC >= 12105
@Mixin(com.mojang.blaze3d.opengl.GlCommandEncoder.class)
//#else
@Mixin(com.mojang.blaze3d.pipeline.RenderTarget.class)
//#endif
public abstract class PresentMixin {
    //#if MC >= 260200
    @Inject(method = "blitFromTexture", at = @At("HEAD"))
    private void atw$present(CommandEncoder encoder, GpuTextureView view, CallbackInfo info) {
        FirstFrames.cover(view.texture());
    }
    //#if MC >= 260300
    @Shadow
    private java.util.Optional<com.mojang.renderpearl.api.device.GpuSurface.Configuration> currentConfiguration;

    @Shadow
    public abstract boolean isSuboptimal();

    @Inject(method = "configure", at = @At("HEAD"), cancellable = true)
    private void atw$same(com.mojang.renderpearl.api.device.GpuSurface.Configuration wanted, CallbackInfo info) {
        if (Early.same(currentConfiguration.isPresent() && currentConfiguration.get().equals(wanted) && !isSuboptimal())) info.cancel();
    }
    //#endif
    //#elif MC >= 12106
    @Inject(method = "presentTexture", at = @At("HEAD"))
    private void atw$present(GpuTextureView view, CallbackInfo info) {
        FirstFrames.cover(view.texture());
    }
    //#elif MC >= 12105
    @Inject(method = "presentTexture", at = @At("HEAD"))
    private void atw$present(GpuTexture texture, CallbackInfo info) {
        FirstFrames.cover(texture);
    }
    //#else
    @Inject(method = "blitToScreen(II)V", at = @At("HEAD"))
    private void atw$present(int width, int height, CallbackInfo info) {
        FirstFrames.cover((com.mojang.blaze3d.pipeline.RenderTarget) (Object) this);
    }
    //#endif
}
