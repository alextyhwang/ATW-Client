//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** For {@link CopiesOld}: which type these corners are for. */
@Mixin(BufferBuilder.class)
public class OldCopyWriterMixin implements CopiesOld.Typed {
    @Unique private RenderType atw$type;
    @Override public RenderType atw$type() { return atw$type; }
    @Override public void atw$type(RenderType type) { atw$type = type; }
}
