//#only MC >= 11903
package com.atw.modern.mixin;

import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(net.minecraft.client.gui.components.Tooltip.class)
public interface TipAccess {
    //#if MC >= 260400
    @Accessor("messages")
    java.util.List<Component> atw$words();
    //#else
    @Accessor("message")
    Component atw$words();
    //#endif
}
