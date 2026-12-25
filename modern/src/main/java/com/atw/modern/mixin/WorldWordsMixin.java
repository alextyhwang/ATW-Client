//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.FullSize;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** When the world's words are handed in, and the size of outlines, for {@link FullSize}. */
@Mixin(LevelRenderer.class)
public class WorldWordsMixin {
    @Shadow
    @Final
    private RenderTarget entityOutlineTarget;
    @Shadow
    @Final
    private net.minecraft.client.renderer.GameRenderer gameRenderer;

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;submitFeatures(Lnet/minecraft/client/renderer/state/level/LevelRenderState;Lnet/minecraft/client/renderer/SubmitNodeCollector;Z)V"))
    private void atw$begin(CallbackInfo info) {
        FullSize.begin(new org.joml.Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewStack()));
    }

    @Inject(method = "render", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/renderer/LevelRenderer;submitFeatures(Lnet/minecraft/client/renderer/state/level/LevelRenderState;Lnet/minecraft/client/renderer/SubmitNodeCollector;Z)V"))
    private void atw$collected(CallbackInfo info) {
        FullSize.collected();
    }

    @Inject(method = "executeOutline", at = @At("HEAD"))
    private void atw$outlineDepth(CallbackInfo info) {
        FullSize.outlines(entityOutlineTarget, gameRenderer.mainRenderTarget());
    }

    @Inject(method = "executeOutline", at = @At("RETURN"))
    private void atw$outlineDone(CallbackInfo info) {
        FullSize.outlinesDone();
    }

    /** A smaller world has outlines of the screen's size beside it: their effect has to work at that size too. */
    @ModifyArg(method = "render", index = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/PostChain;addToFrame(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;IILnet/minecraft/client/renderer/PostChain$TargetBundle;)V"))
    private int atw$width(int width) { return entityOutlineTarget.width; }

    @ModifyArg(method = "render", index = 2, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/PostChain;addToFrame(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;IILnet/minecraft/client/renderer/PostChain$TargetBundle;)V"))
    private int atw$height(int height) { return entityOutlineTarget.height; }
}
