//#only MC < 12005
package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.MapTurn;
//#if MC >= 12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Right before the game's HUD, in every frame: outside of what Lunar keeps a picture of. Nothing is changed, only looked at. */
@Mixin(GameRenderer.class)
public class MapTurnMixin {
    //#if MC >= 12000
    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;F)V"), index = 0)
    private GuiGraphics atw$map(GuiGraphics g, float partial) {
    //#else
    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;render(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"), index = 0)
    private PoseStack atw$map(PoseStack g, float partial) {
    //#endif
        MapTurn.begin(new Canvas(g), partial);
        return g;
    }
}
