package com.atw.rebrand.skin;

import com.atw.rebrand.look.Body;
import java.util.List;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/** Draws {@link Body} without a world. */
final class LookModel {
    private static final List<Body.Side> CLASSIC_INNER = Body.player(false, false), CLASSIC_OUTER = Body.player(false, true),
            SLIM_INNER = Body.player(true, false), SLIM_OUTER = Body.player(true, true), CAPE = Body.cape();

    private LookModel() {}

    /** x, y is where the middle of the body goes. Real pixels; angles in degrees. cape 0 draws none. */
    static void draw(int skin, boolean slim, int cape, float x, float y, float scale, float yaw, float pitch) {
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        GlStateManager.depthMask(true);
        // The boxes only need to hide each other, not anything drawn before or after.
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GlStateManager.disableCull();
        GlStateManager.enableAlpha();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
        GlStateManager.enableTexture2D();
        GlStateManager.color(1, 1, 1, 1);
        try {
            sides(slim ? SLIM_INNER : CLASSIC_INNER, skin, 64, x, y, scale, yaw, pitch);
            if (cape != 0) sides(CAPE, cape, 32, x, y, scale, yaw, pitch);
            sides(slim ? SLIM_OUTER : CLASSIC_OUTER, skin, 64, x, y, scale, yaw, pitch);
        } finally {
            GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
            GlStateManager.enableCull();
            GlStateManager.disableAlpha();
            if (!depth) GlStateManager.disableDepth();
        }
    }

    private static void sides(List<Body.Side> sides, int texture, float tall, float x, float y, float scale, float yaw, float pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
        float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b);
        GlStateManager.bindTexture(texture);
        WorldRenderer out = Tessellator.getInstance().getWorldRenderer();
        out.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (Body.Side side : sides) {
            float nz = side.nz() * ca - side.nx() * sa, nx = side.nx() * ca + side.nz() * sa, ny = side.ny() * cb + nz * sb;
            nz = nz * cb - side.ny() * sb;
            int light = Math.round(255 * Body.light(nx, ny, nz));
            for (float[] c : side.corners()) {
                float px = c[0] * ca + c[2] * sa, pz = c[2] * ca - c[0] * sa, py = c[1] - Body.TALL / 2;
                out.pos(x + px * scale, y + (py * cb + pz * sb) * scale, (pz * cb - py * sb) * 4).tex(c[3] / 64, c[4] / tall).color(light, light, light, 255).endVertex();
            }
        }
        Tessellator.getInstance().draw();
    }
}
