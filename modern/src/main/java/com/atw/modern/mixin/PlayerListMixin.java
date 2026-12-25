package com.atw.modern.mixin;

import com.atw.modern.feature.NameMarks;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A name in the player list, with the mark of the player's client. */
@Mixin(PlayerTabOverlay.class)
public class PlayerListMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void atw$mark(PlayerInfo player, CallbackInfoReturnable<Component> info) {
        Component name = info.getReturnValue(), marked = NameMarks.listed(name, player);
        if (marked != name) info.setReturnValue(marked);
    }
}
