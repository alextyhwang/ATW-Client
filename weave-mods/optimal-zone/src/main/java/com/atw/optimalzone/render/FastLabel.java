package com.atw.optimalzone.render;

import com.atw.optimalzone.crowd.Names;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.WorldRenderer;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.WorldEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import java.util.Arrays;

public final class FastLabel {
    private FastLabel() {}

    // The serializer consumes only immutable component content and style. No textures,
    // dimensions, per-pass color, animation state or world objects are retained.
    private static final Object[] KEYS = new Object[512];
    private static final String[] TEXT = new String[KEYS.length];
    private static boolean checked, available, reported, incompatibleBuffer;

    public static boolean supports(Object font, Object component, Class<?> helper, Class<?> bridge,
                                   Class<?> matrix, String secondPass) {
        if (font == null || font.getClass() != FontRenderer.class || component == null
                || !component.getClass().getName().equals("net.kyori.adventure.text.TextComponentImpl")) return false;
        if (!checked) {
            checked = true;
            try {
                Class<?> type = Class.forName("net.kyori.adventure.text.Component", false, bridge.getClassLoader());
                var formatter = helper.getMethod("getTextContentForRendering", type);
                var second = bridge.getMethod(secondPass, matrix, String.class, float.class, float.class,
                        int.class, boolean.class);
                available = !helper.isInterface() && java.lang.reflect.Modifier.isStatic(formatter.getModifiers())
                        && formatter.getReturnType() == String.class
                        && bridge.getMethod("bridge$drawString", matrix, String.class, float.class, float.class,
                                int.class, boolean.class).getReturnType() == float.class
                        && second.isDefault() && second.getReturnType() == float.class;
                if (available) EventBus.subscribe(WorldEvent.Unload.class, event -> clear());
            } catch (ReflectiveOperationException | LinkageError ignored) {
                available = false;
            }
        }
        return available;
    }

    public static void clear() {
        Arrays.fill(KEYS, null);
        Arrays.fill(TEXT, null);
    }

    private static int index(Object key) {
        int hash = key.hashCode();
        return (hash ^ (hash >>> 16)) & (KEYS.length - 1);
    }

    public static String lookup(Object component) {
        int i = index(component);
        if (!component.equals(KEYS[i])) return null;
        if (!reported) {
            reported = true;
            System.out.println("[ATW Overlay] Reusing Lunar formatted label text");
        }
        return TEXT[i];
    }

    public static void save(Object component, String text) {
        int i = index(component);
        KEYS[i] = component;
        TEXT[i] = text;
    }

    public static boolean background(Object buffer, int halfWidth, int y, boolean badge, float opacity) {
        if (incompatibleBuffer || !(opacity >= 0 && opacity <= 1) || halfWidth < 0 || buffer == null
                || buffer.getClass() != WorldRenderer.class) return false;
        WorldRenderer world = (WorldRenderer) buffer;
        try {
            if (world.isDrawing || world.xOffset != 0 || world.yOffset != 0 || world.zOffset != 0) return false;
        } catch (IllegalAccessError | NoSuchFieldError e) {
            incompatibleBuffer = true;
            System.out.println("[ATW Overlay] Label buffer fields unavailable, retaining Lunar backgrounds");
            return false;
        }
        if (!GLContext.getCapabilities().OpenGL20 || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0) return false;
        float x = halfWidth + (badge ? 7 : 1);
        if (Names.writing()) { Names.plate(-x, y - 1, x, y + 8, opacity); return true; }
        // Match WorldRenderer.color's truncation to normalized unsigned bytes.
        GL11.glColor4ub((byte) 0, (byte) 0, (byte) 0, (byte) (int) (opacity * 255f));
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(-x, y - 1);
        GL11.glVertex2f(-x, y + 8);
        GL11.glVertex2f(x, y + 8);
        GL11.glVertex2f(x, y - 1);
        GL11.glEnd();
        // As in WorldVertexBufferUploader's COLOR cleanup, invalidate cached GL color.
        GlStateManager.resetColor();
        return true;
    }
}
