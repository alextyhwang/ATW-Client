//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copies inside the game's own draw, where everything is bound and other mods look at it. */
@Mixin(PreparedRenderType.class)
public class CopyDrawMixin {
    @Inject(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;drawIndexed(IIIII)V", shift = At.Shift.AFTER))
    private void atw$ride(StagedVertexBuffer.ExecuteInfo what, RenderPass pass, RenderPipeline pipeline, CallbackInfo info) { Copies.draw((PreparedRenderType) (Object) this, what, pass, pipeline); }
}
