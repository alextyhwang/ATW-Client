package atwcrash.start;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "@GAME@", remap = false)
public abstract class StartMixin {
    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void begin(CallbackInfo info) {
        Start.begin();
    }
}
