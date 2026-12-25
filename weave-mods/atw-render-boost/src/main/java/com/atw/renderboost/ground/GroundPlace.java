package com.atw.renderboost.ground;

import net.minecraft.world.chunk.Chunk;

/** What {@link com.atw.renderboost.hook.GroundSearchHook} adds to RenderChunk for the search. */
public interface GroundPlace {
    /** Its entry in OptiFine's lists of what is in view. */
    Object atw$info();
    Chunk atw$chunk();
}
