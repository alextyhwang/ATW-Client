package com.atw.renderboost.ground;

import net.optifine.render.VboRange;
import net.optifine.render.VboRegion;

/** What {@link com.atw.renderboost.hook.GroundHook} adds to Minecraft's VertexBuffer. */
public interface GroundPart {
    VboRegion atw$region();
    VboRange atw$range();
    /** 0 stands for Minecraft's own way, quads. */
    int atw$mode();
    /** Null: not sorted, all of it is drawn. */
    GroundSides atw$sides();
    void atw$sides(GroundSides sides);
}
