//#only MC == 260401
package com.atw.modern.shaders;

import com.atw.modern.game.Mc;
import com.mojang.renderpearl.api.commands.RenderPass;
import java.util.List;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * The part of the screen in which something of a kind can be, as a rectangle around boxes of the world. Passes over the screen that
 * only matter there leave out the rest. Anything reaching behind the camera makes it the whole screen.
 */
public final class Spot {
    /** -Datw.spots=false works on the whole screen, as Minecraft does. The test driver changes it while playing. */
    public static boolean wanted = !"false".equals(System.getProperty("atw.spots"));
    /** Outlines of this frame. */
    public static final Spot outlines = new Spot();
    /** Words of this frame. */
    public static final Spot words = new Spot();

    private static final Matrix4f projection = new Matrix4f(), toScreen = new Matrix4f();
    private static final Vector4f corner = new Vector4f();
    /** Set while outlines are laid onto the picture. */
    private static boolean laying;

    private float left, bottom, right, top;
    private boolean all, none;

    /** The world's projection of this frame, with the swaying of steps and hits. */
    public static void projection(Matrix4f matrix) {
        projection.set(matrix);
    }

    /** Everything that will be outlined or named, before it is drawn. */
    public static void collect(List<EntityRenderState> states, Vec3 camera, Matrix4f view) {
        projection.mul(view, toScreen);
        outlines.clear();
        words.clear();
        for (EntityRenderState state : states) {
            double x = state.x - camera.x, y = state.y - camera.y, z = state.z - camera.z;
            if (state.appearsGlowing()) {
                // Arms, capes and things in hands reach out of the box they are hit in.
                double beside = state.boundingBoxWidth + 1.5;
                outlines.add(x - beside, y - 1, z - beside, x + beside, y + state.boundingBoxHeight + 1.5, z + beside);
            }
            if (state.nameTag != null && state.nameTagAttachment != null) {
                // Above it stand levels and scores, beside it marks.
                double wide = Mc.mc().font.width(state.nameTag) * 0.0125 + 1, up = y + state.nameTagAttachment.y;
                x += state.nameTagAttachment.x;
                z += state.nameTagAttachment.z;
                words.add(x - wide, up - 0.5, z - wide, x + wide, up + 2.5, z + wide);
            }
        }
    }

    /** Flat words at a place and size of their own. */
    public static void word(Matrix4f pose, float x0, float y0, float x1, float y1) {
        float m = 2;
        words.point(pose.transform(corner.set(x0 - m, y0 - m, 0, 1)));
        words.point(pose.transform(corner.set(x1 + m, y0 - m, 0, 1)));
        words.point(pose.transform(corner.set(x0 - m, y1 + m, 0, 1)));
        words.point(pose.transform(corner.set(x1 + m, y1 + m, 0, 1)));
    }

    /** A name handed in by itself. */
    public static void name(com.mojang.blaze3d.vertex.PoseStack pose, Vec3 at, net.minecraft.network.chat.Component name) {
        double wide = Mc.mc().font.width(name) * 0.0125 + 1;
        Matrix4f place = pose.last().pose();
        for (int i = 0; i < 8; i++) words.point(place.transform(corner.set((float) (at.x + ((i & 1) == 0 ? -wide : wide)), (float) (at.y + ((i & 2) == 0 ? -0.5 : 2.5)), (float) (at.z + ((i & 4) == 0 ? -wide : wide)), 1)));
    }

    private void clear() {
        left = bottom = Float.MAX_VALUE;
        right = top = -Float.MAX_VALUE;
        all = false;
        none = true;
    }

    private void add(double x0, double y0, double z0, double x1, double y1, double z1) {
        for (int i = 0; i < 8; i++) point(corner.set((float) ((i & 1) == 0 ? x0 : x1), (float) ((i & 2) == 0 ? y0 : y1), (float) ((i & 4) == 0 ? z0 : z1), 1));
    }

    /** A box wholly behind the camera is left out by none of its corners alone, so one of them there means the whole screen. */
    private void point(Vector4f at) {
        none = false;
        if (all) return;
        toScreen.transform(at);
        if (at.w < 0.1f) {
            all = true;
            return;
        }
        float x = at.x / at.w, y = at.y / at.w;
        left = Math.min(left, x);
        right = Math.max(right, x);
        bottom = Math.min(bottom, y);
        top = Math.max(top, y);
    }

    /** Limits a pass of this size to the spot and some points around it. */
    void limit(RenderPass pass, int width, int height, int around) {
        if (!wanted || all) return;
        if (none) {
            pass.enableScissor(0, 0, 1, 1);
            return;
        }
        int x0 = Math.clamp((long) Math.floor((left * 0.5 + 0.5) * width) - around, 0, width - 1), x1 = Math.clamp((long) Math.ceil((right * 0.5 + 0.5) * width) + around, x0 + 1, width);
        int y0 = Math.clamp((long) Math.floor((bottom * 0.5 + 0.5) * height) - around, 0, height - 1), y1 = Math.clamp((long) Math.ceil((top * 0.5 + 0.5) * height) + around, y0 + 1, height);
        pass.enableScissor(x0, y0, x1 - x0, y1 - y0);
    }

    /** One of the four passes that make an outline of a shape. Each reads two points further than it writes, so each gets a little less. */
    public static void outlinePass(String name, RenderPass pass, int width, int height) {
        if (!name.startsWith("minecraft:entity_outline/")) return;
        outlines.limit(pass, width, height, 16 - 3 * Math.clamp(name.charAt(name.length() - 1) - '0', 0, 4));
    }

    public static void laying(boolean now) {
        laying = now;
    }

    public static void lay(RenderPass pass, int width, int height) {
        if (laying) outlines.limit(pass, width, height, 5);
    }
}
