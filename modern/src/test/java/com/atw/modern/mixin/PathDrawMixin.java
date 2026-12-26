package com.atw.modern.mixin;

import com.atw.modern.feature.Projectiles;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.View;
import com.atw.modern.test.MapFilm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: counts and times each drawing. */
@Mixin(value = Projectiles.class, remap = false)
public class PathDrawMixin {
    @Inject(method = "draw", at = @At("HEAD"))
    private static void atw$enter(Canvas canvas, View view, float partial, CallbackInfo info) { MapFilm.enter(); }

    @Inject(method = "draw", at = @At("RETURN"))
    private static void atw$leave(Canvas canvas, View view, float partial, CallbackInfo info) { MapFilm.leave(1); }
}
