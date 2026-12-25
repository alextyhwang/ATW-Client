//#only MC >= 260400
package com.atw.modern.mixin;

import com.atw.modern.test.GpuTime;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only in test jars: every pass and copy on Vulkan, for {@link GpuTime}. */
@Mixin(VulkanCommandEncoder.class)
public class GpuPassMixin {
    @Inject(method = "createRenderPass", at = @At("HEAD"))
    private void atw$pass(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPassBackend> info) { GpuTime.pass(String.valueOf(descriptor.label().get())); }

    @Inject(method = "copyTextureToTexture", at = @At("HEAD"))
    private void atw$copy(CallbackInfo info) { GpuTime.pass("copy"); }
}
