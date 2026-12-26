//#only MC >= 260300
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
//#if MC >= 260400
import com.mojang.blaze3d.pipeline.RenderPipeline;
//#else
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
//#endif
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
    //#if MC >= 260400
    @Shadow @Final private RenderPipeline nonOitPipeline;
    //#endif
    @Shadow @Final private RenderSetup state;
    //#if MC >= 260400
    @Override public RenderPipeline atw$pipeline() { return nonOitPipeline; }
    //#else
    @Override public RenderPipeline atw$pipeline() { return ((RenderType) (Object) this).pipeline(); }
    //#endif
    @Override public Object atw$picture() {
        Object main = ((SetupAccess) (Object) state).atw$textures().get("Sampler0");
        if (main == null) return null;
        Identifier where = ((BindingAccess) main).atw$location();
        //#if MC >= 260400
        return Minecraft.getInstance().getTextureManager().getTexture(where).textureView().texture();
        //#else
        return Minecraft.getInstance().getTextureManager().getTexture(where).getTexture();
        //#endif
    }
}
