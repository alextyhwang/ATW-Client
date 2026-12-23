package atwcrash.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The error is thrown in the game's own class, so only the method's name leads here. */
@Mixin(targets = "@GAME@", remap = false)
public abstract class TickMixin {
    @Unique private int ticks;

    @Inject(method = "@TICK@", at = @At("HEAD"), remap = false)
    private void broken(CallbackInfo info) {
        if (++ticks > 40) throw new IllegalStateException("Crash test: a mixin that fails");
    }
}
