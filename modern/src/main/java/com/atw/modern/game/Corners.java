//#only MC < 12105
package com.atw.modern.game;

//#if MC < 11903
import com.mojang.math.Matrix4f;
import com.mojang.math.Vector4f;
//#else
import org.joml.Matrix4f;
import org.joml.Vector4f;
//#endif
//#if MC < 12100
import com.atw.modern.mixin.BufferAccess;
import com.mojang.blaze3d.vertex.BufferBuilder;
//#else
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
//#endif
import org.lwjgl.system.MemoryUtil;

/** Writes the corners of a batch straight to where the game collects them. One by one through its own calls each takes some 60 ns on a weak computer, and the map has more than a thousand. */
final class Corners {
    private static float originX, originY, originZ, xx, xy, xz, yx, yy, yz;

    private Corners() {}

    //#if MC < 12100
    /** After begin, for a format of place, picture and color, or of place and color. */
    static void write(BufferBuilder out, Matrix4f pose, Batch batch, boolean picture) {
        BufferAccess in = (BufferAccess) out;
        int bytes = batch.corners * (picture ? 24 : 16);
        in.atw$room(bytes);
        put(MemoryUtil.memAddress(in.atw$bytes(), 0) + in.atw$at(), pose, batch, picture);
        in.atw$at(in.atw$at() + bytes);
        in.atw$corners(in.atw$corners() + batch.corners);
    }
    //#else
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 16);

    static void draw(Matrix4f pose, Batch batch, boolean picture) {
        put(BYTES.reserve(batch.corners * (picture ? 24 : 16)), pose, batch, picture);
        BufferUploader.drawWithShader(new MeshData(BYTES.build(), new MeshData.DrawState(picture ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR, batch.corners,
                VertexFormat.Mode.QUADS.indexCount(batch.corners), VertexFormat.Mode.QUADS, VertexFormat.IndexType.least(batch.corners))));
    }
    //#endif

    private static void put(long to, Matrix4f pose, Batch batch, boolean picture) {
        // The interface is only moved, stretched and turned, so three points say where all others are.
        Vector4f point = at(pose, 0, 0);
        originX = point.x();
        originY = point.y();
        originZ = point.z();
        point = at(pose, 1, 0);
        xx = point.x() - originX;
        xy = point.y() - originY;
        xz = point.z() - originZ;
        point = at(pose, 0, 1);
        yx = point.x() - originX;
        yy = point.y() - originY;
        yz = point.z() - originZ;
        float[] at = batch.at;
        for (int i = 0; i < batch.corners; i++) {
            float x = at[4 * i], y = at[4 * i + 1];
            MemoryUtil.memPutFloat(to, originX + x * xx + y * yx);
            MemoryUtil.memPutFloat(to + 4, originY + x * xy + y * yy);
            MemoryUtil.memPutFloat(to + 8, originZ + x * xz + y * yz);
            to += 12;
            if (picture) {
                MemoryUtil.memPutFloat(to, at[4 * i + 2]);
                MemoryUtil.memPutFloat(to + 4, at[4 * i + 3]);
                to += 8;
            }
            int c = batch.colors[i];
            MemoryUtil.memPutByte(to, (byte) (c >> 16));
            MemoryUtil.memPutByte(to + 1, (byte) (c >> 8));
            MemoryUtil.memPutByte(to + 2, (byte) c);
            MemoryUtil.memPutByte(to + 3, (byte) (c >>> 24));
            to += 4;
        }
    }

    private static Vector4f at(Matrix4f pose, float x, float y) {
        //#if MC < 11903
        Vector4f point = new Vector4f(x, y, 0, 1);
        point.transform(pose);
        return point;
        //#else
        return pose.transform(new Vector4f(x, y, 0, 1));
        //#endif
    }
}
