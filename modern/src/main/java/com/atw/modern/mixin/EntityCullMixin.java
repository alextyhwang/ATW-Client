package com.atw.modern.mixin;

import com.atw.modern.feature.Outline;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The game's last word on hiding an entity, after Sodium's. Players with an outline stay. */
@Mixin(EntityRenderDispatcher.class)
public class EntityCullMixin {
    @Inject(method = "shouldRender", at = @At("RETURN"), cancellable = true)
    //#if MC >= 260300
    private void atw$through(Entity entity, Frustum view, double x, double y, double z, float partial, CallbackInfoReturnable<Boolean> info) {
    //#else
    private void atw$through(Entity entity, Frustum view, double x, double y, double z, CallbackInfoReturnable<Boolean> info) {
    //#endif
        Outline.asked(entity);
        if (!info.getReturnValue() && Outline.glows(entity) && entity.shouldRender(x, y, z) && view.isVisible(entity.getBoundingBox().inflate(0.5))) info.setReturnValue(true);
    }
}
