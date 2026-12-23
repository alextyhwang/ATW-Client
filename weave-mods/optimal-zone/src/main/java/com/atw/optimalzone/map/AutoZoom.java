package com.atw.optimalzone.map;

/** The small map moves closer while other players are near, and eases from one zoom to the next. */
public final class AutoZoom {
    /** Players count from the first distance on, and are let go at the second. In blocks. */
    public static final double ENTER = 28, EXIT = 36;
    /** This many near players are a crowd. */
    public static final int CROWD = 3;
    private static final double USUAL = 1.5, NEARBY = 1, CROWDED = 0.75;
    private static final int CHECK_TICKS = 5, EXIT_CHECKS = 8;
    private static final double RESPONSE = 6.5;
    private double shown = USUAL;
    private long lastNanos;
    private int countdown, clearChecks, tier;

    public void reset() {
        tier = countdown = clearChecks = 0;
        shown = USUAL;
        lastNanos = 0;
    }

    /** Once per tick. True when update wants to know who is near. */
    public boolean due() {
        if (countdown > 0) {
            countdown--;
            return false;
        }
        countdown = CHECK_TICKS - 1;
        return true;
    }

    /** How many players are within ENTER and within EXIT. */
    public void update(int entered, int around) {
        if (tier(entered) > tier) {
            tier = tier(entered);
            clearChecks = 0;
        } else if (tier(around) >= tier) {
            clearChecks = 0;
        } else if (++clearChecks >= EXIT_CHECKS) {
            tier = tier(around);
            clearChecks = 0;
        }
    }

    private static int tier(int players) {
        return players >= CROWD ? 2 : players > 0 ? 1 : 0;
    }

    /** Blocks per map pixel when the player has not chosen a zoom. */
    public double wanted() {
        return tier == 2 ? CROWDED : tier == 1 ? NEARBY : USUAL;
    }

    /** What the last frame showed. */
    public double shown() {
        return shown;
    }

    /** Eases towards target. Once per frame. */
    public double step(double target, long nowNanos) {
        double seconds = lastNanos == 0 ? 0 : (nowNanos - lastNanos) / 1e9;
        lastNanos = nowNanos;
        if (seconds > 0 && shown != target) {
            shown += (target - shown) * (1 - Math.exp(-RESPONSE * seconds));
            if (Math.abs(target - shown) < 0.0001) shown = target;
        }
        return shown;
    }
}
