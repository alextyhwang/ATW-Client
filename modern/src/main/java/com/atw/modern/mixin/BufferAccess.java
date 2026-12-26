//#only MC < 12100
package com.atw.modern.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** For Corners, which writes many at once. */
@Mixin(BufferBuilder.class)
public interface BufferAccess {
    @Accessor("buffer")
    ByteBuffer atw$bytes();

    @Accessor("nextElementByte")
    int atw$at();

    @Accessor("nextElementByte")
    void atw$at(int at);

    @Accessor("vertices")
    int atw$corners();

    @Accessor("vertices")
    void atw$corners(int corners);

    @Accessor("building")
    void atw$building(boolean building);

    @Invoker("ensureCapacity")
    void atw$room(int bytes);
}
