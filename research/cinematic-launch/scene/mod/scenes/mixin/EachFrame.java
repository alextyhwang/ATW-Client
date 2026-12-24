package scenes.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import scenes.Scenes;

@Mixin(Minecraft.class)
abstract class EachFrame {
    @Inject(method = "runTick", at = @At("TAIL"))
    private void frame(boolean advance, CallbackInfo info) {
        Scenes.frame();
    }
}
