package com.atw.optimalzone.map;

/**
 * Work of a tick that nobody waits for, in pieces of which each is whole in itself. A tick's own frame has the most to do, so the pieces come one by one in the frames after it.
 * Where the next tick comes before them it does what is left first, so each piece still happens once for each tick, however few frames there are.
 */
public final class AfterTick {
    private final Runnable[] pieces;
    private final int skip;
    private int next, wait;

    /** skip: how many calls of frame() pass first, one where the first still belongs to the tick's own frame. */
    public AfterTick(int skip, Runnable... pieces) {
        this.skip = skip;
        this.pieces = pieces;
        next = pieces.length;
    }

    /** In a tick, once what the pieces need is set. later is false for doing it all now. */
    public void begin(boolean later) {
        rest();
        next = 0;
        wait = skip;
        if (!later) rest();
    }

    /** Once in a frame. */
    public void frame() {
        if (wait > 0) wait--;
        else if (next < pieces.length) pieces[next++].run();
    }

    /** What is left, now: before anything changes that the pieces were set for. */
    public void rest() {
        while (next < pieces.length) pieces[next++].run();
    }

    /** The world they were for is gone. */
    public void forget() { next = pieces.length; }
}
