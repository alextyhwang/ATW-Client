//#only MC == 260401
package com.atw.modern.mixin;

import java.nio.ByteBuffer;
import net.irisshaders.iris.uniforms.buffer.FrameUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

/** For {@link com.atw.modern.shaders.KeptShadow}. */
@Pseudo
@Mixin(value = FrameUniforms.class, remap = false)
public interface IrisUniformsAccess {
    @Invoker("data") ByteBuffer atw$data();
}
