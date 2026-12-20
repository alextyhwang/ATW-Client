package net.vulkanmod.mixin.feature;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.vulkanmod.AtWControls;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
public abstract class EdgeMixin {
    @Redirect(method = "move(DDD)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/entity/Entity;isSneaking()Z", ordinal = 0), require = 1)
    private boolean atw$edge(Entity actor) {
        if (actor.isSneaking()) return true;
        return AtWControls.safeWalk && actor.onGround && actor instanceof ClientPlayerEntity player
            && player == MinecraftClient.getInstance().player && !player.hasVehicle()
            && !player.abilities.flying && !player.isSpectator();
    }
}
