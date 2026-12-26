//#only MC >= 260200
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The moments in the life of the game's draws that {@link Copies} needs. */
@Mixin(StagedVertexBuffer.class)
public class CopyBufferMixin {
    @Inject(method = "getVertexBuilder", at = @At("RETURN"))
    private void atw$building(StagedVertexBuffer.Draw draw, CallbackInfoReturnable<VertexConsumer> info) { Copies.building((StagedVertexBuffer) (Object) this, draw, info.getReturnValue()); }

    @Inject(method = "upload", at = @At("HEAD"))
    private void atw$send(CallbackInfo info) { Copies.send(); }

    @Inject(method = "getExecuteInfo", at = @At("RETURN"))
    private void atw$next(StagedVertexBuffer.Draw draw, CallbackInfoReturnable<StagedVertexBuffer.ExecuteInfo> info) { if (info.getReturnValue() != null) Copies.next(draw, info.getReturnValue()); }

    @Inject(method = "endFrame", at = @At("HEAD"))
    private void atw$frame(CallbackInfo info) { Copies.frame(); }
}
