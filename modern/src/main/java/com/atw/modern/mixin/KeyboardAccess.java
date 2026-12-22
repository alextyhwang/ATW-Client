//#only MC >= 12109 && MC < 260400
package com.atw.modern.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(KeyboardHandler.class)
public interface KeyboardAccess {
    @Invoker("keyPress")
    void atw$press(long window, int action, KeyEvent key);
}
