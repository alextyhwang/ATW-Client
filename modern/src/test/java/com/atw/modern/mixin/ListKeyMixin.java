//#only MC >= 260400
package com.atw.modern.mixin;

import com.atw.modern.test.Bench;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: "playerlist on" draws the list without its key, which the game lets go of in a window without the focus. */
@Mixin(PlayerTabOverlay.class)
public abstract class ListKeyMixin {
    @Shadow
    private void extractContents(GuiGraphicsExtractor g, int width, net.minecraft.world.scores.Scoreboard scores, net.minecraft.world.scores.Objective shown) {}

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void atw$held(GuiGraphicsExtractor g, CallbackInfo info) {
        if (!Bench.listing()) return;
        PlayerTabOverlay list = (PlayerTabOverlay) (Object) this;
        list.setVisible(true);
        g.nextStratum();
        extractContents(g, g.guiWidth(), Minecraft.getInstance().level.getScoreboard(), null);
        info.cancel();
    }
}
