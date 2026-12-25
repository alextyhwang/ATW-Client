package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import net.minecraft.client.model.ModelBox;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.PositionTextureVertex;
import net.minecraft.client.model.TexturedQuad;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.util.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.FloatBuffer;
import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** Only the color-masked geometry of the ordinary adult player. No skin or layer draws. */
final class StencilBatch {
    private final PartPose pose = new PartPose();
    private final FloatBuffer vertices = BufferUtils.createFloatBuffer(12 * 6 * 4 * 3);
    private GpuStencil gpu = gpuEnabled() ? new GpuStencil() : null;

    private static boolean gpuEnabled() {
        String override = System.getenv("ATW_GPU_STENCIL");
        return override == null ? RenderOptions.fast() : "1".equals(override);
    }

    private ContextCapabilities context;
    private int vao, vbo;
    private boolean disabled, reported;
    private static final EnumPlayerModelParts[] PARTS = EnumPlayerModelParts.values();
    private final WeakHashMap<EntityPlayer, Observation> observations = new WeakHashMap<>();
    private record Observation(WeakReference<EntityPlayer> player, ModelPlayer model, int tick, int state) {}
    private boolean sampling;

    // Lunar can enable all six skin layers inside ModelPlayer.render. Learn
    // that transition from the unmodified draw for this exact player and tick.
    boolean admit(ModelPlayer m, EntityPlayer p) {
        sampling = false;
        int layers = layers(m);
        if (layers == 6) return true;
        if (layers != 0) return false;
        Observation last = observations.get(p);
        if (last != null && last.player.get() == p && last.model == m && last.tick == p.ticksExisted
                && last.state == state(p)) return true;
        sampling = true;
        return false;
    }

    void observe(ModelPlayer m, EntityPlayer p) {
        if (!sampling) return;
        sampling = false;
        if (layers(m) == 6) {
            if (observations.size() >= 256) observations.clear();
            observations.put(p, new Observation(new WeakReference<>(p), m, p.ticksExisted, state(p)));
        } else observations.remove(p);
    }

    private static int state(EntityPlayer p) {
        int mask = p.isSneaking() ? 128 : 0;
        for (EnumPlayerModelParts part : PARTS) if (p.isWearing(part)) mask |= part.getPartMask();
        return mask;
    }

    static int layers(ModelPlayer m) {
        if (m.bipedHeadwear.isHidden || m.bipedBodyWear.isHidden || m.bipedLeftArmwear.isHidden
                || m.bipedRightArmwear.isHidden || m.bipedLeftLegwear.isHidden || m.bipedRightLegwear.isHidden) return -1;
        return (m.bipedHeadwear.showModel ? 1 : 0) + (m.bipedBodyWear.showModel ? 1 : 0)
                + (m.bipedLeftArmwear.showModel ? 1 : 0) + (m.bipedRightArmwear.showModel ? 1 : 0)
                + (m.bipedLeftLegwear.showModel ? 1 : 0) + (m.bipedRightLegwear.showModel ? 1 : 0);
    }

    boolean available() {
        // The stream of corners needs a vertex array object, the mesh does not.
        return !disabled && (GLContext.getCapabilities().OpenGL30 || gpu != null && GLContext.getCapabilities().OpenGL20)
                && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == 0
                && GL11.glGetInteger(GL11.GL_LIST_INDEX) == 0;
    }

    boolean draw(ModelPlayer model, boolean sneak, float scale, float outline, int fillRef) {
        try {
            if (gpu != null) {
                try {
                    if (gpu.draw(model, sneak, scale, outline, fillRef)) return true;
                } catch (RuntimeException | LinkageError error) {
                    gpu = null;
                    OptimalZoneMod.log("[ATW Overlay] GPU stencil disabled: " + error.getMessage());
                    return false; // Caller clears any partial stencil before replay.
                }
            }
            if (PlainArrays.needed() || !prepare(model, sneak, scale)) return false;
            return submit(outline, fillRef);
        } catch (RuntimeException | LinkageError e) {
            disabled = true;
            OptimalZoneMod.log("[ATW Overlay] Using original player stencil after " + e.getClass().getSimpleName());
            return false;
        }
    }

    boolean prepare(ModelPlayer m, boolean sneak, float scale) {
        vertices.clear();
        float y = sneak ? 0.2F : 0;
        if (!(append(m.bipedHead, y, scale) && append(m.bipedBody, y, scale)
                && append(m.bipedRightArm, y, scale) && append(m.bipedLeftArm, y, scale)
                && append(m.bipedRightLeg, y, scale) && append(m.bipedLeftLeg, y, scale)
                && append(m.bipedHeadwear, y, scale, true) && append(m.bipedLeftLegwear, y, scale, true)
                && append(m.bipedRightLegwear, y, scale, true) && append(m.bipedLeftArmwear, y, scale, true)
                && append(m.bipedRightArmwear, y, scale, true) && append(m.bipedBodyWear, y, scale, true))) return false;
        vertices.flip();
        return vertices.hasRemaining();
    }

    private boolean append(ModelRenderer part, float y, float scale) {
        return append(part, y, scale, false);
    }

    private boolean append(ModelRenderer part, float y, float scale, boolean outer) {
        TexturedQuad[] faces = faces(part, outer);
        if (faces == null) return false;
        pose.set(part, y, scale);
        return appendFaces(vertices, faces, scale, pose);
    }

    static TexturedQuad[] faces(ModelRenderer part, boolean outer) {
        if (part == null || part.getClass() != ModelRenderer.class) return null;
        if (!outer && (part.isHidden || !part.showModel)) return null;
        if ((part.childModels != null && !part.childModels.isEmpty()) || part.cubeList.size() != 1) return null;
        ModelBox box = part.cubeList.get(0);
        if (box == null || box.getClass() != ModelBox.class || box.quadList == null || box.quadList.length != 6) return null;
        return box.quadList;
    }

    static boolean valid(TexturedQuad face) {
        return face != null && face.getClass() == TexturedQuad.class && face.nVertices == 4
                && face.vertexPositions != null && face.vertexPositions.length == 4;
    }

    // ModelRenderer applies T * Rz * Ry * Rx. Read the actual quad vertices, not
    // the nominal box bounds which omit the outer skin and hat inflation.
    static boolean appendFaces(FloatBuffer out, TexturedQuad[] faces, float scale, PartPose t) {
        for (TexturedQuad face : faces) {
            if (!valid(face)) return false;
            for (PositionTextureVertex vertex : face.vertexPositions) {
                Vec3 p = vertex.vector3D;
                float a = (float)p.xCoord * scale, b = (float)p.yCoord * scale, c = (float)p.zCoord * scale;
                out.put(t.x + t.xx*a + t.xy*b + t.xz*c).put(t.y + t.yx*a + t.yy*b + t.yz*c)
                        .put(t.z + t.zx*a + t.zy*b + t.zz*c);
            }
        }
        return true;
    }

    private boolean submit(float outline, int fillRef) {
        // One fixed-size stream per context. Never delete stale names in a replacement context.
        ContextCapabilities current = GLContext.getCapabilities();
        if (current != context) {
            context = current;
            vao = vbo = 0;
        }
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        try {
            boolean create = vao == 0;
            if (create) {
                vao = GL30.glGenVertexArrays();
                vbo = GL15.glGenBuffers();
                if (vao == 0 || vbo == 0) {
                    disabled = true;
                    return false;
                }
            }
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STREAM_DRAW);
            if (create) {
                GL11.glVertexPointer(3, GL11.GL_FLOAT, 0, 0L);
                GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            }
            int count = vertices.remaining() / 3;
            GlStateManager.pushMatrix();
            try {
                GlStateManager.scale(outline, outline, outline);
                GL11.glDrawArrays(GL11.GL_QUADS, 0, count);
            } finally {
                GlStateManager.popMatrix();
            }
            GL11.glStencilFunc(GL11.GL_ALWAYS, fillRef, 0xFF);
            GL11.glDrawArrays(GL11.GL_QUADS, 0, count);
            if (!reported) {
                reported = true;
                OptimalZoneMod.log("[ATW Overlay] Batched player stencil, vertices=" + count);
            }
            return true;
        } finally {
            GL30.glBindVertexArray(oldVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        }
    }
}
