//#only MC == 260401 || MC == 12111
package com.atw.modern.mixin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** For {@code Body}. */
@Mixin(ModelPart.class)
public interface PartAccess {
    @Accessor("cubes") List<ModelPart.Cube> atw$cubes();
    @Accessor("children") Map<String, ModelPart> atw$children();
}
