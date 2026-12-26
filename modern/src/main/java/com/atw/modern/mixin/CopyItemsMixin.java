//#only MC >= 260300
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Function;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Things that lie on the graphics card already go to {@link Copies}. Inside of what Lunar wraps around this, so that it has decided first. */
@Mixin(ItemFeatureRenderer.class)
public class CopyItemsMixin {
    @Unique private final Function<RenderType, VertexConsumer> atw$corners = ((CopyCornersAccess) this)::atw$corners;

    @Inject(method = "prepareMainSubmit", at = @At("HEAD"), cancellable = true)
    private void atw$thing(ItemFeatureRenderer.Submit submit, CallbackInfo info) {
        if (Copies.take((ItemFeatureRenderer) (Object) this, submit, false, atw$corners)) info.cancel();
    }

    @Inject(method = "prepareOutlineSubmit", at = @At("HEAD"), cancellable = true)
    private void atw$outline(ItemFeatureRenderer.Submit submit, CallbackInfo info) {
        if (Copies.take((ItemFeatureRenderer) (Object) this, submit, true, atw$corners)) info.cancel();
    }
}
