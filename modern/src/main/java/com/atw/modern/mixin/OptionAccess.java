package com.atw.modern.mixin;

import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What an option of Minecraft's keeps to itself. */
//#if MC >= 11900
@Mixin(net.minecraft.client.OptionInstance.class)
//#else
@Mixin(net.minecraft.client.Option.class)
//#endif
public interface OptionAccess {
    @Accessor("caption")
    Component atw$caption();

    //#if MC >= 11900
    @Accessor("toString")
    java.util.function.Function<Object, Component> atw$label();

    @Accessor("initialValue")
    Object atw$first();
    //#endif

    //#if MC >= 11903
    @Accessor("tooltip")
    net.minecraft.client.OptionInstance.TooltipSupplier<Object> atw$tip();
    //#elif MC >= 11900
    @Accessor("tooltip")
    net.minecraft.client.OptionInstance.TooltipSupplierFactory<Object> atw$tip();
    //#endif
}
