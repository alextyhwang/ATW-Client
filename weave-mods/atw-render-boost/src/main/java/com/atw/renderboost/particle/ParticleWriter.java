package com.atw.renderboost.particle;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;

/** Reuse the current particle batch. All camera, animation and lighting math stays in EntityFX. */
public final class ParticleWriter {
    private static boolean reported;
    private static boolean reportedQuad;

    private ParticleWriter() {}

    public static boolean eligible(WorldRenderer renderer) {
        if (!(renderer instanceof ParticleBufferAccess) || renderer.getClass() != WorldRenderer.class
                || !((ParticleBufferAccess)renderer).atwboost$particleReady() || renderer.getDrawMode() != 7) return false;
        VertexFormat format = renderer.getVertexFormat();
        if (format != DefaultVertexFormats.PARTICLE_POSITION_TEX_COLOR_LMAP
                || format.getNextOffset() != 28 || format.getElementCount() != 4
                || format.getElement(0) != DefaultVertexFormats.POSITION_3F
                || format.getElement(1) != DefaultVertexFormats.TEX_2F
                || format.getElement(2) != DefaultVertexFormats.COLOR_4UB
                || format.getElement(3) != DefaultVertexFormats.TEX_2S) return false;
        ByteBuffer bytes = renderer.getByteBuffer();
        int count = renderer.getVertexCount();
        if (ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN || bytes.order() != ByteOrder.LITTLE_ENDIAN
                || bytes.isReadOnly() || count < 0 || (count & 3) != 0 || count > bytes.limit() / 28 - 4) return false;
        return true;
    }

    public static void emit(WorldRenderer renderer, double x, double y, double z, double u, double v,
                            float red, float green, float blue, float alpha, int sky, int block) {
        pack(renderer.getByteBuffer(), renderer.getVertexCount() * 28, x, y, z, u, v, red, green, blue, alpha, sky, block);
        renderer.endVertex(); // Keep Lunar's vertex accounting, callbacks and capacity growth.
        if (!reported) {
            reported = true;
            System.out.println("[ATW Render Boost] Packed particle vertices active");
        }
    }

    public static long colorLight(float red, float green, float blue, float alpha, int sky, int block) {
        int rgba = ((int)(red * 255f) & 255) | (((int)(green * 255f) & 255) << 8)
                | (((int)(blue * 255f) & 255) << 16) | ((int)(alpha * 255f) << 24);
        return (rgba & 0xffffffffL) | ((block & 65535L) << 32) | ((long)sky << 48);
    }

    public static void emitWide(WorldRenderer renderer, float x, float y, float z, float u, float v, long colorLight) {
        packWide(renderer.getByteBuffer(), renderer.getVertexCount() * 28, x, y, z, u, v, colorLight);
        renderer.endVertex();
        if (!reported) {
            reported = true;
            System.out.println("[ATW Render Boost] Fast particle vertices active");
        }
    }

    // eligible has already established the byte limit, vertex alignment and shader state.
    // Absolute writes never advance the int view used by growBuffer.
    public static boolean canCommitQuad(WorldRenderer renderer) {
        return renderer instanceof ParticleBufferAccess.Quad && renderer.getVertexFormat().getIntegerSize() == 7
                && ((ParticleBufferAccess.Quad)renderer).atwboost$remainingInts() >= 7;
    }

    public static void emitQuad(WorldRenderer renderer,
            float x0, float y0, float z0, float u0, float v0, float x1, float y1, float z1, float u1, float v1,
            float x2, float y2, float z2, float u2, float v2, float x3, float y3, float z3, float u3, float v3, long lit) {
        packQuad(renderer.getByteBuffer(), renderer.getVertexCount() * 28,
                x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2, x3, y3, z3, u3, v3, lit);
        ((ParticleBufferAccess.Quad)renderer).atwboost$commitQuad();
        if (!reportedQuad) {
            reportedQuad = true;
            System.out.println("[ATW Render Boost] Grouped particle quads active");
        }
    }

    static void packQuad(ByteBuffer bytes, int offset,
            float x0, float y0, float z0, float u0, float v0, float x1, float y1, float z1, float u1, float v1,
            float x2, float y2, float z2, float u2, float v2, float x3, float y3, float z3, float u3, float v3, long lit) {
        packWide(bytes, offset, x0, y0, z0, u0, v0, lit);
        packWide(bytes, offset + 28, x1, y1, z1, u1, v1, lit);
        packWide(bytes, offset + 56, x2, y2, z2, u2, v2, lit);
        packWide(bytes, offset + 84, x3, y3, z3, u3, v3, lit);
    }

    static void packWide(ByteBuffer bytes, int offset, float x, float y, float z, float u, float v, long colorLight) {
        // Position adds the same positive zero as the unshifted builder, including for -0f.
        bytes.putLong(offset, pair(x + 0f, y + 0f)).putLong(offset + 8, pair(z + 0f, u))
                .putFloat(offset + 16, v).putLong(offset + 20, colorLight);
    }

    private static long pair(float lo, float hi) {
        return (Float.floatToRawIntBits(lo) & 0xffffffffL) | ((long)Float.floatToRawIntBits(hi) << 32);
    }

    static void pack(ByteBuffer bytes, int offset, double x, double y, double z, double u, double v,
                     float red, float green, float blue, float alpha, int sky, int block) {
        // Match the ordinary float-to-byte cast, including overbright effects. Lightmap stores block first.
        int rgba = ((int)(red * 255f) & 255) | (((int)(green * 255f) & 255) << 8)
                | (((int)(blue * 255f) & 255) << 16) | ((int)(alpha * 255f) << 24);
        bytes.putFloat(offset, (float)(x + 0.0)).putFloat(offset + 4, (float)(y + 0.0))
                .putFloat(offset + 8, (float)(z + 0.0)).putFloat(offset + 12, (float)u).putFloat(offset + 16, (float)v)
                .putInt(offset + 20, rgba).putInt(offset + 24, (sky << 16) | (block & 65535));
    }
}
