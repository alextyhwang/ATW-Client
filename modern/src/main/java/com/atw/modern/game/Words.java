//#only MC < 12105
package com.atw.modern.game;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.lwjgl.system.MemoryUtil;
//#if MC < 11903
import com.mojang.math.Matrix4f;
//#else
import org.joml.Matrix4f;
//#endif
//#if MC < 12100
import com.atw.modern.mixin.BufferAccess;
import com.mojang.blaze3d.vertex.Tesselator;
//#else
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
//#endif

/**
 * Words that are written in every frame and seldom change: tags over players, lines under the map. The game's font works out each letter and its shadow anew every time, which for 18 tags
 * takes a weak computer a quarter of a millisecond. Here it does so once a second, and in between the corners it made are only moved.
 */
final class Words {
    private static final long GOOD = 1_000_000_000L;
    private static final int MOST = 512;

    private record Name(String text, int color, boolean shadow) {}

    /** For each texture with letters: how many whole numbers a corner has, and all corners as the font wrote them. The first three are its place. */
    private record Part(RenderType type, int stride, int[] corners) {}

    private record Kept(List<Part> parts, int width, long made) {}

    private static final Map<Name, Kept> kept = new HashMap<>();

    // What is written until end: which part, and where it goes.
    private static final List<Part> parts = new ArrayList<>();
    private static float[] places = new float[9 * 64];
    private static final List<RenderType> types = new ArrayList<>();

    private Words() {}

    static int width(String text, int color, boolean shadow) { return of(text, color, shadow).width; }

    static void write(Matrix4f pose, String text, float x, float y, int color, boolean shadow) {
        float[] place = Corners.place(pose, x, y);
        for (Part part : of(text, color, shadow).parts) {
            if (places.length < 9 * (parts.size() + 1)) places = java.util.Arrays.copyOf(places, places.length * 2);
            System.arraycopy(place, 0, places, 9 * parts.size(), 9);
            parts.add(part);
            if (!types.contains(part.type)) types.add(part.type);
        }
    }

    /** One draw for each texture with letters. */
    static void end() {
        for (RenderType type : types) send(type);
        types.clear();
        parts.clear();
    }

    private static void send(RenderType type) {
        int numbers = 0, stride = 0;
        for (Part part : parts) if (part.type == type) {
            numbers += part.corners.length;
            stride = part.stride;
        }
        if (numbers == 0) return;
        //#if MC < 12100
        BufferBuilder out = Tesselator.getInstance().getBuilder();
        out.begin(type.mode(), type.format());
        BufferAccess in = (BufferAccess) out;
        in.atw$room(4 * numbers);
        put(MemoryUtil.memAddress(in.atw$bytes(), 0) + in.atw$at(), type);
        in.atw$at(in.atw$at() + 4 * numbers);
        in.atw$corners(in.atw$corners() + numbers / stride);
        //#else
        put(BYTES.reserve(4 * numbers), type);
        MeshData out = new MeshData(BYTES.build(), new MeshData.DrawState(type.format(), numbers / stride, type.mode().indexCount(numbers / stride), type.mode(), VertexFormat.IndexType.least(numbers / stride)));
        //#endif
        type.setupRenderState();
        //#if MC >= 12100
        BufferUploader.drawWithShader(out);
        //#elif MC >= 11900
        BufferUploader.drawWithShader(out.end());
        //#else
        out.end();
        BufferUploader.end(out);
        //#endif
        type.clearRenderState();
    }

    private static void put(long to, RenderType type) {
        for (int p = 0; p < parts.size(); p++) {
            Part part = parts.get(p);
            if (part.type != type) continue;
            int[] from = part.corners;
            int at = 9 * p, stride = part.stride;
            float ox = places[at], oy = places[at + 1], oz = places[at + 2], xx = places[at + 3], xy = places[at + 4], xz = places[at + 5], yx = places[at + 6], yy = places[at + 7], yz = places[at + 8];
            for (int i = 0; i < from.length; i += stride) {
                float x = Float.intBitsToFloat(from[i]), y = Float.intBitsToFloat(from[i + 1]);
                MemoryUtil.memPutFloat(to, ox + x * xx + y * yx);
                MemoryUtil.memPutFloat(to + 4, oy + x * xy + y * yy);
                // Letters lie a little before their shadow.
                MemoryUtil.memPutFloat(to + 8, oz + x * xz + y * yz + Float.intBitsToFloat(from[i + 2]));
                for (int k = 3; k < stride; k++) MemoryUtil.memPutInt(to + 4L * k, from[i + k]);
                to += 4L * stride;
            }
        }
    }

    private static Kept of(String text, int color, boolean shadow) {
        Name name = new Name(text, color, shadow);
        Kept known = kept.get(name);
        long now = System.nanoTime();
        // Another pack brings other letters, so nothing is kept for long.
        if (known != null && now - known.made < GOOD) return known;
        if (kept.size() >= MOST) kept.values().removeIf(one -> now - one.made >= GOOD);
        if (kept.size() >= MOST) kept.clear();
        known = new Kept(read(text, color, shadow), Minecraft.getInstance().font.width(text), now);
        kept.put(name, known);
        return known;
    }

    //#if MC < 12100
    /** To write into and read from, one for each texture with letters. */
    private static final List<BufferBuilder> pads = new ArrayList<>();
    //#else
    private static final ByteBufferBuilder BYTES = new ByteBufferBuilder(1 << 16);
    //#endif

    private static List<Part> read(String text, int color, boolean shadow) {
        Map<RenderType, BufferBuilder> written = new java.util.LinkedHashMap<>();
        //#if MC >= 12100
        List<ByteBufferBuilder> bytes = new ArrayList<>();
        //#endif
        MultiBufferSource source = type -> written.computeIfAbsent(type, one -> {
            //#if MC < 12100
            if (pads.size() == written.size()) pads.add(new BufferBuilder(8192));
            BufferBuilder pad = pads.get(written.size());
            pad.begin(one.mode(), one.format());
            return pad;
            //#else
            ByteBufferBuilder own = new ByteBufferBuilder(8192);
            bytes.add(own);
            return new BufferBuilder(own, one.mode(), one.format());
            //#endif
        });
        Matrix4f pose = new Matrix4f();
        //#if MC < 11903
        pose.setIdentity();
        //#endif
        Font font = Minecraft.getInstance().font;
        //#if MC >= 11904
        font.drawInBatch(text, 0, 0, color, shadow, pose, source, Font.DisplayMode.NORMAL, 0, 15728880);
        //#else
        font.drawInBatch(text, 0, 0, color, shadow, pose, source, false, 0, 15728880);
        //#endif
        List<Part> out = new ArrayList<>();
        written.forEach((type, pad) -> {
            int stride = type.format().getVertexSize() / 4;
            //#if MC < 12100
            BufferAccess in = (BufferAccess) pad;
            int[] corners = new int[in.atw$corners() * stride];
            ByteBuffer all = in.atw$bytes().duplicate().order(java.nio.ByteOrder.nativeOrder());
            all.clear();
            all.asIntBuffer().get(corners);
            // Empty again, without sending anything.
            in.atw$corners(0);
            in.atw$at(0);
            in.atw$building(false);
            if (corners.length > 0) out.add(new Part(type, stride, corners));
            //#else
            MeshData mesh = pad.build();
            if (mesh == null) return;
            ByteBuffer all = mesh.vertexBuffer().order(java.nio.ByteOrder.nativeOrder());
            int[] corners = new int[all.remaining() / 4];
            all.asIntBuffer().get(corners);
            mesh.close();
            out.add(new Part(type, stride, corners));
            //#endif
        });
        //#if MC >= 12100
        bytes.forEach(ByteBufferBuilder::close);
        //#endif
        return out;
    }
}
