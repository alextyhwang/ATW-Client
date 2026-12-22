package com.atw.modern.mixin;

import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Only in test jars: what a screen draws. */
@Mixin(Screen.class)
public interface DrawnAccess {
    //#if MC >= 11700
    @Accessor("renderables")
    //#else
    @Accessor("buttons")
    //#endif
    <T> List<T> atw$drawn();
}
