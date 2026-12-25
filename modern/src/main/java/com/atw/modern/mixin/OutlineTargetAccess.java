//#only MC == 260401
package com.atw.modern.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelRenderer.class)
public interface OutlineTargetAccess {
    @Accessor("entityOutlineTarget") RenderTarget atw$outlineTarget();
}
