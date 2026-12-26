//#only MC >= 260300
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
//#if MC >= 260400
import com.mojang.blaze3d.pipeline.RenderPipeline;
//#else
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
//#endif
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Copies inside the game's own draw, where everything is bound and other mods look at it: in its place when it has nothing else to draw, or right after it. */
@Mixin(PreparedRenderType.class)
public class CopyDrawMixin {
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
}
