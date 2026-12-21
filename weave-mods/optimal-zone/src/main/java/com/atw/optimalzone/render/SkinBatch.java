package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.model.*;
import net.minecraft.util.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import java.util.List;

/** Render-thread only. Keep the fixed-function skin, lightmap, blend, depth and lighting active. */
public final class SkinBatch {
    private static final SkinBatch INSTANCE = new SkinBatch();
    private final FloatBuffer stream = BufferUtils.createFloatBuffer(7 * 24 * 8);
    private final PartPose pose = new PartPose();
    private ContextCapabilities context;
    private int vbo, vao;
    private boolean disabled, reported;
    private Field texture, updater, sprites, scaleX, scaleY, scaleZ;

    public static boolean draw(Object model, Object entity, float scale, boolean wear) {
        if (INSTANCE.disabled || !(entity instanceof EntityOtherPlayerMP player)
                || model.getClass() != ModelPlayer.class || scale != 0.0625F) return false;
        ModelPlayer m = (ModelPlayer) model;
        if (m.isChild || m.isRiding || player.isPlayerSleeping() || player.isSpectator()
                || player.isInvisible() || player.deathTime != 0) return false;
        try {
            return INSTANCE.render(m, wear, scale);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            INSTANCE.disabled = true;
            OptimalZoneMod.log("[ATW Overlay] Using original skin draws: " + error.getClass().getSimpleName());
            return false;
        }
    }

    private boolean render(ModelPlayer m, boolean wear, float scale) throws ReflectiveOperationException {
        if (!GLContext.getCapabilities().OpenGL30 || !GL11.glIsEnabled(GL11.GL_TEXTURE_2D)
                || !GL11.glIsEnabled(GL11.GL_LIGHTING) || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0
                || GL11.glGetInteger(GL11.GL_LIST_INDEX) != 0) return false;
        // OptiFine adds these fields at runtime. Unknown layouts use the unmodified group.
        if (texture == null) {
            texture = ModelRenderer.class.getField("textureLocation");
            updater = ModelRenderer.class.getField("modelUpdater");
            sprites = ModelRenderer.class.getField("spriteList");
            scaleX = ModelRenderer.class.getField("scaleX");
            scaleY = ModelRenderer.class.getField("scaleY");
            scaleZ = ModelRenderer.class.getField("scaleZ");
        }
        stream.clear();
        boolean ok = wear
                ? append(m.bipedLeftLegwear, scale) && append(m.bipedRightLegwear, scale)
                    && append(m.bipedLeftArmwear, scale) && append(m.bipedRightArmwear, scale)
                    && append(m.bipedBodyWear, scale)
                : append(m.bipedHead, scale) && append(m.bipedBody, scale)
                    && append(m.bipedRightArm, scale) && append(m.bipedLeftArm, scale)
                    && append(m.bipedRightLeg, scale) && append(m.bipedLeftLeg, scale)
                    && append(m.bipedHeadwear, scale);
        if (!ok || stream.position() == 0) return false;
        stream.flip();
        submit();
        return true;
    }

    private boolean append(ModelRenderer part, float scale) throws IllegalAccessException {
        if (part == null || part.getClass() != ModelRenderer.class) return false;
        if (part.isHidden || !part.showModel) return true;
        if (texture.get(part) != null || updater.get(part) != null || !((List<?>)sprites.get(part)).isEmpty()
                || scaleX.getFloat(part) != 1 || scaleY.getFloat(part) != 1 || scaleZ.getFloat(part) != 1) return false;
        TexturedQuad[] faces = StencilBatch.faces(part, false);
        if (faces == null) return false;
        pose.set(part, 0, scale);
        for (TexturedQuad face : faces) {
            if (!StencilBatch.valid(face) || face.invertNormal) return false;
            emit(stream, pose, face, scale);
        }
        return true;
    }

    static void emit(FloatBuffer out, PartPose p, TexturedQuad face, float scale) {
        PositionTextureVertex[] v = face.vertexPositions;
        Vec3 a = v[0].vector3D, b = v[1].vector3D, c = v[2].vector3D;
        double ux = c.xCoord - b.xCoord, uy = c.yCoord - b.yCoord, uz = c.zCoord - b.zCoord;
        double vx = a.xCoord - b.xCoord, vy = a.yCoord - b.yCoord, vz = a.zCoord - b.zCoord;
        double x = uy*vz - uz*vy, y = uz*vx - ux*vz, z = ux*vy - uy*vx;
        double length = Math.sqrt(x*x + y*y + z*z);
        double inv = length < 1e-4 ? 0 : 1 / length;
        float nx = (float)((p.xx*x + p.xy*y + p.xz*z) * inv);
        float ny = (float)((p.yx*x + p.yy*y + p.yz*z) * inv);
        float nz = (float)((p.zx*x + p.zy*y + p.zz*z) * inv);
        for (PositionTextureVertex vertex : v) {
            Vec3 pos = vertex.vector3D;
            float i = (float)pos.xCoord * scale, j = (float)pos.yCoord * scale, k = (float)pos.zCoord * scale;
            out.put(p.x + p.xx*i + p.xy*j + p.xz*k).put(p.y + p.yx*i + p.yy*j + p.yz*k)
                    .put(p.z + p.zx*i + p.zy*j + p.zz*k).put(vertex.texturePositionX).put(vertex.texturePositionY)
                    .put(nx).put(ny).put(nz);
        }
    }

    private void submit() {
        ContextCapabilities current = GLContext.getCapabilities();
        if (current != context) {
            context = current;
            vao = vbo = 0;
        }
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int client = GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE);
        try {
            boolean create = vao == 0;
            if (create) {
                vao = GL30.glGenVertexArrays();
                vbo = GL15.glGenBuffers();
                if (vao == 0 || vbo == 0) throw new IllegalStateException("skin buffer allocation");
            }
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, stream, GL15.GL_STREAM_DRAW);
            if (create) {
                GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
                GL11.glVertexPointer(3, GL11.GL_FLOAT, 32, 0L);
                GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 32, 12L);
                GL11.glNormalPointer(GL11.GL_FLOAT, 32, 20L);
                GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
                GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
                GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
            }
            GL11.glDrawArrays(GL11.GL_QUADS, 0, stream.remaining() / 8);
            if (!reported) {
                reported = true;
                OptimalZoneMod.log("[ATW Overlay] Batched textured skin parts");
            }
        } finally {
            GL30.glBindVertexArray(oldVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
            if (client != GL13.GL_TEXTURE0) GL13.glClientActiveTexture(client);
        }
    }
}
