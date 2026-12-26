package com.atw.optimalzone.render;

import java.lang.reflect.Field;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

/**
 * With OptiFine's shaders on, our marks in the world wait until the pack has finished its picture. During the world a pack
 * draws into framebuffers of its own, with its own programs and once more for shadows; anything of ours in there comes out
 * dark or spoils the frame. Afterwards the marks are drawn into Minecraft's framebuffer, against the world's depth as the
 * pack left it, by the same code as always. Without shaders nothing here runs but one question.
 */
public final class AfterShaders {
    private static final List<Runnable> WAITING = new ArrayList<>(), BEHIND = new ArrayList<>();
    /** The pack's depth before people were drawn and after. Of this frame only while {@code peopled}. */
    private static final int[] AROUND = new int[2];
    private static int wide, high;
    private static boolean peopled;
    private static final FloatBuffer VIEW = BufferUtils.createFloatBuffer(16), LENS = BufferUtils.createFloatBuffer(16);
    private static Field loaded, shadow, depths, width, height;
    private static boolean looked, reached;
    private static int program = -1, people;

    private static Runnable first = () -> {};

    private AfterShaders() {}

    /** What is drawn into pictures of its own right before the world, when the game's framebuffer is empty and nothing has to be kept for it. */
    public static void first(Runnable work) { first = work; }

    public static void before() { first.run(); }

    public static boolean active() {
        if (!looked) {
            looked = true;
            try {
                Class<?> shaders = Class.forName("net.optifine.shaders.Shaders");
                loaded = shaders.getField("shaderPackLoaded");
                shadow = shaders.getField("isShadowPass");
                depths = shaders.getDeclaredField("dfbDepthTextures");
                depths.setAccessible(true);
                width = shaders.getField("renderWidth");
                height = shaders.getField("renderHeight");
            } catch (ReflectiveOperationException | LinkageError none) {
                loaded = null;
            }
        }
        try {
            return loaded != null && loaded.getBoolean(null);
        } catch (IllegalAccessException closed) {
            return false;
        }
    }

    /** True while OptiFine draws everybody into a pack's shadow map. */
    public static boolean shadowMap() { return active() && shadows(); }

    /** Whether what is put off gets its turn: the place after the world was reached before. */
    public static boolean reached() { return reached; }

    /** The own hand is in the picture by then. OptiFine presses its depth into the middle, 0.44 to 0.56, and the world begins behind 0.75. */
    public static final double BEHIND_HAND = 0.65;

    private static boolean shadows() {
        try {
            return shadow.getBoolean(null);
        } catch (IllegalAccessException closed) {
            return true;
        }
    }

    /** The same listener, put off while shaders are on. */
    public static <E> Consumer<E> later(Consumer<E> work) {
        return event -> {
            if (active()) add(() -> work.accept(event));
            else work.accept(event);
        };
    }

    public static void add(Runnable work) { wait(work, WAITING); }

    /** What shows somebody behind walls. It comes first, and never over people: whoever stands behind another player is hidden, as without a pack. */
    public static void behind(Runnable work) { wait(work, BEHIND); }

    private static void wait(Runnable work, List<Runnable> where) {
        if (shadows()) return;
        if (WAITING.isEmpty() && BEHIND.isEmpty()) {
            VIEW.clear();
            GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, VIEW);
            LENS.clear();
            GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, LENS);
        }
        where.add(work);
    }

    /** While a pack's own buffers are bound: people are about to be drawn, or are drawn. */
    public static void people(boolean drawn) {
        if (!drawn) peopled = false;
        try {
            int w = width.getInt(null), h = height.getInt(null);
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
            if (AROUND[0] == 0 || w != wide || h != high) for (int i = 0; i < 2; i++) {
                if (AROUND[i] == 0) AROUND[i] = GL11.glGenTextures();
                GlStateManager.bindTexture(AROUND[i]);
                // As OptiFine makes the one they are copied from.
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, w, h, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (FloatBuffer) null);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            }
            wide = w;
            high = h;
            GlStateManager.bindTexture(AROUND[drawn ? 1 : 0]);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
            GlStateManager.bindTexture(0);
            peopled = drawn;
        } catch (IllegalAccessException closed) { peopled = false; }
    }

    /** Right after the world was drawn, from AfterShadersHook. */
    public static void draw() {
        reached = true;
        boolean hollow = peopled;
        peopled = false;
        if (WAITING.isEmpty() && BEHIND.isEmpty()) return;
        List<Runnable> all = new ArrayList<>(WAITING), first = new ArrayList<>(BEHIND);
        WAITING.clear();
        BEHIND.clear();
        if (!active()) return;
        Minecraft.getMinecraft().getFramebuffer().bindFramebuffer(true);
        GL20.glUseProgram(0);
        // First, because it may give the framebuffer another depth buffer.
        OccludedPlayerRenderer.prepareStencilBuffer();
        hollow &= !first.isEmpty();
        fillDepth(hollow);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GL11.glLoadMatrix(LENS);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GL11.glLoadMatrix(VIEW);
        GlStateManager.disableFog();
        GlStateManager.disableLighting();
        GlStateManager.disableBlend();
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        try {
            if (!first.isEmpty()) {
                for (Runnable work : first) work.run();
                if (hollow) {
                    fillDepth(false);
                    GlStateManager.depthFunc(GL11.GL_LEQUAL);
                    GlStateManager.enableTexture2D();
                }
            }
            for (Runnable work : all) work.run();
        } finally {
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
            GlStateManager.enableTexture2D();
            GlStateManager.disableLighting();
            GlStateManager.disableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.depthMask(true);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    /** Everything drawn next covers the same pixels, but at this share of its distance from the eye. */
    static void nearer(double share) {
        GL11.glLoadIdentity();
        GL11.glScaled(share, share, share);
        GL11.glMultMatrix(VIEW);
    }

    /**
     * Copies the world's depth out of the pack's texture, which can have another size and format, pixel by pixel. Hollow: whatever is a person in the picture
     * is as far away as can be, so that nothing can be behind it.
     */
    private static void fillDepth(boolean hollow) {
        int texture;
        try {
            texture = ((IntBuffer) depths.get(null)).get(0);
        } catch (IllegalAccessException | RuntimeException closed) {
            texture = 0;
        }
        if (program == -1) program = make();
        if (texture == 0 || program == 0) {
            GlStateManager.clearDepth(1);
            GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
            return;
        }
        GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(texture);
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_ALWAYS);
        GlStateManager.depthMask(true);
        GlStateManager.colorMask(false, false, false, false);
        GlStateManager.disableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.disableCull();
        GL20.glUseProgram(program);
        GL20.glUniform1f(people, hollow ? 1 : 0);
        if (hollow) for (int i = 0; i < 2; i++) {
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE1 + i);
            GlStateManager.bindTexture(AROUND[i]);
        }
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(-1, -1);
        GL11.glVertex2f(1, -1);
        GL11.glVertex2f(1, 1);
        GL11.glVertex2f(-1, 1);
        GL11.glEnd();
        GL20.glUseProgram(0);
        if (hollow) for (int i = 1; i >= 0; i--) {
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE1 + i);
            GlStateManager.bindTexture(0);
        }
        GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.enableAlpha();
        GlStateManager.enableCull();
        GlStateManager.bindTexture(0);
    }

    private static int make() {
        int vertex = shader(GL20.GL_VERTEX_SHADER, "#version 120\nvarying vec2 at;\nvoid main() { at = gl_Vertex.xy * 0.5 + 0.5; gl_Position = vec4(gl_Vertex.xy, 0.0, 1.0); }\n");
        int fragment = shader(GL20.GL_FRAGMENT_SHADER, "#version 120\nuniform sampler2D depth, without, with;\nuniform float people;\nvarying vec2 at;\nvoid main() { gl_FragColor = vec4(0.0); gl_FragDepth = people > 0.5 && texture2D(with, at).r < texture2D(without, at).r ? 1.0 : texture2D(depth, at).r; }\n");
        if (vertex == 0 || fragment == 0) return 0;
        int made = GL20.glCreateProgram();
        GL20.glAttachShader(made, vertex);
        GL20.glAttachShader(made, fragment);
        GL20.glLinkProgram(made);
        if (GL20.glGetProgrami(made, GL20.GL_LINK_STATUS) == 0) {
            System.out.println("[ATW Overlay] Depth copy did not link: " + GL20.glGetProgramInfoLog(made, 500));
            return 0;
        }
        people = GL20.glGetUniformLocation(made, "people");
        GL20.glUseProgram(made);
        String[] names = {"depth", "without", "with"};
        for (int i = 0; i < 3; i++) GL20.glUniform1i(GL20.glGetUniformLocation(made, names[i]), i);
        GL20.glUseProgram(0);
        return made;
    }

    private static int shader(int kind, String text) {
        int shader = GL20.glCreateShader(kind);
        GL20.glShaderSource(shader, text);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) != 0) return shader;
        System.out.println("[ATW Overlay] Depth copy did not compile: " + GL20.glGetShaderInfoLog(shader, 500));
        return 0;
    }
}
