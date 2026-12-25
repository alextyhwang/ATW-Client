package com.atw.renderboost.ground;

import java.util.List;

/** What {@link com.atw.renderboost.hook.GroundHook} adds to VboRenderList. */
public interface GroundList {
    List<?> atw$pieces();
    double atw$x();
    double atw$y();
    double atw$z();
    /** OptiFine's own setting of the vertex format, for shader packs too. */
    void atw$pointers();
}
