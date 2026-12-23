//#only MC >= 12106
package com.atw.modern.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
//#if MC >= 260100
import net.minecraft.client.renderer.state.gui.GuiRenderState;
//#else
import net.minecraft.client.gui.render.state.GuiRenderState;
//#endif

//#if MC >= 260100
@Mixin(net.minecraft.client.gui.GuiGraphicsExtractor.class)
//#else
@Mixin(net.minecraft.client.gui.GuiGraphics.class)
//#endif
public interface GuiStateAccess {
    @Accessor("guiRenderState")
    GuiRenderState atw$state();
}
