//#only MC >= 260300
package com.atw.modern.mixin;

import com.atw.modern.crowd.Copies;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** What rides along with this draw, for {@link Copies}. */
@Mixin(StagedVertexBuffer.Draw.class)
public class CopyRideMixin implements Copies.Carrier {
    @Unique private Copies.Ride atw$ride;

    @Override public Copies.Ride atw$ride(boolean wanted) {
        if (atw$ride == null && wanted) atw$ride = new Copies.Ride();
        return atw$ride;
    }
}
