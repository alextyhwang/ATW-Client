package com.atw.renderboost.ground;

/** What {@link com.atw.renderboost.hook.GroundHook} adds to WorldRenderer: how the quads just built are sorted. */
public interface GroundMesh {
    GroundSides atw$sides();
    void atw$sides(GroundSides sides);
}
