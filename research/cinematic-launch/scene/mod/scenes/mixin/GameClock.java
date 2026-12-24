package scenes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import scenes.Scenes;

/** While a film is made the game ticks by the film's time: one tick for each twentieth of a second of film, however long drawing takes. */
@Mixin(targets = "net.minecraft.client.DeltaTracker$Timer")
abstract class GameClock {
    @ModifyVariable(method = "advanceGameTime", at = @At("HEAD"), argsOnly = true)
    private long time(long real) {
        return Scenes.millis(real);
    }
}
