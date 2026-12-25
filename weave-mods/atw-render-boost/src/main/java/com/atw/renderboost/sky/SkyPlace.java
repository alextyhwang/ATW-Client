package com.atw.renderboost.sky;

/** What the EntityRenderer also does for us. */
public interface SkyPlace {
    /** Minecraft's own setupFog: -1 for the sky, 0 for the ground. */
    void atw$fog(int what, float part);
}
