package com.atw.modern.mixin;

import com.atw.modern.cit.Cit;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
//#if MC >= 12104
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
//#else
import net.minecraft.client.renderer.ItemModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#endif
//#if MC >= 12111
import net.minecraft.resources.Identifier;
//#elif MC >= 12104
import net.minecraft.resources.ResourceLocation;
//#endif

/** Where the game picks the model of a stack, custom item textures have the first word. */
//#if MC >= 12104
@Mixin(ItemModelResolver.class)
//#else
@Mixin(ItemModelShaper.class)
//#endif
public class CitModelMixin {
    //#if MC >= 12111
    @ModifyVariable(method = "appendItemLayers", at = @At("STORE"), ordinal = 0)
    private Identifier atw$cit(Identifier model, ItemStackRenderState state, ItemStack stack) {
        Object own = Cit.find(stack);
        return own == null ? model : (Identifier) own;
    }
    //#elif MC >= 12104
    @ModifyVariable(method = "appendItemLayers", at = @At("STORE"), ordinal = 0)
    private ResourceLocation atw$cit(ResourceLocation model, ItemStackRenderState state, ItemStack stack) {
        Object own = Cit.find(stack);
        return own == null ? model : (ResourceLocation) own;
    }
    //#else
    @Inject(method = "getItemModel(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/client/resources/model/BakedModel;", at = @At("HEAD"), cancellable = true)
    private void atw$cit(ItemStack stack, CallbackInfoReturnable<BakedModel> info) {
        Object own = Cit.find(stack);
        if (own != null) info.setReturnValue((BakedModel) own);
    }
    //#endif
}
