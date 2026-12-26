//#only MC >= 260300 || MC == 12111
package com.atw.modern.mixin;

import java.util.Map;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The pictures of a render type, by the shader's names. */
@Mixin(RenderSetup.class)
public interface SetupAccess {
    @Accessor("textures") Map<String, ?> atw$textures();
}
