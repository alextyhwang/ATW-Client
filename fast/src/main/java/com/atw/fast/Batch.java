package com.atw.fast;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** One borrowed draw. Fields with GL numeric values describe the input even on other backends. */
public final class Batch {
    /** HUD v1, quads in interface pixels. Native float x,y,u,v followed by unsigned bytes r,g,b,a. */
    public static final int HUD_QUADS_V1 = 0x01010001;
    public static final int HUD_STRIDE = 20;

    public int layout, offset, length, stride, count;
    public ByteBuffer data;
    /** Zero is transient. A new revision replaces the previous contents of the same id. */
    public long id, revision;
    public int atlas, lightmap;
    public long atlasGeneration, lightmapGeneration;
    /** Column-major, camera-relative, OpenGL clip space. */
    public final float[] view = new float[16], projection = new float[16];
    public final float[] fogColor = new float[4], light = new float[4];
    public float fogStart, fogEnd, alphaCutoff;
    public int fogMode, srcRgb, dstRgb, srcAlpha, dstAlpha, depthFunc, cullFace;
    public boolean depthWrite, blend;

    public Batch() { reset(); }

    /** Reuse on the next draw without leaking the last pass's state. */
    public void reset() {
        data = null;
        layout = offset = length = stride = count = atlas = lightmap = 0;
        id = revision = atlasGeneration = lightmapGeneration = 0;
        fogStart = fogEnd = 0;
        fogMode = depthFunc = cullFace = 0;
        depthWrite = false;
        blend = true;
        srcRgb = 770;
        dstRgb = 771;
        srcAlpha = 1;
        dstAlpha = 0;
        alphaCutoff = 0.1f;
        identity(view);
        identity(projection);
        Arrays.fill(fogColor, 0);
        Arrays.fill(light, 0);
    }

    private static void identity(float[] matrix) {
        Arrays.fill(matrix, 0);
        matrix[0] = matrix[5] = matrix[10] = matrix[15] = 1;
    }

    /** Offsets are bytes from index zero, independent of the buffer's position. */
    public boolean valid() {
        if (data == null || !data.isDirect() || data.order() != ByteOrder.nativeOrder()
                || layout == 0 || offset < 0 || length <= 0 || stride <= 0 || count <= 0
                || offset > data.limit() - length || (long) count * stride != length) return false;
        return layout != HUD_QUADS_V1 || (count % 4 == 0 && stride == HUD_STRIDE && atlas != 0 && lightmap == 0 && fogMode == 0);
    }

    /** Unsupported draws always return to the original path. Never replay a failing partial draw. */
    public boolean submit(RenderBackend backend, boolean enabled, boolean shaderPack) {
        return enabled && !shaderPack && backend != null && valid() && backend.draw(this);
    }
}
