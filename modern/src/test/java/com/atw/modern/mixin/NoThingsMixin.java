//#only MC >= 12001 && MC < 12102
package com.atw.modern.mixin;

import com.atw.modern.test.Bench;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: "things off" leaves out everything others hold or wear as a block. So one sees what a cheaper way to draw it could bring at most. */
@Mixin(ItemRenderer.class)
public class NoThingsMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void atw$none(net.minecraft.world.item.ItemStack stack, ItemDisplayContext where, boolean left, com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buffers, int light, int overlay,
                          net.minecraft.client.resources.model.BakedModel model, CallbackInfo info) {
        if (Bench.noThings && where != ItemDisplayContext.GUI && !where.firstPerson()) info.cancel();
    }
}
