package com.atw.optimalzone.crowd;

import com.atw.fast.crowd.LabelBank;
import com.atw.fast.crowd.Quads;
import com.atw.fast.crowd.LabelShader;
import net.minecraft.client.Minecraft;
import com.atw.optimalzone.render.AfterShaders;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;

/** Sends the names' buffers to OpenGL and draws them: faint through everything with their plates, then solid with depth. */
final class Labels {
    private static final int FOG_DISTANCE = 34138, RADIAL = 34139;

    private static final class Copy { int buffer, generation = -1; }

    private static final Map<Integer, Copy> COPIES = new HashMap<>();
    private static ContextCapabilities context;
    private static boolean able, late;
    private static int program, room, places, right, down, first, faint, round, fog;
    private static FloatBuffer numbers;

    private Labels() {}

    static boolean possible() {
        ContextCapabilities now = GLContext.getCapabilities();
        if (context != now) {
            context = now;
            program = 0;
            COPIES.clear();
            // The light comes from a texture and the places from an array, both in the vertex shader.
            able = now.OpenGL20 && GL11.glGetInteger(GL20.GL_MAX_VERTEX_TEXTURE_IMAGE_UNITS) > 0 && room() >= 64;
        }
        // With a shader pack its program is on now, but the names wait until it has finished.
        return able && (Game.shaders() ? AfterShaders.reached() : GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == 0);
    }

    /** After a shader pack has finished its picture: with its depth, and with the light the game would have bound. */
    static void after(float[] at, int labels) {
        int before = light(Game.lightmap());
        late = true;
        try { draw(at, labels); }
        finally { late = false; light(before); }
    }

    /** Binds the light of each level where our shaders look for it. Returns what was there. */
    static int light(int texture) {
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        int before = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager.bindTexture(texture);
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        return before;
    }

    static void draw(float[] at, int labels) {
        turn();
        if (!late && Direct.names(at, labels, side, low)) return;
        if (program == 0) compile();
        GL20.glUseProgram(program);
        int mode = GL11.glIsEnabled(GL11.GL_FOG) ? GL11.glGetInteger(GL11.GL_FOG_MODE) : 0;
        GL20.glUniform1i(fog, mode);
        GL20.glUniform1f(round, mode != 0 && context.GL_NV_fog_distance && GL11.glGetInteger(FOG_DISTANCE) == RADIAL ? 1 : 0);
        GL20.glUniform3f(right, side[0], side[1], side[2]);
        GL20.glUniform3f(down, low[0], low[1], low[2]);
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        try {
            for (int page : Names.PAGES) send(page);
            for (int from = 0; from < labels; from += room) {
                int many = Math.min(room, labels - from);
                numbers.clear();
                numbers.put(at, from * 4, many * 4).flip();
                GL20.glUniform4(places, numbers);
                GL20.glUniform1f(first, from);
                // Through everything, but not over the own hand.
                if (late) GL11.glDepthRange(AfterShaders.BEHIND_HAND, AfterShaders.BEHIND_HAND);
                else GlStateManager.disableDepth();
                GlStateManager.depthMask(false);
                GL20.glUniform1f(faint, 1);
                pages(false);
                if (late) GL11.glDepthRange(0, 1);
                GlStateManager.enableDepth();
                GlStateManager.depthMask(true);
                GL20.glUniform1f(faint, 0);
                pages(true);
            }
        } finally {
            for (int i = 0; i < 4; i++) GL20.glDisableVertexAttribArray(i);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL20.glUseProgram(0);
            if (late) GL11.glDepthRange(0, 1);
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
        }
    }

    private static final float[] side = new float[3], low = new float[3];

    /** To the eye: translate, turn by -viewY and viewX, scale by -s -s s, as the game does it for each label. */
    private static void turn() {
        RenderManager view = Minecraft.getMinecraft().getRenderManager();
        double a = Math.toRadians(-view.playerViewY), b = Math.toRadians(view.playerViewX), s = 0.02666667F;
        side[0] = (float) (-s * Math.cos(a));
        side[2] = (float) (s * Math.sin(a));
        low[0] = (float) (-s * Math.sin(b) * Math.sin(a));
        low[1] = (float) (-s * Math.cos(b));
        low[2] = (float) (-s * Math.sin(b) * Math.cos(a));
    }

    private static void pages(boolean solid) {
        for (int page : Names.PAGES) {
            int quads = Names.bank(page).quads();
            // Plates only show in the pass through walls.
            if (quads == 0 || solid && page == Quads.PLATES) continue;
            ResourceLocation letters = Game.letters(page);
            Minecraft.getMinecraft().getTextureManager().bindTexture(letters);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, COPIES.get(page).buffer);
            for (int i = 0; i < 4; i++) GL20.glEnableVertexAttribArray(i);
            GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, LabelBank.STRIDE, 0L);
            GL20.glVertexAttribPointer(1, 2, GL11.GL_FLOAT, false, LabelBank.STRIDE, 8L);
            GL20.glVertexAttribPointer(2, 4, GL11.GL_UNSIGNED_BYTE, true, LabelBank.STRIDE, 16L);
            GL20.glVertexAttribPointer(3, 2, GL11.GL_UNSIGNED_SHORT, false, LabelBank.STRIDE, 20L);
            GL11.glDrawArrays(GL11.GL_QUADS, 0, quads * 4);
        }
    }

    /** OpenGL's buffer with everything that stands on this page. */
    static int buffer(int page) {
        send(page);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return COPIES.get(page).buffer;
    }

    private static void send(int page) {
        LabelBank bank = Names.bank(page);
        Copy copy = COPIES.computeIfAbsent(page, none -> new Copy());
        ByteBuffer part = bank.changed();
        if (part == null && copy.generation == bank.generation()) return;
        if (copy.buffer == 0) copy.buffer = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, copy.buffer);
        if (copy.generation != bank.generation()) {
            copy.generation = bank.generation();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, bank.capacity(), GL15.GL_DYNAMIC_DRAW);
        }
        if (part != null) GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, part.position(), part);
    }

    /** How many places fit. Two uniforms of the shader and the fixed pipeline's own need room too. */
    private static int room() { return Math.min(1000, GL11.glGetInteger(GL20.GL_MAX_VERTEX_UNIFORM_COMPONENTS) / 4 - 56); }

    private static void compile() {
        room = room();
        numbers = BufferUtils.createFloatBuffer(room * 4);
        program = Game.program(LabelShader.vertex(room), LabelShader.FRAGMENT, LabelShader.ATTRIBUTES);
        places = GL20.glGetUniformLocation(program, "places[0]");
        right = GL20.glGetUniformLocation(program, "right");
        down = GL20.glGetUniformLocation(program, "down");
        first = GL20.glGetUniformLocation(program, "first");
        faint = GL20.glGetUniformLocation(program, "faint");
        round = GL20.glGetUniformLocation(program, "round");
        fog = GL20.glGetUniformLocation(program, "fog");
        GL20.glUseProgram(program);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "letters"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "lightmap"), 1);
        GL20.glUseProgram(0);
    }
}
