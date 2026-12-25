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
    private static int program, round, fog, meshes, stream, revision;

    private GlThings() {}

    static void draw() {
        if (things.count() == 0) return;
        ContextCapabilities now = GLContext.getCapabilities();
        if (context != now) {
            context = now;
            program = Game.program(ThingShader.VERTEX, ThingShader.FRAGMENT, ThingShader.ATTRIBUTES);
            round = GL20.glGetUniformLocation(program, "round");
            fog = GL20.glGetUniformLocation(program, "fog");
            GL20.glUseProgram(program);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "blocks"), 0);
            GL20.glUniform1i(GL20.glGetUniformLocation(program, "lightmap"), 1);
            GL20.glUseProgram(0);
            meshes = GL15.glGenBuffers();
            stream = GL15.glGenBuffers();
            revision = -1;
        }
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
            GL20.glUseProgram(program);
            int mode = GL11.glIsEnabled(GL11.GL_FOG) ? GL11.glGetInteger(GL11.GL_FOG_MODE) : 0;
            GL20.glUniform1i(fog, mode);
            GL20.glUniform1f(round, mode != 0 && context.GL_NV_fog_distance && GL11.glGetInteger(34138) == 34139 ? 1 : 0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, meshes);
            if (revision != things.revision()) {
                revision = things.revision();
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, things.meshes(), GL15.GL_STATIC_DRAW);
            }
            for (int i = 0; i < ThingShader.ATTRIBUTES.length; i++) GL20.glEnableVertexAttribArray(i);
            GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, Things.CORNER, 0);
            GL20.glVertexAttribPointer(1, 4, GL11.GL_UNSIGNED_BYTE, true, Things.CORNER, 12);
            GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, Things.CORNER, 16);
            GL20.glVertexAttribPointer(3, 3, GL11.GL_BYTE, true, Things.CORNER, 24);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, stream);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, things.records(), GL15.GL_STREAM_DRAW);
            for (int i = ThingShader.STILL; i < ThingShader.ATTRIBUTES.length; i++) GlBoxes.step(i, 1);
            for (int model = 0, from = 0; model < things.models(); model++) {
                int many = things.many(model);
                if (many == 0) continue;
                for (int i = 0; i < 3; i++) GL20.glVertexAttribPointer(4 + i, 4, GL11.GL_FLOAT, false, Things.STRIDE, from + i * 16);
                GL20.glVertexAttribPointer(7, 4, GL11.GL_UNSIGNED_BYTE, false, Things.STRIDE, from + 48);
                GlBoxes.many(GL11.GL_QUADS, things.first(model), things.corners(model), many);
                from += many * Things.STRIDE;
            }
        } finally {
            for (int i = 0; i < ThingShader.ATTRIBUTES.length; i++) {
                GL20.glDisableVertexAttribArray(i);
                if (i >= ThingShader.STILL) GlBoxes.step(i, 0);
            }
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL20.glUseProgram(0);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            textures.bindTexture(TextureMap.locationBlocksTexture);
            blocks.restoreLastBlurMipmap();
        }
    }
}
