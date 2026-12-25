//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.KeptShadow;
import com.mojang.blaze3d.vertex.PoseStack;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.shadows.frustum.fallback.BoxCullingFrustum;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Where the ground is drawn into the shadow map, for {@link KeptShadow}. */
@Pseudo
@Mixin(value = ShadowRenderer.class, remap = false)
public class IrisShadowMixin {
    @Inject(method = "createShadowModelView", at = @At("HEAD"), cancellable = true)
    private static void atw$matrix(CallbackInfoReturnable<PoseStack> info) {
        Matrix4f kept = KeptShadow.matrix();
        if (kept == null) return;
        PoseStack stack = new PoseStack();
        stack.last().pose().set(kept);
        info.setReturnValue(stack);
    }

    @Redirect(method = "renderShadowPass", at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/SodiumWorldRenderer;setupTerrain(Lnet/minecraft/client/Camera;Lnet/caffeinemc/mods/sodium/client/render/viewport/Viewport;Lnet/caffeinemc/mods/sodium/client/util/FogParameters;ZZLorg/joml/Matrix4f;)V"))
    private void atw$around(SodiumWorldRenderer sodium, Camera camera, Viewport view, FogParameters fog, boolean spectator, boolean now, Matrix4f matrix) {
        BoxCullingFrustum box = KeptShadow.around((ShadowRenderer) (Object) this);
        sodium.setupTerrain(camera, box == null ? view : box.sodium$createViewport(), fog, spectator, now, matrix);
    }

    @Inject(method = "renderShadowPass", at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;setPhase(Lnet/irisshaders/iris/pipeline/WorldRenderingPhase;)V", ordinal = 0))
    private void atw$ground(CallbackInfo info) {
        KeptShadow.beforeGround();
    }

    @Inject(method = "renderShadowPass", at = @At(value = "INVOKE", target = "Lnet/irisshaders/iris/pipeline/IrisRenderingPipeline;setPhase(Lnet/irisshaders/iris/pipeline/WorldRenderingPhase;)V", ordinal = 1))
    private void atw$drawn(CallbackInfo info) {
        KeptShadow.afterGround();
    }
}
