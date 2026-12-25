package com.atw.optimalzone.crowd;

import net.minecraft.entity.EntityLivingBase;
import org.lwjgl.BufferUtils;

import java.nio.IntBuffer;

/** What a shader pack draws at once: corners of the crowd that lie in {@link Packed}'s buffer, all with the same texture and for the same kind of living thing. */
final class PackPiece {
    /** Skins and armor; things in hands and on heads; and the moving picture on each, only where the depth is the same and added to it, with its u v already moved. */
    static final int BODY = 0, THING = 1, BODY_SHINE = 2, THING_SHINE = 3;

    int kind, texture;
    /** One of them, for OptiFine's number of its kind. */
    EntityLivingBase who;
    /** Hit a moment ago: the red of a hit lies over these. */
    boolean red;
    /** The game mixes these with what is behind them, by their alpha. */
    boolean mixed;
    /** For glMultiDrawArrays with quads: where each run begins and how many corners it has. */
    IntBuffer first = BufferUtils.createIntBuffer(64), count = BufferUtils.createIntBuffer(64);

    void start(int kind, int texture, EntityLivingBase who, boolean red, boolean mixed) {
        this.kind = kind;
        this.texture = texture;
        this.who = who;
        this.red = red;
        this.mixed = mixed;
        first.clear();
        count.clear();
    }

    boolean is(int kind, Class<?> of, boolean red, boolean mixed) { return this.kind == kind && who.getClass() == of && this.red == red && this.mixed == mixed; }

    void run(int from, int corners) {
        int last = first.position() - 1;
        if (last >= 0 && first.get(last) + count.get(last) == from) { count.put(last, count.get(last) + corners); return; }
        if (!first.hasRemaining()) { first = larger(first); count = larger(count); }
        first.put(from);
        count.put(corners);
    }

    private static IntBuffer larger(IntBuffer of) {
        IntBuffer more = BufferUtils.createIntBuffer(of.capacity() * 2);
        of.flip();
        return more.put(of);
    }

    void end() { first.flip(); count.flip(); }
}
