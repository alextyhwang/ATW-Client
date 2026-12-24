//#only MC >= 12000
package com.atw.modern.mixin;

import com.atw.modern.game.Mc;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The connecting thread hands "Disconnected" to the game; by then the player may have cancelled. */
@Mixin(targets = "net.minecraft.client.gui.screens.ConnectScreen$1")
public class ConnectThreadMixin {
    @ModifyArg(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"))
    private Runnable atw$stillWanted(Runnable show) {
        Screen asked = Mc.screen();
        if (!(asked instanceof ConnectScreen)) return show;
        return () -> {
            if (Mc.screen() == asked) show.run();
        };
    }
}
