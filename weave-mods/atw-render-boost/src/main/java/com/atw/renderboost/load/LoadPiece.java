package com.atw.renderboost.load;

import java.util.Set;

/** What a RenderChunk also answers: the blocks it asked the renderer to draw always, such as beacons. */
public interface LoadPiece { Set<?> atw$always(); }
