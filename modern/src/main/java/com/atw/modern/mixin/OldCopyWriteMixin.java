//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Says which type corners are for, for {@link CopiesOld}. */
@Mixin(MultiBufferSource.BufferSource.class)
public class OldCopyWriteMixin {
    @Inject(method = "getBuffer", at = @At("RETURN"))
    private void atw$writing(RenderType type, CallbackInfoReturnable<VertexConsumer> info) { if (info.getReturnValue() instanceof CopiesOld.Typed to) to.atw$type(type); }
}
