package com.atw.modern.mixin;

import com.atw.modern.cit.Cit;
import java.util.List;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ReloadInstance;
//#if MC >= 11800
import net.minecraft.server.packs.resources.ReloadableResourceManager;
//#else
import net.minecraft.server.packs.resources.SimpleReloadableResourceManager;
//#endif
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Custom item textures are prepared each time the game loads its resource packs. */
//#if MC >= 11800
@Mixin(ReloadableResourceManager.class)
//#else
@Mixin(SimpleReloadableResourceManager.class)
//#endif
public class CitReloadMixin {
    @Shadow
    @Final
    private PackType type;

    //#if MC >= 11700
    @ModifyVariable(method = "createReload", at = @At("HEAD"), argsOnly = true)
    //#else
    @ModifyVariable(method = "createFullReload", at = @At("HEAD"), argsOnly = true)
    //#endif
    private List<PackResources> atw$packs(List<PackResources> packs) {
        return type == PackType.CLIENT_RESOURCES ? Cit.with(packs) : packs;
    }

    //#if MC >= 11700
    @Inject(method = "createReload", at = @At("RETURN"))
    //#else
    @Inject(method = "createFullReload", at = @At("RETURN"))
    //#endif
    private void atw$loaded(CallbackInfoReturnable<ReloadInstance> info) {
        if (type == PackType.CLIENT_RESOURCES) info.getReturnValue().done().whenComplete((done, problem) -> Cit.loaded(problem == null));
    }
}
