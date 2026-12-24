package com.atw.modern.mixin;

import com.atw.rebrand.skin.Version;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
//#if MC < 12109
import net.minecraft.client.gui.components.DebugScreenOverlay;
//#endif

/** The F3 screen names the client the player started. What a server is told comes from ClientBrandRetriever itself, which stays Lunar's. */
//#if MC >= 12109
@Mixin(targets = "net.minecraft.client.gui.components.debug.DebugEntryVersion")
//#else
@Mixin(DebugScreenOverlay.class)
//#endif
public class BrandMixin {
    //#if MC >= 12109
    @Redirect(method = "display", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ClientBrandRetriever;getClientModName()Ljava/lang/String;"))
    //#else
    @Redirect(method = "getGameInformation", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ClientBrandRetriever;getClientModName()Ljava/lang/String;"))
    //#endif
    private String atw$name() {
        return Version.NAME;
    }
}
