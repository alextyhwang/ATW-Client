package com.atw.renderboost.particle;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;

/** Reuse the current particle batch. All camera, animation and lighting math stays in EntityFX. */
public final class ParticleWriter {
    private static boolean reported;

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
        if (!reported) {
            reported = true;
            System.out.println("[ATW Render Boost] Fast particle vertices active");
        }
        int rgba = ((int)(red * 255f) & 255) | (((int)(green * 255f) & 255) << 8)
                | (((int)(blue * 255f) & 255) << 16) | ((int)(alpha * 255f) << 24);
        return (rgba & 0xffffffffL) | ((block & 65535L) << 32) | ((long)sky << 48);
    }

    public static void emitWide(WorldRenderer renderer, float x, float y, float z, float u, float v, long colorLight) {
        packWide(renderer.getByteBuffer(), renderer.getVertexCount() * 28, x, y, z, u, v, colorLight);
        renderer.endVertex();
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
