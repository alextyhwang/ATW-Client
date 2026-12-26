//#only MC == 12111
package com.atw.modern.mixin;

import com.atw.modern.crowd.CopiesOld;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For {@link CopiesOld}. */
@Mixin(SpriteContents.class)
public class OldCopyPictureMixin implements CopiesOld.Picture {
    @Shadow @Final private NativeImage originalImage;

    @Override public NativeImage atw$picture() { return originalImage; }
}
