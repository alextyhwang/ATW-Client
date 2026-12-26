//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import net.minecraft.client.renderer.OutlineBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For {@link CopiesOld}. */
@Mixin(OutlineBufferSource.class)
public class OldCopyColorMixin implements CopiesOld.Colored {
    @Shadow private int outlineColor;

    @Override public int atw$color() { return outlineColor; }
}
