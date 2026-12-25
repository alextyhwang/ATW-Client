//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.shaders.Spot;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.ResourceHandle;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.PostPass;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The outline effect only where something is outlined, for {@link Spot}. */
@Mixin(PostPass.class)
public class OutlinePassMixin {
    @Shadow
    @Final
    private String name;

    @Redirect(method = "lambda$addToFrame$1", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/commands/RenderPass;draw(IIII)V"))
    private void atw$there(RenderPass pass, int count, int instances, int first, int firstInstance, ResourceHandle<RenderTarget> output) {
        RenderTarget target = output.get();
        Spot.outlinePass(name, pass, target.width, target.height);
        pass.draw(count, instances, first, firstInstance);
    }
}
