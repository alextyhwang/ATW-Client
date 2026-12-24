package com.atw.rebrand.connect;

import java.util.function.LongSupplier;

/**
 * One try to reach a server: how long nothing has happened, and whether it still counts. Once it is over it stays over,
 * whatever the network brings later. No Minecraft in here: 1.8.9 and the newer versions share it.
 */
public final class Attempt {
    /** Milliseconds without a sign of life until the screen says so, and until the attempt ends by itself. */
    public static final long SLOW = 8_000, LIMIT = 30_000;

    public enum State { WAITING, SLOW, TIMED_OUT, OVER }

    private final LongSupplier clock;
    private volatile long last;
    private volatile boolean over, accepted;
    private Runnable close;

    public Attempt() { this(() -> System.nanoTime() / 1_000_000); }

    Attempt(LongSupplier millis) {
        clock = millis;
        last = millis.getAsLong();
    }

    /** A step done or bytes from the server: the clock starts again. */
    public void progress() { last = clock.getAsLong(); }

    /** The server let us in. From here Minecraft's own limits count, as in a queue or while a resource pack loads. */
    public void accepted() { accepted = true; }

    public boolean over() { return over; }

    public State state() {
        if (over) return State.OVER;
        if (accepted) return State.WAITING;
        long quiet = clock.getAsLong() - last;
        return quiet >= LIMIT ? State.TIMED_OUT : quiet >= SLOW ? State.SLOW : State.WAITING;
    }

    /** Leaves the way to cut the connection. Cuts at once and says false when the attempt is already over. */
    public boolean opened(Runnable close) {
        synchronized (this) {
            if (!over) {
                this.close = close;
                return true;
            }
        }
        close.run();
        return false;
    }

    /** Ends the attempt and cuts its connection. False when it was over before. */
    public boolean end() {
        Runnable cut;
        synchronized (this) {
            if (over) return false;
            over = true;
            cut = close;
            close = null;
        }
        if (cut != null) cut.run();
        return true;
    }

    /** The world is there: the connection belongs to the game now and nothing here may cut it. False when the attempt was given up before. */
    public synchronized boolean joined() {
        accepted = true;
        close = null;
        return !over;
    }
}
