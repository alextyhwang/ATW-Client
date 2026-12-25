//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For {@link CopiesOld}. */
@Mixin(RenderType.class)
public class OldCopyTypeMixin implements CopiesOld.Pictured {
    @Shadow @Final private RenderSetup state;
    @Override public Object atw$main() {
        Object main = ((SetupAccess) (Object) state).atw$textures().get("Sampler0");
        return main == null ? null : Minecraft.getInstance().getTextureManager().getTexture(((BindingAccess) main).atw$location()).getTexture();
    }
}
