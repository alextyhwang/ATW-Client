//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullSize;
import com.atw.modern.shaders.Spot;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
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
        if (outlines.width == mainRenderTarget.width && outlines.height == mainRenderTarget.height) atw$lay(level);
        else atw$outlines = level;
    }

    // The next call after the one where the world is scaled up.
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;clearDepthTexture(Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V"))
    private void atw$words(CallbackInfo info) {
        if (atw$outlines != null) atw$lay(atw$outlines);
        atw$outlines = null;
        FullSize.draw(mainRenderTarget);
    }

    @Unique
    private static void atw$lay(LevelRenderer level) {
        Spot.laying(true);
        try {
            level.blitEntityOutline();
        } finally {
            Spot.laying(false);
        }
    }

    @ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private Matrix4f atw$projection(Matrix4f projection) {
        Spot.projection(projection);
        return projection;
    }
}
