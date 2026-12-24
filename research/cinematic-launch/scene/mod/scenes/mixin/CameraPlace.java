package scenes.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import scenes.Scenes;

/** Holds the camera exactly where the scene wants it. */
@Mixin(Camera.class)
abstract class CameraPlace {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(double x, double y, double z);
    @Shadow @org.spongepowered.asm.mixin.Final private org.joml.Quaternionf rotation;

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void place(float part, CallbackInfo info) {
        double[] c = Scenes.camera;
        if (c == null) return;
        setRotation((float) c[3], (float) c[4]);
        if (c.length > 6) rotation.rotateZ((float) Math.toRadians(c[6]));
        setPosition(c[0], c[1], c[2]);
    }

    @Inject(method = "calculateFov", at = @At("HEAD"), cancellable = true)
    private void fov(float part, CallbackInfoReturnable<Float> back) {
        if (Scenes.camera != null) back.setReturnValue((float) Scenes.camera[5]);
    }
}
