package com.atw.optimalzone.map;

/** Steps of the zoom from the wheel. A trackpad sends many small amounts, which would otherwise be a step each. */
public final class MapWheel {
    private static final int NOTCH = 120;
    private static final long QUIET = 250_000_000L;
    private int rest;
    private long last;
    private boolean begun;

    /** 1 for closer, -1 for farther, 0 for nothing yet. now in nanoseconds. */
    public int step(int amount, long now) {
        if (amount == 0) return 0;
        boolean first = !begun || now - last > QUIET;
        begun = true;
        last = now;
        if (first || rest * (long) amount < 0) rest = 0;
        // Slow notches on the Mac are small too, but each comes alone.
        if (Math.abs(amount) >= NOTCH || first) return Integer.signum(amount);
        rest += amount;
        if (Math.abs(rest) < NOTCH * 2) return 0;
        rest = 0;
        return Integer.signum(amount);
    }
}
