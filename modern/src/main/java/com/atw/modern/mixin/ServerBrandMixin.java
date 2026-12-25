package com.atw.modern.mixin;

import com.atw.rebrand.skin.Version;
import net.minecraft.client.ClientBrandRetriever;
//#if MC >= 12002
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
//#else
import net.minecraft.client.multiplayer.ClientPacketListener;
//#endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** What a server is told: our own name, and as before that Fabric runs. ClientBrandRetriever itself stays Lunar's, for Lunar's own parts. */
//#if MC >= 12002
@Mixin(ClientHandshakePacketListenerImpl.class)
//#else
@Mixin(ClientPacketListener.class)
//#endif
public class ServerBrandMixin {
    //#if MC >= 12102
    @Redirect(method = "handleLoginFinished", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ClientBrandRetriever;getClientModName()Ljava/lang/String;"))
    //#elif MC >= 12002
    @Redirect(method = "handleGameProfile", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ClientBrandRetriever;getClientModName()Ljava/lang/String;"))
    //#else
    @Redirect(method = "handleLogin", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ClientBrandRetriever;getClientModName()Ljava/lang/String;"))
    //#endif
    private String atw$name() {
        String theirs = ClientBrandRetriever.getClientModName();
        int more = theirs.indexOf(',');
        return more < 0 ? Version.BRAND : Version.BRAND + theirs.substring(more);
    }
}
