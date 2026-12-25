package com.atw.renderboost.terrain;

import net.optifine.render.VboRange;
import net.optifine.render.VboRegion;

/** What {@link com.atw.renderboost.hook.RegionGapsHook} adds to Minecraft's VertexBuffer. */
public interface RegionPiece {
    /** From now on it lives in this region. Its place there, still empty. */
    VboRange atw$to(VboRegion region);
}
