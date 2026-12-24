package scenes.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import scenes.Scenes;

/** While a film is made, water and glow move by the film's time instead of the time it takes to draw. */
@Mixin(targets = "net.irisshaders.iris.uniforms.SystemTimeUniforms$Timer", remap = false)
abstract class ShaderClock {
    @ModifyVariable(method = "beginFrame", at = @At("HEAD"), argsOnly = true)
    private long time(long real) {
        return Scenes.clock > 0 ? Scenes.clock : real;
    }
}
