package com.atw.renderboost.frame;

import com.atw.renderboost.ground.OptiFine;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.client.shader.Shader;
import net.minecraft.client.shader.ShaderGroup;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

/**
 * Motion blur in one pass instead of three. The game mixes this picture with the last one into a spare picture, copies that for the next frame, and copies it back
 * into its own framebuffer. Here the same shader writes both at once, and then the textures change places. The calculation is the game's own, so the picture is too.
 */
public final class MotionBlur {
    /** Tests and measurements switch it while the game runs. */
    public static volatile boolean on = !"false".equals(System.getProperty("atw.frame.blur"));
    /** For tests: frames drawn this way since the start. */
    public static long frames;
    private static final int TARGET = OpenGlHelper.GL_FRAMEBUFFER;

    private static ShaderGroup known;
    private static Shader mix;
    private static Framebuffer main, spare, last;
    /** The fourth texture. It and the game's own three take turns. */
    private static int extra, extraFrom, both, width, height;
    private static boolean told, fresh;

    private MotionBlur() {}

    /** The last group that was looked at, for a test that draws it both ways. */
    public static ShaderGroup group() { return mix == null ? null : known; }

    /** True when it is done. False before anything has changed: the game does it. */
    public static boolean draw(ShaderGroup group, float ticks) {
        if (!on || OptiFine.shaders()) return false;
        try {
            // Its colors stand in the shaders only after the game has drawn it once.
            if (group != known) { forget(known); known = group; fresh = true; return false; }
            if (fresh) { fresh = false; look(group); }
            if (mix == null || !ready()) return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError other) {
            stop("Motion blur stays as it is: " + other);
            return false;
        }
        int own = spare.framebufferObject;
        attach(both, 0, spare.framebufferTexture);
        attach(both, 1, extra);
        spare.framebufferObject = both;
        try { mix.loadShader(ticks); } finally { spare.framebufferObject = own; }
        // The new picture is the last one of the next frame, and what is on the screen. The two old ones are free.
        int newLast = spare.framebufferTexture, newMain = extra;
        extra = main.framebufferTexture;
        give(spare, last.framebufferTexture);
        give(last, newLast);
        give(main, newMain);
        // As the game's own two copies leave it.
        // The texture unit above all: the game takes its matrix back right after this, and each unit has a stack of its own.
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        OpenGlHelper.glBindFramebuffer(TARGET, main.framebufferObject);
        frames++;
        if (!told) { told = true; System.out.println("[ATW Render Boost] Motion blur in one pass"); }
        return true;
    }

    /** The game deletes the group. Its textures are its own whichever framebuffer holds them now. */
    public static void forget(ShaderGroup group) {
        if (group != known) return;
        free();
        known = null;
        mix = null;
        main = spare = last = null;
    }

    private static void give(Framebuffer to, int texture) {
        to.framebufferTexture = texture;
        attach(to.framebufferObject, 0, texture);
    }

    private static void attach(int framebuffer, int place, int texture) {
        OpenGlHelper.glBindFramebuffer(TARGET, framebuffer);
        OpenGlHelper.glFramebufferTexture2D(TARGET, OpenGlHelper.GL_COLOR_ATTACHMENT0 + place, GL11.GL_TEXTURE_2D, texture, 0);
    }

    private static Object read(Object of, Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    /** Only this chain: mix with one other picture, copy to that one, copy back. */
    private static void look(ShaderGroup group) throws ReflectiveOperationException {
        List<?> all = (List<?>) read(group, ShaderGroup.class, "listShaders");
        if (all.size() != 3 || read(group, ShaderGroup.class, "mainFramebuffer") != Minecraft.getMinecraft().getFramebuffer()) return;
        Shader first = (Shader) all.get(0), keep = (Shader) all.get(1), back = (Shader) all.get(2);
        List<?> others = (List<?>) read(first, Shader.class, "listAuxFramebuffers");
        Framebuffer screen = Minecraft.getMinecraft().getFramebuffer(), middle = first.framebufferOut;
        if (others.size() != 1 || !(others.get(0) instanceof Framebuffer) || first.framebufferIn != screen || middle == screen) return;
        Framebuffer before = (Framebuffer) others.get(0);
        if (before == screen || before == middle || keep.framebufferIn != middle || keep.framebufferOut != before || back.framebufferIn != middle || back.framebufferOut != screen
                || !copies(keep) || !copies(back)) return;
        if (!twoOutputs(program(first))) { System.out.println("[ATW Render Boost] Motion blur stays as it is: its shader takes no second output"); return; }
        main = screen;
        spare = middle;
        last = before;
        mix = first;
    }

    private static Object manager(Shader shader) throws ReflectiveOperationException { return read(shader, Shader.class, "manager"); }

    private static int program(Shader shader) throws ReflectiveOperationException { Object manager = manager(shader); return (Integer) read(manager, manager.getClass(), "program"); }

    private static boolean copies(Shader shader) throws ReflectiveOperationException {
        Object manager = manager(shader);
        if (!"blit".equals(read(manager, manager.getClass(), "programFilename"))) return false;
        // Colored copies are no copies.
        int program = program(shader), at = GL20.glGetUniformLocation(program, "ColorModulate");
        if (at < 0) return false;
        java.nio.FloatBuffer color = BufferUtils.createFloatBuffer(16);
        GL20.glGetUniform(program, at, color);
        for (int i = 0; i < 4; i++) if (color.get(i) != 1) return false;
        return true;
    }

    /** The same fragment shader, which also writes its color to a second picture. Null when it is not one we can wrap. */
    static String wrap(String source) {
        int line = source.indexOf('\n');
        if (!source.startsWith("#version 1") || line < 0 || source.contains("gl_FragData") || !source.contains("gl_FragColor") || !source.contains("void main")) return null;
        return source.substring(0, line + 1) + "vec4 atwColor;\n#define gl_FragColor atwColor\n#define main atwMain\n" + source.substring(line + 1)
                + "\n#undef main\n#undef gl_FragColor\nvoid main() { atwMain(); gl_FragData[0] = atwColor; gl_FragData[1] = atwColor; }\n";
    }

    /** Links the game's program again with the wrapped shader. Everything the game remembers of it has to stay true, or it gets its own shader back. */
    private static boolean twoOutputs(int program) {
        if (GL11.glGetInteger(GL20.GL_MAX_DRAW_BUFFERS) < 2) return false;
        IntBuffer count = BufferUtils.createIntBuffer(16), shaders = BufferUtils.createIntBuffer(16);
        GL20.glGetAttachedShaders(program, count, shaders);
        int theirs = 0;
        for (int i = 0; i < count.get(0); i++) if (GL20.glGetShaderi(shaders.get(i), GL20.GL_SHADER_TYPE) == GL20.GL_FRAGMENT_SHADER) theirs = shaders.get(i);
        if (theirs == 0) return false;
        String source = GL20.glGetShaderSource(theirs, GL20.glGetShaderi(theirs, GL20.GL_SHADER_SOURCE_LENGTH) + 1);
        if (source.contains("atwMain")) return true;
        String more = wrap(source);
        if (more == null) return false;
        int ours = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        GL20.glShaderSource(ours, more);
        GL20.glCompileShader(ours);
        if (GL20.glGetShaderi(ours, GL20.GL_COMPILE_STATUS) == 0) { GL20.glDeleteShader(ours); return false; }
        String before = places(program);
        GL20.glDetachShader(program, theirs);
        GL20.glAttachShader(program, ours);
        GL20.glLinkProgram(program);
        boolean same = GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != 0 && before.equals(places(program));
        if (!same) {
            GL20.glDetachShader(program, ours);
            GL20.glAttachShader(program, theirs);
            GL20.glLinkProgram(program);
        }
        // Goes with the program.
        GL20.glDeleteShader(ours);
        return same;
    }

    /** Names and places of all inputs, which the game asked for once. */
    private static String places(int program) {
        StringBuilder all = new StringBuilder();
        java.util.TreeSet<String> names = new java.util.TreeSet<String>();
        for (int i = GL20.glGetProgrami(program, GL20.GL_ACTIVE_UNIFORMS) - 1; i >= 0; i--) names.add(GL20.glGetActiveUniform(program, i, 256));
        for (String name : names) all.append(name).append('=').append(GL20.glGetUniformLocation(program, name)).append(' ');
        names.clear();
        for (int i = GL20.glGetProgrami(program, GL20.GL_ACTIVE_ATTRIBUTES) - 1; i >= 0; i--) names.add(GL20.glGetActiveAttrib(program, i, 256));
        for (String name : names) all.append(name).append('=').append(GL20.glGetAttribLocation(program, name)).append(' ');
        return all.toString();
    }

    private static boolean ready() {
        if (main.framebufferObject < 0 || main.framebufferTexture <= 0 || spare.framebufferTexture <= 0 || last.framebufferTexture <= 0) return false;
        int wide = main.framebufferTextureWidth, high = main.framebufferTextureHeight;
        for (Framebuffer one : new Framebuffer[]{spare, last}) if (one.framebufferTextureWidth != wide || one.framebufferTextureHeight != high) return false;
        // Another size, or a framebuffer the game made anew.
        if (extra != 0 && wide == width && high == height && extraFrom == main.framebufferObject) return true;
        free();
        extra = GL11.glGenTextures();
        both = OpenGlHelper.glGenFramebuffers();
        GlStateManager.bindTexture(main.framebufferTexture);
        int[] ways = {GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_TEXTURE_WRAP_S, GL11.GL_TEXTURE_WRAP_T}, values = new int[4];
        for (int i = 0; i < 4; i++) values[i] = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, ways[i]);
        int format = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        GlStateManager.bindTexture(extra);
        for (int i = 0; i < 4; i++) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, ways[i], values[i]);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, wide, high, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GlStateManager.bindTexture(0);
        attach(both, 0, spare.framebufferTexture);
        attach(both, 1, extra);
        IntBuffer two = BufferUtils.createIntBuffer(2);
        two.put(OpenGlHelper.GL_COLOR_ATTACHMENT0).put(OpenGlHelper.GL_COLOR_ATTACHMENT0 + 1).flip();
        GL20.glDrawBuffers(two);
        boolean fine = OpenGlHelper.glCheckFramebufferStatus(TARGET) == OpenGlHelper.GL_FRAMEBUFFER_COMPLETE;
        OpenGlHelper.glBindFramebuffer(TARGET, main.framebufferObject);
        width = wide;
        height = high;
        extraFrom = main.framebufferObject;
        if (!fine) stop("Motion blur stays as it is: no framebuffer with two pictures");
        return fine;
    }

    private static void stop(String why) {
        System.out.println("[ATW Render Boost] " + why);
        free();
        mix = null;
    }

    private static void free() {
        if (extra != 0) GL11.glDeleteTextures(extra);
        if (both != 0) OpenGlHelper.glDeleteFramebuffers(both);
        extra = both = 0;
    }
}
