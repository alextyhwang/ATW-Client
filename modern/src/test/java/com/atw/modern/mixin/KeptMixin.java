package com.atw.modern.mixin;

import com.atw.modern.Atw;
import com.atw.modern.game.Canvas;
import com.atw.modern.test.MapFilm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: "kept on" draws what belongs into every frame with the HUD, inside the picture Lunar keeps, to compare the two in one game. */
@Mixin(value = Atw.class, remap = false)
public class KeptMixin {
    @Inject(method = "fresh", at = @At("HEAD"), cancellable = true)
    private static void atw$fresh(Canvas canvas, float partial, CallbackInfo info) {
        if (MapFilm.kept && !MapFilm.inside) info.cancel();
    }

    @Inject(method = "hud", at = @At("HEAD"))
    private static void atw$hud(Canvas canvas, float partial, CallbackInfo info) {
        if (!MapFilm.kept) return;
        MapFilm.inside = true;
        Atw.fresh(canvas, partial);
        MapFilm.inside = false;
    }
}
