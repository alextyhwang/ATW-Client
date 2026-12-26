//#only MC == 260401
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For {@link Copies}. */
@Mixin(RenderType.class)
public class CopyTypeMixin implements Copies.TypeAccess {
    @Shadow @Final private RenderPipeline nonOitPipeline;
    @Shadow @Final private RenderSetup state;
    @Override public RenderPipeline atw$pipeline() { return nonOitPipeline; }
    @Override public Object atw$picture() {
        Object main = ((SetupAccess) (Object) state).atw$textures().get("Sampler0");
        if (main == null) return null;
        Identifier where = ((BindingAccess) main).atw$location();
        return Minecraft.getInstance().getTextureManager().getTexture(where).textureView().texture();
    }
}
