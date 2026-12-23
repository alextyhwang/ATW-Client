package atwcrash.world;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "@PLAYER@", remap = false)
public abstract class PlayerMixin {
    @Inject(method = "@PLAYER_TICK@", at = @At("HEAD"), remap = false)
    private void later(CallbackInfo info) {
        Later.tick();
    }
}
