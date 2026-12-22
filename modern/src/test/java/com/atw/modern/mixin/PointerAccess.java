package com.atw.modern.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Only in test jars: puts the pointer somewhere on a desktop that has none. */
@Mixin(MouseHandler.class)
public interface PointerAccess {
    @Accessor("xpos")
    void atw$x(double x);

    @Accessor("ypos")
    void atw$y(double y);
}
