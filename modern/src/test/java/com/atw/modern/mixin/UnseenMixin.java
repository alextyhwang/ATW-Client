//#only MC >= 260400
package com.atw.modern.mixin;

import com.atw.modern.test.Bench;
import com.mojang.renderpearl.api.device.GpuSurface;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Only in test jars. A hidden desktop shows 128 frames a second and the game waits for that. With "lobby show off" it asks for no picture of the window, so it draws and hands over everything as always and leaves only the showing out. */
@Mixin(Minecraft.class)
public abstract class UnseenMixin {
    @Redirect(method = "renderFrame", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/api/device/GpuSurface;acquireNextTexture()V"))
    private void atw$unseen(GpuSurface window) throws Exception {
        if (!Bench.unseen) window.acquireNextTexture();
    }
}
