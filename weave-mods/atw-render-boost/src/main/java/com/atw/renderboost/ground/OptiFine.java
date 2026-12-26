package com.atw.renderboost.ground;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.tileentity.TileEntitySign;
import net.minecraft.world.chunk.Chunk;
import org.lwjgl.opengl.GL14;

/** What only OptiFine knows. Without an answer each says what costs speed, not picture. */
public final class OptiFine {
    private static final MethodHandle SHADERS = find("net.optifine.Config", "isShaders"), CLOUDS_OFF = find("net.optifine.Config", "isCloudsOff"), DRAW = multi(), TEXTURES = find("net.optifine.Config", "isMultiTexture"), SPRITE = sprite(), FOG = find("net.optifine.Config", "isFogOn"), ENTITIES = find("net.optifine.util.ChunkUtils", "hasEntities", Chunk.class),
            MODELS = find("net.optifine.Config", "isCustomEntityModels"), RANDOM = find("net.optifine.Config", "isRandomEntities"), SHINE = find("net.optifine.EmissiveTextures", "isActive"),
            READ = find("net.minecraft.client.renderer.tileentity.TileEntitySignRenderer", "isRenderText", TileEntitySign.class), CUSTOM = find("net.optifine.Config", "isCustomColors"), INK = ink();

    private OptiFine() {}

    private static MethodHandle find(String type, String name, Class<?>... takes) {
        try { return MethodHandles.publicLookup().findStatic(Class.forName(type), name, MethodType.methodType(boolean.class, takes)); }
        catch (ReflectiveOperationException | LinkageError other) { return null; }
    }

    /** Whether what lies behind the fog is left out. */
    static boolean fog() {
        if (FOG == null) return false;
        try { return (boolean) FOG.invokeExact(); } catch (Throwable error) { return false; }
    }

    static boolean entities(Chunk chunk) {
        if (ENTITIES == null) return true;
        try { return (boolean) ENTITIES.invokeExact(chunk); } catch (Throwable error) { return true; }
    }

    /** Whether no clouds are drawn at all. */
    public static boolean cloudsOff() {
        if (CLOUDS_OFF == null) return false;
        try { return (boolean) CLOUDS_OFF.invokeExact(); } catch (Throwable error) { return false; }
    }

    /** Whether a shader pack is on. */
    public static boolean shaders() {
        if (SHADERS == null) return true;
        try { return (boolean) SHADERS.invokeExact(); } catch (Throwable error) { return true; }
    }

    private static final MethodHandle SHADOW = shadow();

    private static MethodHandle shadow() {
        try { return MethodHandles.publicLookup().findStaticGetter(Class.forName("net.optifine.shaders.Shaders"), "isShadowPass", boolean.class); }
        catch (ReflectiveOperationException | LinkageError other) { return null; }
    }

    /** Whether everything is being drawn into a pack's shadow map. */
    static boolean shadowMap() {
        if (SHADOW == null) return false;
        try { return (boolean) SHADOW.invokeExact(); } catch (Throwable error) { return false; }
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

    /** OptiFine or its packs may give a sign or a chest another model, another picture or one that shines. A shader pack counts too. */
    static boolean changesModels() {
        if (MODELS == null || RANDOM == null || SHINE == null) return true;
        try { return shaders() || (boolean) MODELS.invokeExact() || (boolean) RANDOM.invokeExact() || (boolean) SHINE.invokeExact(); } catch (Throwable error) { return true; }
    }

    /** Whether the text of a sign is near enough to be read. */
    static boolean readable(TileEntitySign sign) {
        if (READ == null) return true;
        try { return (boolean) READ.invokeExact(sign); } catch (Throwable error) { return true; }
    }

    /** Black, or what a pack makes of it. */
    static int signText() {
        if (INK == null || CUSTOM == null) return 0;
        try { return (boolean) CUSTOM.invokeExact() ? (int) INK.invokeExact(0) : 0; } catch (Throwable error) { return 0; }
    }

    private static MethodHandle ink() {
        try { return MethodHandles.publicLookup().findStatic(Class.forName("net.optifine.CustomColors"), "getSignTextColor", MethodType.methodType(int.class, int.class)); }
        catch (ReflectiveOperationException | LinkageError other) { return null; }
    }
}
