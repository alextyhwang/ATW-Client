package com.atw.optimalzone.crowd;

import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.render.AfterShaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.IntBuffer;
import java.util.List;

/**
 * Draws the crowd's finished corners with a shader pack's own programs, into the shadow map and into the picture. The corners look as OptiFine makes them for a model
 * ({@code SVertexFormat}), so a pack cannot tell the difference: everything it asks for one by one, the number of the kind and the red of a hit, is a piece of its own.
 */
final class PackCrowd {
    private static final int VERTEX = GL11.GL_VERTEX_ARRAY, NORMAL = GL11.GL_NORMAL_ARRAY, COLOR = GL11.GL_COLOR_ARRAY, PLACE = GL11.GL_TEXTURE_COORD_ARRAY;

    private static boolean looked, able, told;
    /** For a comparison. */
    public static boolean smooth = true;
    private static MethodHandle entity, red, corners, shine, shineEnd, many, plain, plainOf;
    private static int[] slots;

    private PackCrowd() {}

    /** Whether this OptiFine is the one we know. An error while drawing sends everybody the old way for good. */
    static boolean ready() {
        if (!looked) { looked = true; able = look(); }
        return able && AfterShaders.active();
    }

    private static boolean look() {
        try {
            Class<?> shaders = Class.forName("net.optifine.shaders.Shaders"), render = Class.forName("net.optifine.shaders.ShadersRender"), pictures = Class.forName("net.optifine.shaders.ShadersTex");
            MethodHandles.Lookup find = MethodHandles.publicLookup();
            MethodType nothing = MethodType.methodType(void.class);
            entity = find.findStatic(shaders, "nextEntity", MethodType.methodType(void.class, Entity.class));
            red = find.findStatic(shaders, "setEntityColor", MethodType.methodType(void.class, float.class, float.class, float.class, float.class));
            corners = find.findStatic(render, "setupArrayPointersVbo", nothing);
            shine = find.findStatic(render, "renderEnchantedGlintBegin", nothing);
            shineEnd = find.findStatic(render, "renderEnchantedGlintEnd", nothing);
            many = find.findStatic(GlStateManager.class, "glMultiDrawArrays", MethodType.methodType(void.class, int.class, IntBuffer.class, IntBuffer.class));
            Class<?> three = Class.forName("net.optifine.shaders.MultiTexID");
            plain = find.findStatic(pictures, "bindNSTextures", MethodType.methodType(void.class, three)).asType(MethodType.methodType(void.class, Object.class));
            plainOf = find.findVirtual(ITextureObject.class, "getMultiTexID", MethodType.methodType(three)).asType(MethodType.methodType(Object.class, ITextureObject.class));
            fallback = find.findStaticGetter(shaders, "defaultTexture", ITextureObject.class);
            AfterShaders.people = PackCrowd::again;
            slots = new int[]{shaders.getField("midTexCoordAttrib").getInt(null), shaders.getField("tangentAttrib").getInt(null), shaders.getField("entityAttrib").getInt(null)};
            return true;
        } catch (ReflectiveOperationException | LinkageError other) {
            OptimalZoneMod.log("[ATW Overlay] A crowd under shader packs stays with the game: " + other);
            return false;
        }
    }

    private static MethodHandle fallback;

    /** The pack's program for living things, with the number of this one's kind. In a shadow map OptiFine takes the program for that by itself. */
    static void next(EntityLivingBase who) {
        try { entity.invokeExact((Entity) who); }
        catch (RuntimeException | Error error) { throw error; } catch (Throwable error) { throw new IllegalStateException(error); }
    }

    private static List<PackPiece> seen;
    private static int seenIn;

    /** After the pack, before anything new is written into the buffer: everybody of the picture again, with the holes of their skins, for whoever wants to know where people are. */
    private static boolean again() {
        List<PackPiece> pieces = seen;
        seen = null;
        if (pieces == null) return false;
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, seenIn);
        GL11.glEnableClientState(VERTEX);
        GL11.glEnableClientState(PLACE);
        try {
            GL11.glVertexPointer(3, GL11.GL_FLOAT, 56, 0L);
            GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 56, 16L);
            GlStateManager.disableCull();
            // Once more by their edges: many packs shift each picture by part of a pixel, and a bright line would show beside them.
            for (int way : new int[]{GL11.GL_FILL, GL11.GL_LINE}) {
                GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, way);
                if (way == GL11.GL_LINE) GL11.glLineWidth(5);
                for (PackPiece piece : pieces) {
                    if (piece.kind != PackPiece.BODY && piece.kind != PackPiece.THING) continue;
                    GlStateManager.bindTexture(piece.texture);
                    GL14.glMultiDrawArrays(GL11.GL_QUADS, piece.first, piece.count);
                }
            }
        } finally {
            GL11.glPolygonMode(GL11.GL_FRONT_AND_BACK, GL11.GL_FILL);
            GL11.glLineWidth(1);
            GL11.glDisableClientState(VERTEX);
            GL11.glDisableClientState(PLACE);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        }
        return true;
    }

    static void draw(int buffer, List<PackPiece> pieces, boolean shadowMap) {
        if (!shadowMap) { seen = pieces.isEmpty() ? null : pieces; seenIn = buffer; }
        if (pieces.isEmpty()) return;
        try {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
            arrays(true);
            corners.invokeExact();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.disableCull();
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            // The game has flat colors here. Mesa on Vulkan then sends every quad through one more step on the chip; our quads have one color each, so nobody sees a difference.
            if (smooth) GlStateManager.shadeModel(GL11.GL_SMOOTH);
            for (PackPiece piece : pieces) piece(piece, shadowMap);
            if (!told) { told = true; OptimalZoneMod.log("[ATW Overlay] A crowd in few draws under a shader pack"); }
        } catch (Throwable error) {
            able = false;
            OptimalZoneMod.log("[ATW Overlay] The crowd under shader packs goes the old way: " + error);
        } finally {
            arrays(false);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            if (smooth) GlStateManager.shadeModel(GL11.GL_FLAT);
            GlStateManager.enableCull();
            GlStateManager.disableBlend();
            GlStateManager.depthMask(true);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            // A color for each corner leaves the current one open.
            GlStateManager.resetColor();
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    private static void piece(PackPiece piece, boolean shadowMap) throws Throwable {
        boolean shines = piece.kind == PackPiece.BODY_SHINE || piece.kind == PackPiece.THING_SHINE, thing = piece.kind == PackPiece.THING;
        if (shines && shadowMap || !piece.count.hasRemaining()) return;
        next(piece.who);
        if (piece.red) red.invokeExact(1F, 0F, 0F, .3F);
        if (thing) {
            // This way the pictures for a pack's light come along.
            Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            Minecraft.getMinecraft().getTextureManager().getTexture(TextureMap.locationBlocksTexture).setBlurMipmap(false, false);
        } else {
            GlStateManager.bindTexture(piece.texture);
            plain.invokeExact((Object) plainOf.invokeExact((ITextureObject) fallback.invokeExact()));
            GlStateManager.bindTexture(piece.texture);
        }
        if (shines) {
            shine.invokeExact();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(768, 1);
            GlStateManager.depthFunc(GL11.GL_EQUAL);
            GlStateManager.depthMask(false);
        } else if (piece.mixed) {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        } else GlStateManager.disableBlend();
        many.invokeExact(GL11.GL_QUADS, piece.first, piece.count);
        if (thing) Minecraft.getMinecraft().getTextureManager().getTexture(TextureMap.locationBlocksTexture).restoreLastBlurMipmap();
        if (shines) {
            shineEnd.invokeExact();
            GlStateManager.blendFunc(770, 771);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.depthMask(true);
        }
        if (piece.red) red.invokeExact(0F, 0F, 0F, 0F);
    }

    private static void arrays(boolean on) {
        for (int array : new int[]{VERTEX, NORMAL, COLOR, PLACE}) if (on) GL11.glEnableClientState(array); else GL11.glDisableClientState(array);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
        if (on) GL11.glEnableClientState(PLACE); else GL11.glDisableClientState(PLACE);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        for (int slot : slots) if (on) GL20.glEnableVertexAttribArray(slot); else GL20.glDisableVertexAttribArray(slot);
    }
}
