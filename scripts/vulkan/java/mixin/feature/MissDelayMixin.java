package net.vulkanmod.mixin.feature;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(MinecraftClient.class)
public abstract class MissDelayMixin {
    // Only the two missed-attack assignments in 1.8.9. Preserve focus and GUI delays.
    @ModifyConstant(method = "doAttack()V", constant = @Constant(intValue = 10), require = 2, allow = 2)
    private int atw$miss(int delay) {
        return 0;
    }
}
