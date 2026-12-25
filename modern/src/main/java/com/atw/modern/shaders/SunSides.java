//#only MC == 260401
package com.atw.modern.shaders;

import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.irisshaders.iris.shadows.ShadowRenderer;
import org.joml.Matrix4f;

/**
 * Sides of solid blocks that look away from the sun are not sent into the shadow map. A solid block is closed: whatever such a side
 * could darken lies behind a side that faces the sun already, so the map stays the same point for point. Leaves and plants have holes
 * and keep all their sides, and so do sides that lie along no axis.
 */
public final class SunSides {
    /** -Datw.shadow.sides=false sends all of them, as Iris does. The test driver changes it while playing. */
    public static boolean wanted = !"false".equals(System.getProperty("atw.shadow.sides"));
    /** Sides nearly along the light stay: rounding must not decide. */
    private static final float ALONG = -0.01f;

    private SunSides() {}

    /** Bits as in {@link ModelQuadFacing}. The light falls straight in the packs we offer; with a perspective map nothing is left out. */
    public static int facing() {
        Matrix4f view = ShadowRenderer.MODELVIEW, projection = ShadowRenderer.PROJECTION;
        if (!wanted || view == null || projection == null || projection.m23() != 0) return ModelQuadFacing.ALL;
        // Towards the light, in the world: the map's own depth axis.
        float x = view.m02(), y = view.m12(), z = view.m22();
        int sides = 1 << ModelQuadFacing.UNASSIGNED.ordinal();
        if (x > ALONG) sides |= 1 << ModelQuadFacing.POS_X.ordinal();
        if (x < -ALONG) sides |= 1 << ModelQuadFacing.NEG_X.ordinal();
        if (y > ALONG) sides |= 1 << ModelQuadFacing.POS_Y.ordinal();
        if (y < -ALONG) sides |= 1 << ModelQuadFacing.NEG_Y.ordinal();
        if (z > ALONG) sides |= 1 << ModelQuadFacing.POS_Z.ordinal();
        if (z < -ALONG) sides |= 1 << ModelQuadFacing.NEG_Z.ordinal();
        return sides;
    }
}
