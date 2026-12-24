package scenes.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import scenes.Scenes;

/** The picture has its own size; the window only shows it. */
@Mixin(Window.class)
abstract class WindowSize {
    @Inject(method = "getWidth", at = @At("HEAD"), cancellable = true)
    private void width(CallbackInfoReturnable<Integer> back) {
        if (Scenes.width > 0) back.setReturnValue(Scenes.width);
    }

    @Inject(method = "getHeight", at = @At("HEAD"), cancellable = true)
    private void height(CallbackInfoReturnable<Integer> back) {
        if (Scenes.height > 0) back.setReturnValue(Scenes.height);
    }
}
