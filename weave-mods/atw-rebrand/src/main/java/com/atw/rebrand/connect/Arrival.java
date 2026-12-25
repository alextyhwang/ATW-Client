package com.atw.rebrand.connect;

import java.util.function.LongSupplier;

/**
 * When a join that nobody sees may be shown: the player stands in the world and what is in front of them is drawn, or anything at all is not as
 * it should be. Asked once a tick; the first answer other than WAITING is the last one. No Minecraft in here.
 */
public final class Arrival {
    /** What the game shows now: a screen on the way to the world, no screen and a world, or anything else. */
    public enum Now { CONNECTING, WORLD, OTHER }

    /** THERE: in the world. SHOW: the player has to see the game as it is. */
    public enum Answer { WAITING, THERE, SHOW }

    /**
     * Milliseconds: for the whole way; in a world until what is there has to do; and without a new chunk until no more are expected.
     * A picture has to stay complete for two ticks, so that it was on the screen once.
     */
    static final long LIMIT = 20_000, ENOUGH = 2_500, QUIET = 200;

    private final LongSupplier clock;
    private final long began;
    private long placed = -1, grew;
    private int chunks, complete;
    private Answer answer = Answer.WAITING;

    public Arrival() { this(() -> System.nanoTime() / 1_000_000); }

    Arrival(LongSupplier millis) {
        clock = millis;
        began = millis.getAsLong();
    }

    /**
     * @param chunks how many the server has sent
     * @param front  all of those the player looks at are among them
     * @param drawn  the renderer has nothing left to do for what can be seen
     */
    public Answer tick(Now now, int chunks, boolean front, boolean drawn) {
        if (answer != Answer.WAITING) return answer;
        long time = clock.getAsLong();
        if (now == Now.OTHER || time - began >= LIMIT) return answer = Answer.SHOW;
        if (now == Now.CONNECTING) {
            placed = -1;
            complete = 0;
            return answer;
        }
        if (placed < 0) placed = grew = time;
        if (chunks != this.chunks) grew = time;
        this.chunks = chunks;
        // Around a lobby is nothing, and of nothing no chunk is sent. Then it is all there when no more come.
        complete = chunks > 0 && drawn && (front || time - grew >= QUIET) ? complete + 1 : 0;
        if (complete >= 2) return answer = Answer.THERE;
        // An empty world, as the one Hypixel puts players in who are nowhere else.
        if (time - placed >= ENOUGH) answer = chunks > 0 ? Answer.THERE : Answer.SHOW;
        return answer;
    }
}
