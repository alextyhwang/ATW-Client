package com.atw.renderboost.terrain;

import net.optifine.render.VboRegion;

/** What {@link com.atw.renderboost.hook.RegionGapsHook} adds to OptiFine's VboRegion. */
public interface RegionMaker {
    /** Another one for the same layer. */
    VboRegion atw$more();
    /** The layer's number. */
    int atw$layer();
}
