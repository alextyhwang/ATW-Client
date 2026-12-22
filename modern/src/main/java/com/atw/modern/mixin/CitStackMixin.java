package com.atw.modern.mixin;

import com.atw.modern.cit.Cit;
import com.atw.modern.cit.CitStack;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemStack.class)
public class CitStackMixin implements CitStack {
    @Unique
    private Cit.Memo atw$memo;

    @Override
    public Cit.Memo atw$cit() {
        return atw$memo;
    }

    @Override
    public void atw$cit(Cit.Memo memo) {
        atw$memo = memo;
    }
}
