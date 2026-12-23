package com.atw.modern.mixin;

import com.atw.modern.test.Culling;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 12109
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#elif MC >= 12000
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
//#endif

/** Only in test jars: the last call before an entity is drawn, behind the culling of every mod. */
@Mixin(EntityRenderDispatcher.class)
public class DrawnMixin {
    //#if MC >= 12109
    @Inject(method = "extractEntity", at = @At("HEAD"))
    private void atw$drawn(Entity entity, float partial, CallbackInfoReturnable<?> info) {
    //#elif MC >= 12103
    @Inject(method = "render(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"))
    private void atw$drawn(Entity entity, double x, double y, double z, float partial, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo info) {
    //#else
    @Inject(method = "render", at = @At("HEAD"))
    private void atw$drawn(Entity entity, double x, double y, double z, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo info) {
    //#endif
        Culling.drawn(entity);
    }
}
