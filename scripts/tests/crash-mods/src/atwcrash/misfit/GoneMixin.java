package atwcrash.misfit;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "@GAME@", remap = false)
public abstract class GoneMixin {
    @Inject(method = "aMethodOfAnotherVersion", at = @At("HEAD"), remap = false)
    private void gone(CallbackInfo info) {}
}
