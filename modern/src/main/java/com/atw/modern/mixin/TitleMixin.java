package com.atw.modern.mixin;

import com.atw.modern.cit.Cit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** A pack with dark screens can have Minecraft's dark gray titles drawn in a color that shows on them. */
//#if MC >= 260100
@Mixin(net.minecraft.client.gui.GuiGraphicsExtractor.class)
//#elif MC >= 12000
@Mixin(net.minecraft.client.gui.GuiGraphics.class)
//#else
@Mixin(net.minecraft.client.gui.Font.class)
//#endif
public class TitleMixin {
    //#if MC >= 260100
    @ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private int atw$title(int color) {
        return atw$light(color);
    }
    //#elif MC >= 12106
    @ModifyVariable(method = "drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private int atw$title(int color) {
        return atw$light(color);
    }
    //#elif MC >= 12000
    @ModifyVariable(method = {"drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)I", "drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I"},
        at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private int atw$title(int color) {
        return atw$light(color);
    }
    //#else
    @ModifyVariable(method = {"draw(Lcom/mojang/blaze3d/vertex/PoseStack;Ljava/lang/String;FFI)I", "draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/util/FormattedCharSequence;FFI)I",
        "draw(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/network/chat/Component;FFI)I"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int atw$title(int color) {
        return atw$light(color);
    }
    //#endif

    private static int atw$light(int color) {
        int title = Cit.title;
        return title >= 0 && (color & 0xFFFFFF) == 0x404040 ? color & 0xFF000000 | title : color;
    }
}
