package com.atw.modern.mixin;

import com.atw.modern.feature.Minimap;
import com.atw.modern.game.Canvas;
import com.atw.modern.test.MapFilm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only in test jars: counts and times each drawing of the map. */
@Mixin(value = Minimap.class, remap = false)
public class MapDrawMixin {
    @Inject(method = "draw(Lcom/atw/modern/game/Canvas;F)V", at = @At("HEAD"))
    private void atw$enter(Canvas canvas, float partial, CallbackInfo info) { MapFilm.enter(); }

    @Inject(method = "draw(Lcom/atw/modern/game/Canvas;F)V", at = @At("RETURN"))
    private void atw$leave(Canvas canvas, float partial, CallbackInfo info) { MapFilm.leave(0); }
}
