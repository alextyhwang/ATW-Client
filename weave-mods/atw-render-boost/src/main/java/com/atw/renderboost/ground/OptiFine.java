package com.atw.renderboost.ground;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.lwjgl.opengl.GL14;

/** What only OptiFine knows. Without an answer each says what costs speed, not picture. */
public final class OptiFine {
    private static final MethodHandle SHADERS = find("net.optifine.Config", "isShaders"), DRAW = multi(), TEXTURES = find("net.optifine.Config", "isMultiTexture"), SPRITE = sprite();

    private OptiFine() {}

    private static MethodHandle find(String type, String name, Class<?>... takes) {
        try { return MethodHandles.publicLookup().findStatic(Class.forName(type), name, MethodType.methodType(boolean.class, takes)); }
        catch (ReflectiveOperationException | LinkageError other) { return null; }
    }

    /** Whether a shader pack is on. */
    public static boolean shaders() {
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

    /** Whether each sprite has a texture of its own instead of one large one for all. */
    static boolean manyTextures() {
        if (TEXTURES == null) return true;
        try { return (boolean) TEXTURES.invokeExact(); } catch (Throwable error) { return true; }
    }

    /** Whether the picture on this side of a block moves. */
    static boolean moves(BakedQuad quad) {
        if (SPRITE == null) return true;
        try { TextureAtlasSprite sprite = (TextureAtlasSprite) SPRITE.invokeExact(quad); return sprite == null || sprite.getFrameCount() > 1; } catch (Throwable error) { return true; }
    }

    private static MethodHandle sprite() {
        try { return MethodHandles.publicLookup().findVirtual(BakedQuad.class, "getSprite", MethodType.methodType(TextureAtlasSprite.class)); }
        catch (ReflectiveOperationException | LinkageError other) { return null; }
    }
}
