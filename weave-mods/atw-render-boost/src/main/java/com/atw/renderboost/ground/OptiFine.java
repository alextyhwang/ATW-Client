package com.atw.renderboost.ground;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL14;

/** What only OptiFine knows. Without an answer each says what costs speed, not picture. */
final class OptiFine {
    private static final MethodHandle SHADERS = find("net.optifine.Config", "isShaders"), DRAW = multi();

    private OptiFine() {}

    private static MethodHandle find(String type, String name, Class<?>... takes) {
        try { return MethodHandles.publicLookup().findStatic(Class.forName(type), name, MethodType.methodType(boolean.class, takes)); }
        catch (ReflectiveOperationException | LinkageError other) { return null; }
    }

    /** Whether a shader pack is on. */
    static boolean shaders() {
        if (SHADERS == null) return true;
        try { return (boolean) SHADERS.invokeExact(); } catch (Throwable error) { return true; }
    }

    /** OptiFine's own call: shader packs may want the ground drawn several times. */
    static void draw(int how, IntBuffer first, IntBuffer count) {
        if (DRAW != null) try { DRAW.invokeExact(how, first, count); return; }
        catch (RuntimeException | Error error) { throw error; } catch (Throwable error) { throw new IllegalStateException(error); }
        GL14.glMultiDrawArrays(how, first, count);
    }

    private static MethodHandle multi() {
        try { return MethodHandles.publicLookup().findStatic(GlStateManager.class, "glMultiDrawArrays", MethodType.methodType(void.class, int.class, IntBuffer.class, IntBuffer.class)); }
        catch (ReflectiveOperationException | LinkageError other) { return null; }
    }

}
