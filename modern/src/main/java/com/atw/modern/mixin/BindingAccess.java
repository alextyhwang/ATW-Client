//#only MC == 260401 || MC == 12111
package com.atw.modern.mixin;

import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Which picture one of {@link SetupAccess} is. */
@Mixin(targets = "net.minecraft.client.renderer.rendertype.RenderSetup$TextureBinding")
public interface BindingAccess {
    @Accessor("location") Identifier atw$location();
}
