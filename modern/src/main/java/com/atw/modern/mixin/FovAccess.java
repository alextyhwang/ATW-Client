//#only MC < 260100
package com.atw.modern.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GameRenderer.class)
public interface FovAccess {
    //#if MC >= 12102
    @Invoker("getFov")
    float atw$fov(Camera camera, float partial, boolean changing);
    //#else
    @Invoker("getFov")
    double atw$fov(Camera camera, float partial, boolean changing);
    //#endif
}
