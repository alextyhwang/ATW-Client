package atwcrash.memory;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "@GAME@", remap = false)
public abstract class FullMixin {
    @Inject(method = "@TICK@", at = @At("HEAD"), remap = false)
    private void fill(CallbackInfo info) {
        Full.tick();
    }
}
