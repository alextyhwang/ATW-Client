//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullSize;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After the world was scaled up and before the HUD: outlines, then words, for {@link FullSize}. */
@Mixin(GameRenderer.class)
public class ScreenWordsMixin {
    @Shadow
    @Final
    private RenderTarget mainRenderTarget;
    /** Outlines that wait for the picture to have their size. */
    @Unique
    private LevelRenderer atw$outlines;

    @Redirect(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;blitEntityOutline()V"))
    private void atw$outlines(LevelRenderer level) {
        RenderTarget outlines = ((OutlineTargetAccess) level).atw$outlineTarget();
        if (outlines.width == mainRenderTarget.width && outlines.height == mainRenderTarget.height) level.blitEntityOutline();
        else atw$outlines = level;
    }

    // The next call after the one where the world is scaled up.
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;clearDepthTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V"))
    private void atw$words(CallbackInfo info) {
        if (atw$outlines != null) atw$outlines.blitEntityOutline();
        atw$outlines = null;
        FullSize.draw(mainRenderTarget);
    }
}
