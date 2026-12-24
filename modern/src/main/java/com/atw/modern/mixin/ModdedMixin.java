//#only MC >= 11800
package com.atw.modern.mixin;

import com.atw.rebrand.skin.Version;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** "Is Modded" in a crash report names the client the player started. */
@Mixin(Minecraft.class)
public class ModdedMixin {
    @ModifyArg(method = "checkModStatus", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ModCheck;identify(Ljava/lang/String;Ljava/util/function/Supplier;Ljava/lang/String;Ljava/lang/Class;)Lnet/minecraft/util/ModCheck;"), index = 1)
    private static Supplier<String> atw$name(Supplier<String> theirs) {
        return () -> Version.NAME;
    }
}
