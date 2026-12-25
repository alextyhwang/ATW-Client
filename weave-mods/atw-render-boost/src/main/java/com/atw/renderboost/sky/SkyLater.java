package com.atw.renderboost.sky;

import com.atw.renderboost.MacOptions;
import com.atw.renderboost.ground.OptiFine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.Project;

/**
 * Minecraft paints the sky over the whole picture, a pack's sky in several layers, and then most of it is covered by ground. Here the ground comes first and
 * the sky after it, before entities and everything one can see through.
 *
 * The sky is a small dome close to the camera. To lie behind all ground it is drawn at the greatest depth there is, where only pixels pass on which nothing
 * stands. Between the two places Minecraft draws nothing else but the ground's three solid layers.
 */
public final class SkyLater {
    /** Read in every frame. Not on a Mac, whose chips sort out covered pixels by themselves; nobody measured it there. */
    public static boolean on = Boolean.parseBoolean(System.getProperty("atw.sky.later", String.valueOf(!MacOptions.mac())));
    /** For tests: skies drawn after the ground, and those in their old place. */
    public static int later, before;
    private static RenderGlobal waiting;
    private static SkyPlace place;
    private static float part;
    private static int pass;
    private static float angle, shape, near, far;

    private SkyLater() {}

    /** The projection of the sky, which reaches further than that of the ground. Asking the driver for it later could mean waiting for it. */
    public static void perspective(float angle, float shape, float near, float far) {
        SkyLater.angle = angle;
        SkyLater.shape = shape;
        SkyLater.near = near;
        SkyLater.far = far;
        Project.gluPerspective(angle, shape, near, far);
    }

    /** Where Minecraft draws the sky. */
    public static void sky(RenderGlobal world, float part, int pass, Object place) {
        waiting = null;
        if (!on || !(place instanceof SkyPlace) || !can(pass)) {
            before++;
            world.renderSky(part, pass);
            return;
        }
        waiting = world;
        SkyLater.place = (SkyPlace) place;
        SkyLater.part = part;
        SkyLater.pass = pass;
        // What the sky leaves behind, the ground counts on.
        GlStateManager.disableBlend();
        GlStateManager.enableAlpha();
        GlStateManager.enableFog();
        GlStateManager.enableTexture2D();
        GlStateManager.depthMask(true);
    }

    /** Clouds below their height come before the ground and mix with the sky. A shader pack has its own order, red and blue glasses draw twice. The Nether has no sky, and the End's is a box. */
    private static boolean can(int pass) {
        WorldClient world = Minecraft.getMinecraft().theWorld;
        return pass == 2 && world != null && world.provider.isSurfaceWorld() && world.provider.getDimensionId() == 0 && !OptiFine.shaders() && OptiFine.cloudsOff();
    }

    /** After the ground's solid layers. */
    public static void draw() {
        if (waiting == null) return;
        RenderGlobal world = waiting;
        waiting = null;
        later++;
        place.atw$fog(-1, part);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        Project.gluPerspective(angle, shape, near, far);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GL11.glDepthRange(1, 1);
        try { world.renderSky(part, pass); }
        finally {
            GL11.glDepthRange(0, 1);
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            place.atw$fog(0, part);
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    public static String report() {
        String line = "later=" + later + " before=" + before + " outlines copied=" + OutlinePicture.copied + " left out=" + OutlinePicture.left;
        later = before = OutlinePicture.copied = OutlinePicture.left = 0;
        return line;
    }
}
