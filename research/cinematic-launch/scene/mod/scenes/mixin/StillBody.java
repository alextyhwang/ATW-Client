package scenes.mixin;

import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import scenes.Scenes;

/** While animals look around, only their heads turn. The game would turn the body after the head: a sniffer spun on the spot. */
@Mixin(Mob.class)
abstract class StillBody {
    @Inject(method = "tickHeadTurn", at = @At("HEAD"), cancellable = true)
    private void stay(float turn, CallbackInfo info) {
        if (Scenes.alive()) info.cancel();
    }
}
