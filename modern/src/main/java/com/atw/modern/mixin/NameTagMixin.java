package com.atw.modern.mixin;

import com.atw.modern.feature.NameMarks;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
//#if MC >= 12102
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#else
import org.spongepowered.asm.mixin.injection.ModifyVariable;
//#endif

/** The name above a player's head, with the mark of the player's client. */
@Mixin(EntityRenderer.class)
public class NameTagMixin {
    //#if MC >= 12102
    @Inject(method = "getNameTag", at = @At("RETURN"), cancellable = true)
    private void atw$mark(Entity entity, CallbackInfoReturnable<Component> info) {
        Component name = info.getReturnValue(), marked = NameMarks.label(name, entity);
        if (marked != name) info.setReturnValue(marked);
    }
    //#else
    @ModifyVariable(method = "renderNameTag", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Component atw$mark(Component words, Entity entity) {
        return NameMarks.label(words, entity);
    }
    //#endif
}
