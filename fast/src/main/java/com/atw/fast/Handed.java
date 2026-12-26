package com.atw.fast;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.function.BiFunction;
import java.util.function.ToIntBiFunction;

/**
 * Whole batches for our Metal library (src/mac/atwgl) in one call, beside OpenGL: a list of draws and the records they read. It answers "atw.gl.make" and "atw.gl.hand" among
 * Java's own properties; without them everybody draws with OpenGL as always. Target, viewport, matrices, fog and lamps are what OpenGL has at that moment, and OpenGL finds
 * everything as it was. Render thread only.
 */
public final class Handed {
    /** Ints of the state for {@link #make}, all with OpenGL's own numbers. */
    public static final int STATE = 16;
    /** Bytes before the first draw and for each draw. */
    public static final int HEAD = 16, ENTRY = 96;
    public static final int TRIANGLES = 0, STRIP = 1, QUADS = 4;
    private static final int VERSION = 1, PARAMETERS = 256;

    private ByteBuffer list = room(HEAD + 64 * ENTRY), records = room(1 << 16);
    private int draws, end, at;

    private static ByteBuffer room(int bytes) { return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()); }

    /** A way of drawing: two functions of a Metal text with their state. 0 when nobody can. It is built beside the game; until it is there {@link #send} says no. */
    @SuppressWarnings("unchecked")
    public static int make(String text, String vertex, String fragment, int[] state) {
        Object maker = System.getProperties().get("atw.gl.make");
        // The library names what it leaves out by the first line of the text.
        if (System.getenv("ATW_GL_OMIT") != null) text = "// " + vertex + "\n" + text;
        return maker instanceof BiFunction ? ((BiFunction<String[], int[], Integer>) maker).apply(new String[]{text, vertex, fragment}, state) : 0;
    }

    /** src and dst for colors, then for alpha; func 0 for no depth test. */
    public static int[] state(int src, int dst, int srcAlpha, int dstAlpha, int func, boolean write) {
        int[] s = new int[STATE];
        s[0] = 1; s[1] = src; s[2] = dst; s[3] = srcAlpha; s[4] = dstAlpha; s[5] = func; s[6] = write ? 1 : 0; s[7] = 15;
        return s;
    }

    /** Each pixel is drawn once only: where the stencil is 0, which then rises. */
    public static int[] once(int[] state) {
        state[8] = 1; state[9] = 514; state[10] = state[11] = 7680; state[12] = 7682; state[13] = state[14] = 255;
        return state;
    }

    public void begin() { draws = end = 0; }
    public int draws() { return draws; }

    /** Room for so many bytes among the records, at a multiple of align. Write them into {@link #records} from there on. */
    public int room(int bytes, int align) {
        int from = (end + align - 1) / align * align;
        end = from + bytes;
        if (end > records.capacity()) {
            ByteBuffer more = room(Math.max(end, records.capacity() * 2));
            records.clear();
            more.put(records).clear();
            records = more;
        }
        return from;
    }

    public ByteBuffer records() { return records; }

    /** From what's position to its limit. Returns where it lies among the records. */
    public int put(ByteBuffer what) {
        int from = room(what.remaining(), 16);
        records.position(from);
        records.put(what.duplicate()).clear();
        return from;
    }

    /** The parameters of a draw, floats. Several draws can share them. */
    public int parameters(float... values) {
        int from = room(Math.max(PARAMETERS, values.length * 4), PARAMETERS);
        FloatBuffer to = records.asFloatBuffer();
        to.position(from / 4);
        to.put(values);
        return from;
    }

    /** In the order they are asked for. The calls after this one belong to this draw. */
    public Handed draw(int recipe, int kind, int corners, int first, int copies) {
        at = HEAD + draws++ * ENTRY;
        if (at + ENTRY > list.capacity()) {
            ByteBuffer more = room(list.capacity() * 2);
            list.clear();
            more.put(list).clear();
            list = more;
        }
        for (int i = 0; i < ENTRY; i += 4) list.putInt(at + i, 0);
        list.putInt(at, recipe).putInt(at + 4, kind).putInt(at + 8, corners).putInt(at + 12, first).putInt(at + 16, copies).putInt(at + 20, -1).putInt(at + 28, -1);
        for (int i = 0; i < 4; i++) list.putInt(at + 32 + i * 8, -1);
        return this;
    }

    /** The stencil becomes 0 here. */
    public void clearStencil() { draw(0, 0, 0, 0, 0); }

    /** What lies among the records, as the function's buffer number i. */
    public Handed records(int i, int offset) { return buffer(i, 0, offset); }
    /** A buffer of OpenGL. */
    public Handed buffer(int i, int name, int offset) { list.putInt(at + 32 + i * 8, name).putInt(at + 36 + i * 8, offset); return this; }
    /** What {@link #parameters} gave. */
    public Handed with(int offset) { list.putInt(at + 28, offset); return this; }
    /** Several pieces of the same buffers: pairs of ints, first corner and corners, among the records. */
    public Handed pieces(int offset, int many) { list.putInt(at + 20, offset).putInt(at + 24, many); return this; }
    /** A texture of OpenGL as its function's texture number i, sampled as OpenGL has it set. */
    public Handed texture(int i, int name) { list.putInt(at + 64 + i * 4, name); return this; }
    /** The same with hard pixels and without smaller levels, whatever is set for it. */
    public Handed hard(int i, int name) { list.putInt(at + 80, list.getInt(at + 80) | 1 << i); return texture(i, name); }

    ByteBuffer list() { return list.putInt(0, VERSION).putInt(4, draws).putInt(8, end).putInt(12, 0); }

    /** True when all of it is drawn, false when nothing is. */
    @SuppressWarnings("unchecked")
    public boolean send() {
        if (draws == 0) return true;
        Object to = System.getProperties().get("atw.gl.hand");
        return to instanceof ToIntBiFunction && ((ToIntBiFunction<ByteBuffer, ByteBuffer>) to).applyAsInt(list(), records) == 1;
    }
}
