package com.atw.fast.crowd;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Finished models such as things in hands. Every different one lies once in one buffer of corners, 28 bytes each: x y z as floats, color as four bytes, u v as floats, normal as
 * three signed bytes. A frame only names who holds which, where: {@link #STRIDE} bytes, three rows of the matrix from the model to the place seen from the eye and the light.
 */
public final class Things {
    public static final int CORNER = 28, INTS = 13, STRIDE = INTS * 4;

    private static final class Key {
        final byte[] bytes;
        final int hash, shine, ways;
        Key(byte[] bytes, int shine, int ways) { this.bytes = bytes; this.shine = shine; this.ways = ways; hash = (Arrays.hashCode(bytes) * 31 + shine) * 31 + ways; }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) { return other instanceof Key && shine == ((Key) other).shine && ways == ((Key) other).ways && Arrays.equals(bytes, ((Key) other).bytes); }
    }

    /** One model. Its number stays until {@link #clear}. */
    private final Map<Key, Integer> known = new HashMap<Key, Integer>();
    private int[] first = new int[32], corners = new int[32], shine = new int[32], ways = new int[32];
    private ByteBuffer meshes = ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.nativeOrder());
    private int models, revision;

    private int[][] held = new int[32][];
    private int[] many = new int[32];
    private ByteBuffer out = ByteBuffer.allocateDirect(256 * STRIDE).order(ByteOrder.nativeOrder());
    private int count;

    public int models() { return models; }
    public int first(int model) { return first[model]; }
    public int corners(int model) { return corners[model]; }
    /** The color in which it shines, red in the lowest byte, or 0. */
    public int shine(int model) { return shine[model]; }
    /** In which passes it shines, a bit each. */
    public int ways(int model) { return ways[model]; }
    /** How many hold this one in this frame. */
    public int many(int model) { return many[model]; }
    public int count() { return count; }
    /** Rises when a model came or all went. */
    public int revision() { return revision; }
    public int bytes() { return meshes.position(); }

    public int model(byte[] mesh, int color, int passes) {
        Key key = new Key(mesh, color, passes);
        Integer at = known.get(key);
        if (at != null) return at;
        if (models == first.length) {
            first = Arrays.copyOf(first, models * 2);
            corners = Arrays.copyOf(corners, models * 2);
            shine = Arrays.copyOf(shine, models * 2);
            ways = Arrays.copyOf(ways, models * 2);
            many = Arrays.copyOf(many, models * 2);
            held = Arrays.copyOf(held, models * 2);
        }
        if (meshes.remaining() < mesh.length) {
            ByteBuffer more = ByteBuffer.allocateDirect(Math.max(meshes.capacity() * 2, meshes.position() + mesh.length)).order(ByteOrder.nativeOrder());
            meshes.flip();
            more.put(meshes);
            meshes = more;
        }
        first[models] = meshes.position() / CORNER;
        corners[models] = mesh.length / CORNER;
        shine[models] = color;
        ways[models] = passes;
        meshes.put(mesh);
        known.put(key, models);
        revision++;
        return models++;
    }

    public ByteBuffer meshes() {
        ByteBuffer all = meshes.duplicate().order(ByteOrder.nativeOrder());
        all.flip();
        return all;
    }

    public void clear() {
        known.clear();
        meshes.clear();
        models = 0;
        revision++;
        begin();
    }

    public void begin() { Arrays.fill(many, 0); count = 0; }

    /** The model hangs on the matrix m[at], itself standing there as local says (three rows of four). */
    public void add(int model, float[] m, int at, float[] local, int state) {
        int[] d = held[model];
        int i = many[model] * INTS;
        if (d == null) d = held[model] = new int[INTS * 4];
        else if (i == d.length) d = held[model] = Arrays.copyOf(d, i * 2);
        for (int row = 0; row < 12; row += 4) for (int c = 0; c < 4; c++) {
            float v = m[at + row] * local[c] + m[at + row + 1] * local[4 + c] + m[at + row + 2] * local[8 + c] + (c == 3 ? m[at + row + 3] : 0);
            d[i++] = Float.floatToRawIntBits(v);
        }
        d[i] = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN ? state : Integer.reverseBytes(state);
        many[model]++;
        count++;
    }

    /** All records, model by model. */
    public ByteBuffer records() {
        if (out.capacity() < count * STRIDE) out = ByteBuffer.allocateDirect(count * STRIDE * 2).order(ByteOrder.nativeOrder());
        out.clear();
        java.nio.IntBuffer ints = out.asIntBuffer();
        for (int i = 0; i < models; i++) if (many[i] > 0) ints.put(held[i], 0, many[i] * INTS);
        out.limit(count * STRIDE);
        return out;
    }
}
