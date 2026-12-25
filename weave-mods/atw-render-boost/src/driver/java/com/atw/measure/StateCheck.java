package com.atw.measure;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

/**
 * Is OpenGL's state what the game believes it is? GlStateManager keeps a record and leaves out calls that seem needless, so a pass of ours that changes something behind
 * its back shows up somewhere else, or never in a picture. At each of Minecraft's own sections the two are compared, and at the end of a frame the matrix stacks and
 * OpenGL's errors. Each fault is told once with the section in which it began.
 */
public final class StateCheck {
    private static volatile boolean on;
    /** Switches as {capability, the game's record of it}, found by their shape, as names differ from build to build. */
    private static final List<Object[]> SWITCHES = new ArrayList<Object[]>();
    private static final Map<String, int[]> FAULTS = new LinkedHashMap<String, int[]>();
    private static final Map<String, Boolean> NOW = new LinkedHashMap<String, Boolean>();
    private static final ByteBuffer MASK = BufferUtils.createByteBuffer(16);
    private static final int[] STACKS = {-1, -1, -1, -1};
    private static final int[] PLACES = {GL11.GL_MODELVIEW_STACK_DEPTH, GL11.GL_PROJECTION_STACK_DEPTH, GL11.GL_TEXTURE_STACK_DEPTH, GL11.GL_TEXTURE_STACK_DEPTH};
    private static final String[] CALLED = {"model view", "projection", "texture 0", "texture 1"};
    private static String last = "frame begins";
    private static int frames, checks;
    private static Thread game;

    /** Changes four things behind the game's back once, to see that they are found. */
    static volatile boolean spoil;

    private StateCheck() {}

    static void begin() throws ReflectiveOperationException {
        SWITCHES.clear(); FAULTS.clear(); NOW.clear();
        frames = checks = 0;
        java.util.Arrays.fill(STACKS, -1);
        for (Field field : GlStateManager.class.getDeclaredFields()) if (Modifier.isStatic(field.getModifiers())) { field.setAccessible(true); find(field.get(null), 0); }
        game = Thread.currentThread();
        on = true;
        if (SWITCHES.isEmpty()) Measure.say("ERROR state check: the game's record looks different");
    }

    static void end() {
        on = false;
        Measure.say("STATE CHECK frames=" + frames + " looks=" + checks + " switches=" + SWITCHES.size() + " faults=" + FAULTS.size());
        for (Map.Entry<String, int[]> one : FAULTS.entrySet()) Measure.say("FAULT " + one.getValue()[0] + "x " + one.getKey());
    }

    /** An int for OpenGL's name of the switch and a boolean for its state, and nothing else. */
    private static void find(Object of, int depth) throws IllegalAccessException {
        if (of == null || depth > 2) return;
        if (of.getClass().isArray()) { if (!of.getClass().getComponentType().isPrimitive()) for (int i = 0; i < Array.getLength(of); i++) if (depth == 0 && of.getClass().getName().contains("Boolean")) find(Array.get(of, i), 1); return; }
        if (!of.getClass().getName().contains("GlStateManager")) return;
        Field number = null, state = null;
        int others = 0;
        for (Field field : of.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            if (field.getType() == int.class && number == null) number = field;
            else if (field.getType() == boolean.class && state == null) state = field;
            else { others++; if (!field.getType().isPrimitive()) find(field.get(of), depth + 1); }
        }
        // The switch for textures belongs to a unit; it is looked at below.
        if (number != null && state != null && others == 0 && number.getInt(of) != GL11.GL_TEXTURE_2D && number.getInt(of) != 0) SWITCHES.add(new Object[]{number.getInt(of), of, state});
    }

    private static Object record(String name) throws ReflectiveOperationException {
        Field field = GlStateManager.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static int part(Object of, String name) throws ReflectiveOperationException {
        Field field = of.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getType() == boolean.class ? field.getBoolean(of) ? 1 : 0 : field.getInt(of);
    }

    private static void same(String what, int believed, int real, String where) {
        boolean wrong = believed != real;
        Boolean before = NOW.put(what, wrong);
        // Only where it begins: until it is right again it is the same fault.
        if (wrong && (before == null || !before)) fault(what + ": the game believes " + believed + ", OpenGL has " + real + ", since " + where);
    }

    private static void fault(String text) {
        int[] count = FAULTS.get(text);
        if (count != null) count[0]++; else if (FAULTS.size() < 60) FAULTS.put(text, new int[]{1});
    }

    /** Called when one of Minecraft's sections begins, on the game's thread. */
    static void section(String next) {
        if (!on || Thread.currentThread() != game) return;
        if (spoil && next.equals("entities")) {
            spoil = false;
            GL11.glDepthMask(!GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK));
            GL11.glBlendFunc(GL11.GL_ZERO, GL11.GL_ZERO);
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + 5);
            if (GL11.glIsEnabled(GL11.GL_ALPHA_TEST)) GL11.glDisable(GL11.GL_ALPHA_TEST); else GL11.glEnable(GL11.GL_ALPHA_TEST);
        }
        look("\"" + last + "\", seen at \"" + next + "\"");
        last = next;
    }

    private static void look(String where) {
        checks++;
        try {
            for (Object[] one : SWITCHES) same("switch 0x" + Integer.toHexString((Integer) one[0]), ((Field) one[2]).getBoolean(one[1]) ? 1 : 0, GL11.glIsEnabled((Integer) one[0]) ? 1 : 0, where);
            int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE) - GL13.GL_TEXTURE0, believed = part(GlStateManager.class, "activeTextureUnit", null);
            same("active texture unit", believed, unit, where);
            Object textures = record("textureState");
            if (unit == believed) same("texture of unit " + unit, part(Array.get(textures, unit), "textureName"), GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D), where);
            Object blend = record("blendState"), depth = record("depthState"), color = record("colorMaskState");
            same("blend source", part(blend, "srcFactor"), GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), where);
            same("blend target", part(blend, "dstFactor"), GL11.glGetInteger(GL14.GL_BLEND_DST_RGB), where);
            same("depth mask", part(depth, "maskEnabled"), GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK) ? 1 : 0, where);
            same("depth function", part(depth, "depthFunc"), GL11.glGetInteger(GL11.GL_DEPTH_FUNC), where);
            MASK.clear();
            GL11.glGetBoolean(GL11.GL_COLOR_WRITEMASK, MASK);
            String[] parts = {"red", "green", "blue", "alpha"};
            for (int i = 0; i < 4; i++) same("color mask " + parts[i], part(color, parts[i]), MASK.get(i) != 0 ? 1 : 0, where);
        } catch (ReflectiveOperationException | RuntimeException other) { fault("could not look: " + other); on = false; }
    }

    private static int part(Class<?> type, String name, Object of) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(of);
    }

    /** At the end of a frame. */
    static void swap() {
        if (!on) return;
        frames++;
        look("\"" + last + "\", seen at the end of the frame");
        last = "frame begins";
        for (int error = GL11.glGetError(), i = 0; error != 0 && i < 8; error = GL11.glGetError(), i++) fault("OpenGL error " + error);
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        for (int i = 0; i < 4; i++) {
            if (i >= 2) GL13.glActiveTexture(GL13.GL_TEXTURE0 + i - 2);
            int depth = GL11.glGetInteger(PLACES[i]);
            if (STACKS[i] >= 0 && depth > STACKS[i]) fault("matrix stack " + CALLED[i] + " grows in each frame");
            STACKS[i] = depth;
        }
        GL13.glActiveTexture(unit);
    }
}
