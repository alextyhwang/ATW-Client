//#only MC >= 260200
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copies inside the game's own draw, where everything is bound and other mods look at it: in its place when it has nothing else to draw, or right after it. */
@Mixin(PreparedRenderType.class)
public class CopyDrawMixin {
    //#if MC >= 260300
    @Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;setPipeline(Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline;)V"))
    private void atw$pipeline(RenderPass pass, CompiledRenderPipeline theirs, StagedVertexBuffer.ExecuteInfo what, RenderPass same, RenderPipeline own) {
        pass.setPipeline(Copies.pipeline(what, pass, own, theirs));
    }

    @Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;drawIndexed(IIIII)V"))
    private void atw$ride(RenderPass pass, int count, int copies, int first, int base, int firstCopy, StagedVertexBuffer.ExecuteInfo what, RenderPass same, RenderPipeline own) {
        if (Copies.instead(pass)) return;
        pass.drawIndexed(count, copies, first, base, firstCopy);
        Copies.after((PreparedRenderType) (Object) this, what, pass, own);
    }
    //#else
    /** The draw that is being done. What draws from other buffers is none of ours. */
    @Unique private static StagedVertexBuffer.ExecuteInfo atw$what;

    @Inject(method = "drawFromBuffer(Lnet/minecraft/client/renderer/StagedVertexBuffer$ExecuteInfo;)V", at = @At("HEAD"))
    private void atw$begin(StagedVertexBuffer.ExecuteInfo what, CallbackInfo info) { atw$what = what; }

    @Inject(method = "drawFromBuffer(Lnet/minecraft/client/renderer/StagedVertexBuffer$ExecuteInfo;)V", at = @At("RETURN"))
    private void atw$end(StagedVertexBuffer.ExecuteInfo what, CallbackInfo info) { atw$what = null; }

    @Redirect(method = "drawFromBuffer(Lcom/mojang/renderpearl/api/buffers/GpuBuffer;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;Lcom/mojang/blaze3d/IndexType;III)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;setPipeline(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V"))
    private void atw$pipeline(RenderPass pass, RenderPipeline own) { pass.setPipeline(atw$what == null ? own : Copies.pipeline(atw$what, pass, own)); }

    @Redirect(method = "drawFromBuffer(Lcom/mojang/renderpearl/api/buffers/GpuBuffer;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;Lcom/mojang/blaze3d/IndexType;III)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;drawIndexed(IIIII)V"))
    private void atw$ride(RenderPass pass, int count, int copies, int first, int base, int firstCopy) {
        if (atw$what != null && Copies.instead(pass)) return;
        pass.drawIndexed(count, copies, first, base, firstCopy);
        if (atw$what != null) Copies.after((PreparedRenderType) (Object) this, atw$what, pass, ((PreparedRenderType) (Object) this).pipeline());
    }
    //#endif
}
