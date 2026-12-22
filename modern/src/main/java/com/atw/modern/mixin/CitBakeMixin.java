//#only MC < 12104
package com.atw.modern.mixin;

import com.atw.modern.cit.Cit;
import com.atw.modern.game.Mc;
import net.minecraft.client.resources.model.ModelResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC >= 12102
import net.minecraft.client.resources.model.ModelDiscovery;
import net.minecraft.client.resources.model.UnbakedModel;
//#else
import net.minecraft.client.resources.model.ModelBakery;
//#endif
//#if MC >= 12100
import net.minecraft.resources.ResourceLocation;
//#endif

/**
 * Until 1.21.3 the game bakes only the models of items it knows. Ours are added near the end of that list:
 * Fabric gets ready somewhere at its start, and any model before that silently becomes the missing one.
 */
//#if MC >= 12102
@Mixin(ModelDiscovery.class)
//#else
@Mixin(ModelBakery.class)
//#endif
public abstract class CitBakeMixin {
    @Unique
    private boolean atw$added;

    //#if MC >= 12102
    @Shadow
    private void registerTopModel(ModelResourceLocation id, UnbakedModel model) {}

    @Shadow
    abstract UnbakedModel getBlockModel(ResourceLocation id);

    @Inject(method = "registerStandardModels", at = @At("TAIL"))
    private void atw$add(CallbackInfo info) {
        for (String name : Cit.models()) registerTopModel(ModelResourceLocation.inventory(Mc.id("atwcit", name)), getBlockModel(Mc.id("atwcit", "item/" + name)));
    }
    //#elif MC >= 12100
    @Shadow
    private void loadItemModelAndDependencies(ResourceLocation id) {}

    @Inject(method = "loadItemModelAndDependencies", at = @At("RETURN"))
    private void atw$add(ResourceLocation id, CallbackInfo info) {
        if (atw$added) return;
        atw$added = true;
        for (String name : Cit.models()) loadItemModelAndDependencies(Mc.id("atwcit", name));
    }
    //#else
    @Shadow
    private void loadTopLevel(ModelResourceLocation id) {}

    @Inject(method = "loadTopLevel", at = @At("RETURN"))
    private void atw$add(ModelResourceLocation id, CallbackInfo info) {
        if (atw$added || !id.getPath().equals("trident_in_hand")) return;
        atw$added = true;
        for (String name : Cit.models()) loadTopLevel(new ModelResourceLocation(Mc.id("atwcit", name), "inventory"));
    }
    //#endif
}
