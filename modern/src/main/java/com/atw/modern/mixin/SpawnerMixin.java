package com.atw.modern.mixin;

import com.atw.modern.game.NearPlayer;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Each spawner asks in each tick whether a player is near. */
@Mixin(BaseSpawner.class)
public class SpawnerMixin {
    @Redirect(method = "isNearPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;hasNearbyAlivePlayer(DDDD)Z"), require = 0)
    private boolean atw$near(Level level, double x, double y, double z, double within) { return NearPlayer.any(level, x, y, z, within); }
}
