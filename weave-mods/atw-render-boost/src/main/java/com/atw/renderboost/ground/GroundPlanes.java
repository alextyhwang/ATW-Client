package com.atw.renderboost.ground;

/** What {@link com.atw.renderboost.hook.GroundSearchHook} adds to ClippingHelper. */
public interface GroundPlanes {
    float[][] atw$frustum();
    /** OptiFine: everything counts as in view, for some shader packs. */
    boolean atw$off();
}
