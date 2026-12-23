package com.atw.modern.mixin;

import com.atw.modern.menu.Menus;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

//#if MC >= 260200
@Mixin(net.minecraft.client.gui.Gui.class)
//#else
@Mixin(net.minecraft.client.Minecraft.class)
//#endif
public class ScreenMixin {
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen atw$menu(Screen screen) {
        return Menus.instead(screen);
    }
}
