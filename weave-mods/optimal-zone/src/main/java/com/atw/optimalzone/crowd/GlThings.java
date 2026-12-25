package com.atw.optimalzone.crowd;

import com.atw.fast.crowd.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureMap;
import org.lwjgl.opengl.*;

/** Things in hands: one draw for all who hold the same. */
final class GlThings {
    static final Things things = new Things();
    private static ContextCapabilities context;
    private static int meshes, stream, revision;
    private static Program plain, shine;

    private static final class Program {
        final int id, round, fog, way, tint;
        Program(String vertex) {
            id = Game.program(vertex, ThingShader.FRAGMENT, ThingShader.ATTRIBUTES);
            round = GL20.glGetUniformLocation(id, "round");
            fog = GL20.glGetUniformLocation(id, "fog");
            way = GL20.glGetUniformLocation(id, "way");
            tint = GL20.glGetUniformLocation(id, "tint");
            GL20.glUseProgram(id);
            GL20.glUniform1i(GL20.glGetUniformLocation(id, "blocks"), 0);
            GL20.glUniform1i(GL20.glGetUniformLocation(id, "lightmap"), 1);
            GL20.glUseProgram(0);
        }
        void use() {
            GL20.glUseProgram(id);
            int mode = GL11.glIsEnabled(GL11.GL_FOG) ? GL11.glGetInteger(GL11.GL_FOG_MODE) : 0;
            GL20.glUniform1i(fog, mode);
            GL20.glUniform1f(round, mode != 0 && context.GL_NV_fog_distance && GL11.glGetInteger(34138) == 34139 ? 1 : 0);
        }
    }

    private GlThings() {}

    /** OpenGL's buffer with the corners of all models. */
    static int meshes() {
        ContextCapabilities now = GLContext.getCapabilities();
        if (context != now) {
            context = now;
            plain = shine = null;
            meshes = GL15.glGenBuffers();
            stream = GL15.glGenBuffers();
            revision = -1;
        }
        if (revision != things.revision()) {
            revision = things.revision();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, meshes);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, things.meshes(), GL15.GL_STATIC_DRAW);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        }
        return meshes;
    }

    static void draw() {
        if (things.count() == 0) return;
        meshes();
        if (plain == null) plain = new Program(ThingShader.VERTEX);
        TextureManager textures = Minecraft.getMinecraft().getTextureManager();
        textures.bindTexture(TextureMap.locationBlocksTexture);
        ITextureObject blocks = textures.getTexture(TextureMap.locationBlocksTexture);
        blocks.setBlurMipmap(false, false);
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.depthFunc(515);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableCull();
        try {
            plain.use();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, meshes);
            for (int i = 0; i < ThingShader.ATTRIBUTES.length; i++) GL20.glEnableVertexAttribArray(i);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, Things.CORNER, 0);
            GL20.glVertexAttribPointer(1, 4, GL11.GL_UNSIGNED_BYTE, true, Things.CORNER, 12);
            GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, Things.CORNER, 16);
            GL20.glVertexAttribPointer(3, 3, GL11.GL_BYTE, true, Things.CORNER, 24);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, stream);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, things.records(), GL15.GL_STREAM_DRAW);
            for (int i = ThingShader.STILL; i < ThingShader.ATTRIBUTES.length; i++) GlBoxes.step(i, 1);
            models(0);
            int ways = 0;
            for (int model = 0; model < things.models(); model++) if (things.many(model) > 0) ways |= things.ways(model);
            if (ways != 0) shine(textures, ways);
        } finally {
            for (int i = 0; i < ThingShader.ATTRIBUTES.length; i++) {
                GL20.glDisableVertexAttribArray(i);
                if (i >= ThingShader.STILL) GlBoxes.step(i, 0);
            }
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL20.glUseProgram(0);
            GlStateManager.depthFunc(515);
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            textures.bindTexture(TextureMap.locationBlocksTexture);
            blocks.restoreLastBlurMipmap();
        }
    }

    private static void models(int way) {
        for (int model = 0, from = 0; model < things.models(); model++) {
            int many = things.many(model), color = things.shine(model);
            if (many == 0) continue;
            if (way == 0 || (things.ways(model) & way) != 0) {
                if (way != 0) GL20.glUniform4f(shine.tint, (color & 255) / 255F, (color >> 8 & 255) / 255F, (color >> 16 & 255) / 255F, (color >>> 24) / 255F);
                for (int i = 0; i < 3; i++) GL20.glVertexAttribPointer(4 + i, 4, GL11.GL_FLOAT, false, Things.STRIDE, from + i * 16);
                GL20.glVertexAttribPointer(7, 4, GL11.GL_UNSIGNED_BYTE, false, Things.STRIDE, from + 48);
                GlBoxes.many(GL11.GL_QUADS, things.first(model), things.corners(model), many);
            }
            from += many * Things.STRIDE;
        }
    }

    /**
     * Moving pictures over what shines. The game lays two (RenderItem.renderEffect), Lunar only the second and the other way round. {@link Bodies} looks which one it is:
     * a bit for each picture and direction.
     */
    private static void shine(TextureManager textures, int ways) {
        if (shine == null) shine = new Program(ThingShader.SHINE_VERTEX);
        shine.use();
        textures.bindTexture(Game.SHINE);
        GlStateManager.depthFunc(514);
        GlStateManager.depthMask(false);
        GlStateManager.blendFunc(768, 1);
        for (int i = 0; i < WAYS; i++) {
            if ((ways & 1 << i) == 0) continue;
            double turn = Math.toRadians(turn(i));
            GL20.glUniform3f(shine.way, (float) Math.cos(turn), (float) Math.sin(turn), way(i));
            models(1 << i);
        }
    }

    static final int WAYS = 4;
    static int turn(int way) { return way < 2 ? -50 : 10; }
    static float way(int way) {
        int round = way < 2 ? 3000 : 4873;
        float at = (float) (Minecraft.getSystemTime() % round) / round / 8;
        return (way & 1) == 0 ? at : -at;
    }
}
