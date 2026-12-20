package net.vulkanmod.mixin.feature;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.util.Session;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Session.class)
public abstract class SessionMixin {
    @Shadow @Mutable @Final private String accessToken;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void atw$readSession(CallbackInfo ci) throws IOException {
        if (!"true".equals(System.clearProperty("atw.session.stdin"))) return;
        String token = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        if (token == null || token.isBlank()) throw new IOException("Missing ATW session");
        accessToken = token;
    }
}
