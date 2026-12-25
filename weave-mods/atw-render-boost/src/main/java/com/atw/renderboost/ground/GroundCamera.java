package com.atw.renderboost.ground;

/** What {@link com.atw.renderboost.hook.GroundSearchHook} adds to Minecraft's Frustum. */
public interface GroundCamera {
    GroundPlanes atw$planes();
    double atw$x();
    double atw$y();
    double atw$z();
}
