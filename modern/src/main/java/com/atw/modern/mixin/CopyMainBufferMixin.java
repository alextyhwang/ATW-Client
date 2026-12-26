//#only MC >= 260200
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For {@link Copies}. */
@Mixin(FeatureRenderDispatcher.class)
public class CopyMainBufferMixin implements Copies.BufferAccess {
    @Shadow @Final private StagedVertexBuffer stagedVertexBuffer;

    @Override public StagedVertexBuffer atw$buffer() { return stagedVertexBuffer; }
}
