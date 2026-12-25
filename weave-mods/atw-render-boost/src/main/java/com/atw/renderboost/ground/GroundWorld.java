package com.atw.renderboost.ground;

import java.util.List;
import net.minecraft.client.renderer.ViewFrustum;

/** What {@link com.atw.renderboost.hook.GroundSearchHook} adds to RenderGlobal. */
@SuppressWarnings("rawtypes")
public interface GroundWorld {
    ViewFrustum atw$grid();
    int atw$distance();
    int atw$distanceSquared();
    List atw$infos();
    List atw$entities();
    List atw$tiles();
    void atw$clear();
}
