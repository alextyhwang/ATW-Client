package com.atw.modern.mixin;

import com.atw.modern.game.RandomBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The random look at blocks around the player leaves the tick's own frame. */
@Mixin(Minecraft.class)
public class RandomBlocksMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/ClientLevel;animateTick(III)V"), require = 0)
    private void atw$later(ClientLevel level, int x, int y, int z) { RandomBlocks.tick(level, x, y, z); }
}
