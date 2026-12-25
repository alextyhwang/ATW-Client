package com.atw.renderboost.ground;

/** What {@link com.atw.renderboost.hook.GroundHook} adds to RenderChunk for drawing. */
public interface GroundPiece {
    /** The corner of its region. */
    int atw$regionX();
    int atw$regionZ();
    /** One layer's part of the region's buffer. */
    GroundPart atw$part(int layer);
}
