//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Which type the corners are for that are written next, for {@link Copies}. */
@Mixin(targets = "net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group")
public class CopyWriteMixin {
    @Inject(method = "getVertexBuilder", at = @At("RETURN"))
    private void atw$writing(RenderType type, CallbackInfoReturnable<VertexConsumer> info) { Copies.writing(type, info.getReturnValue()); }
}
