//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.Model;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bodies whose corners lie on the graphics card already. Here Lunar and all others have turned and hidden the parts, and only the writing of the corners is left. */
@Mixin(Model.class)
public class OldCopyBodyMixin {
    @Inject(method = "renderToBuffer", at = @At("HEAD"), cancellable = true)
    private void atw$body(PoseStack pose, VertexConsumer out, int light, int overlay, int color, CallbackInfo info) {
        if (CopiesOld.take((Model<?>) (Object) this, pose, out, light, overlay, color)) info.cancel();
    }
}
