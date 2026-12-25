package com.atw.renderboost.load;

import java.util.Set;
import net.minecraft.client.renderer.chunk.ChunkCompileTaskGenerator;

/** What a RenderChunk also answers. */
public interface LoadPiece {
    /** The blocks it asked the renderer to draw always, such as beacons. */
    Set<?> atw$always();
    /** What a builder last got to do for it. */
    ChunkCompileTaskGenerator atw$task();
}
