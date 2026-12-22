package com.atw.modern.mixin;

import com.atw.modern.game.Canvas;
import com.atw.rebrand.skin.GameButtons;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#endif

/** Text fields. The border is the game's only drawing around the text, so ours takes its place. */
@Mixin(EditBox.class)
public class FieldMixin {
    @Shadow
    private boolean bordered;

    //#if MC >= 260400
    @Redirect(method = "extractWidgetRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/EditBox;isBordered()Z"), require = 0)
    private boolean atw$recess(EditBox field, GuiGraphicsExtractor g) {
    //#elif MC >= 260100
    @Redirect(method = "extractWidgetRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/EditBox;isBordered()Z"), require = 0)
    private boolean atw$recess(EditBox field, GuiGraphicsExtractor g, int mx, int my, float partial) {
    //#elif MC >= 12000
    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/EditBox;isBordered()Z"), require = 0)
    private boolean atw$recess(EditBox field, GuiGraphics g, int mx, int my, float partial) {
    //#elif MC >= 11904
    @Redirect(method = "renderWidget", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/EditBox;isBordered()Z"), require = 0)
    private boolean atw$recess(EditBox field, PoseStack g, int mx, int my, float partial) {
    //#else
    @Redirect(method = "renderButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/EditBox;isBordered()Z"), require = 0)
    private boolean atw$recess(EditBox field, PoseStack g, int mx, int my, float partial) {
    //#endif
        if (!bordered) return false;
        // The old border lies one unit outside.
        //#if MC >= 12002
        int out = 0;
        //#else
        int out = 1;
        //#endif
        return !GameButtons.field(new Canvas(g), com.atw.modern.game.Mc.x(field) - out, com.atw.modern.game.Mc.y(field) - out, field.getWidth() + 2 * out, field.getHeight() + 2 * out, field.active, field.isFocused());
    }
}
