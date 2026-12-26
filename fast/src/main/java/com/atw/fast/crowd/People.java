package com.atw.fast.crowd;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.Arrays;

/**
 * A crowd where the graphics chip works out the poses. What somebody consists of stays there and is written again only when it changes; a frame brings one record for each person,
 * how their parts are turned, and lists of which box belongs to whom. All little endian:
 * <pre>
 * a box that stays, {@link #STILL} bytes
 *  0  float3 x 3  where it begins in its part, its size, and how far its hanging point lies from the part's
 * 36  ushort2     where the texture begins in the atlas
 * 40  ushort2     u v in the model's texels
 * 44  ubyte4      width, height, depth in texels, turn
 * 48  ushort2     texels of the atlas for one of the model, in 1/256
 * 52  ubyte4      color
 * 56  ubyte4      its part, marks ({@link Boxes#SOLID}), 255 when it flashes with a hit
 * 60  ubyte4      which sides have no hole, and which have one, a bit each; the others show nothing
 * a person, {@link #PERSON} bytes
 *  0  float4      from the eye to where their parts hang, and their scale
 * 16  float2      cosine and sine of the way they face
 * 24  ubyte4      block light, sky light, strength of the flash, marks for their shape
 * 28  uint        ticks for what shines, the part of a tick in the upper half
 * 32  ubyte4 x 2  color of their shape and of its edge
 * 40  uint        the first of their parts
 * 44  float       the height their edge grows around
 * 48  float x 2   the ground for the edge of their shape and for the shape itself, as in {@link Boxes}, and two empty ones
 * a part, {@link #PART} bytes: float4 where it hangs, float4 how it is turned around x y z, both with an empty end
 * a list: a box in the lower 16 bits, a person in the upper
 * </pre>
 */
public final class People {
    public static final int STILL = 64, PERSON = 64, PART = 32, MOST = 1 << 16;
    private static final int STILL_INTS = STILL / 4, PERSON_INTS = PERSON / 4;

    /**
     * Where somebody's boxes lie: solid ones first, then those with solid sides only, with both kinds of sides, with holes on all they have, those that shine, and those of
     * the shape.
     */
    public static final class Place {
        /** The table it lies in, and whether what lies there is still true. */
        int at, room, written = -1, age = -1;
        int solid, plain, both, holes, shines, shape;
        int open() { return plain + both + holes; }
    }

    /** One list of a frame. */
    public static final class Pairs {
        int[] data = new int[1024];
        int end;
        public int count() { return end; }
        void add(int first, int many, int person) {
            if (end + many > data.length) data = Arrays.copyOf(data, Math.max(end + many, end * 2));
            for (int i = 0, pair = first | person << 16; i < many; i++) data[end + i] = pair + i;
            end += many;
        }
        public void write(IntBuffer to) { to.put(data, 0, end); }
    }

    private ByteBuffer still = room(1024 * STILL);
    private IntBuffer stills = still.asIntBuffer();
    private int boxes, age, dirtyFrom = Integer.MAX_VALUE, dirtyTo;
    private int[] persons = new int[128 * PERSON_INTS];
    private float[] parts = new float[1024 * 8];
    private int many, turned;
    /** solid: from outside only the three sides toward the eye. sides: the sides without a hole. open: the sides with one, or all of a box where nobody tells sides apart. */
    public final Pairs solid = new Pairs(), sides = new Pairs(), open = new Pairs(), shines = new Pairs(), shape = new Pairs();

    private static ByteBuffer room(int bytes) { return ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN); }

    public void begin() { many = turned = solid.end = sides.end = open.end = shines.end = shape.end = 0; }

    /** Everybody has to be written again. */
    public void clear() { boxes = 0; age++; dirtyFrom = Integer.MAX_VALUE; dirtyTo = 0; }

    public boolean known(Place p) { return p.age == age; }
    public static void forget(Place p) { p.age = -1; }

    /** Now {@link #box} has to be called for each of these, in this order. False when there is no room in this frame. */
    public boolean write(Place p, int solid, int plain, int both, int holes, int shines, int shape) {
        int all = solid + plain + both + holes + shines + shape;
        // Who changes often keeps their place, only its age says that it is old.
        if (p.room < all || p.written != age) {
            if (boxes + all > MOST) return false;
            p.at = boxes;
            p.room = all;
            p.written = age;
            boxes += all;
            if (still.capacity() < boxes * STILL) {
                ByteBuffer more = room(Math.max(boxes, still.capacity() / STILL * 2) * STILL);
                still.clear();
                more.put(still).clear();
                still = more;
                stills = still.asIntBuffer();
            }
        }
        p.solid = solid; p.plain = plain; p.both = both; p.holes = holes; p.shines = shines; p.shape = shape;
        p.age = age;
        next = p.at;
        dirtyFrom = Math.min(dirtyFrom, p.at);
        dirtyTo = Math.max(dirtyTo, p.at + all);
        return true;
    }

    private int next;

    public void box(Shape s, float movedX, float movedY, float movedZ, int slot, int texels, int color, int part, int marks, boolean flash, int turn, int solidSides, int openSides) {
        int i = next++ * STILL_INTS;
        IntBuffer d = stills;
        d.put(i, bits(s.x)).put(i + 1, bits(s.y)).put(i + 2, bits(s.z)).put(i + 3, bits(s.w)).put(i + 4, bits(s.h)).put(i + 5, bits(s.d));
        d.put(i + 6, bits(movedX)).put(i + 7, bits(movedY)).put(i + 8, bits(movedZ));
        d.put(i + 9, slot).put(i + 10, s.texture).put(i + 11, s.size | turn << 24).put(i + 12, texels).put(i + 13, color).put(i + 14, part | marks << 8 | (flash ? 255 << 16 : 0)).put(i + 15, solidSides | openSides << 8);
    }

    private static int bits(float value) { return Float.floatToRawIntBits(value); }

    /** Somebody of this frame; {@link #part} for each of their parts comes next. near: the eye could be inside one of their boxes, so all sides are drawn. apart: whoever draws has a way for solid boxes; bySide: and tells sides apart. */
    public void person(Place p, float x, float y, float z, float scale, float yaw, float middle, int state, int ticks, int fill, int edge, float ground, float inner, boolean whole, boolean near, boolean apart, boolean bySide, boolean shaped) {
        int i = many * PERSON_INTS;
        if (i == persons.length) persons = Arrays.copyOf(persons, i * 2);
        int[] d = persons;
        float turn = (180 - yaw) * (float) (Math.PI / 180);
        d[i] = bits(x); d[i + 1] = bits(y); d[i + 2] = bits(z); d[i + 3] = bits(scale);
        d[i + 4] = bits(Pose.cos(turn)); d[i + 5] = bits(Pose.sin(turn));
        d[i + 6] = state; d[i + 7] = ticks; d[i + 8] = fill; d[i + 9] = edge; d[i + 10] = turned; d[i + 11] = bits(middle); d[i + 12] = bits(ground); d[i + 13] = bits(inner);
        if (whole) {
            if (apart && bySide) {
                (near ? sides : solid).add(p.at, p.solid, many);
                sides.add(p.at + p.solid, p.plain + p.both, many);
                open.add(p.at + p.solid + p.plain, p.both + p.holes, many);
            } else if (apart && !near) {
                solid.add(p.at, p.solid, many);
                open.add(p.at + p.solid, p.open(), many);
            } else open.add(p.at, p.solid + p.open(), many);
            shines.add(p.at + p.solid + p.open(), p.shines, many);
        }
        if (shaped) shape.add(p.at + p.solid + p.open() + p.shines, p.shape, many);
        many++;
    }

    public void part(float x, float y, float z, float ax, float ay, float az) {
        int i = turned++ * 8;
        if (i == parts.length) parts = Arrays.copyOf(parts, i * 2);
        float[] d = parts;
        d[i] = x; d[i + 1] = y; d[i + 2] = z; d[i + 4] = ax; d[i + 5] = ay; d[i + 6] = az;
    }

    /** Another one fits into the lists. */
    public boolean fits() { return many < MOST; }
    public int count() { return many; }
    public int parts() { return turned; }
    public void persons(IntBuffer to) { to.put(persons, 0, many * PERSON_INTS); }
    public void parts(java.nio.FloatBuffer to) { to.put(parts, 0, turned * 8); }

    /** Room for all boxes that stay, in bytes. */
    public int size() { return still.capacity(); }
    /** All of them, for a new buffer. */
    public ByteBuffer all() { return part(0, boxes); }
    /** Where what changed since the last {@link #sent} begins, in bytes; {@link #changes} is empty when nothing did. */
    public int from() { return dirtyFrom * STILL; }
    public ByteBuffer changes() { return dirtyTo <= dirtyFrom ? part(0, 0) : part(dirtyFrom, dirtyTo); }
    public void sent() { dirtyFrom = Integer.MAX_VALUE; dirtyTo = 0; }

    private ByteBuffer part(int from, int to) {
        still.clear();
        still.limit(to * STILL).position(from * STILL);
        return still;
    }
}
