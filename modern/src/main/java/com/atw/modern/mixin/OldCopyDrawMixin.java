//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.vertex.MeshData;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copies inside the game's own draw, where everything is bound. */
@Mixin(RenderType.class)
public class OldCopyDrawMixin {
    @Inject(method = "draw", at = @At("HEAD"))
    private void atw$send(MeshData mesh, CallbackInfo info) { CopiesOld.send((RenderType) (Object) this); }

    @Redirect(method = "draw", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderPass;drawIndexed(IIII)V"))
    private void atw$ride(RenderPass pass, int base, int first, int count, int instances) {
        pass.drawIndexed(base, first, count, instances);
        CopiesOld.draw((RenderType) (Object) this, pass);
    }
}
