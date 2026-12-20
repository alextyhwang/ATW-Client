package com.atw.audiofollow;

/**
 * Pure decision logic, no game or OpenAL classes: tick throttling, signal-file
 * change detection and the reload debounce. Not thread-safe; the game calls it
 * only from the client thread.
 */
public final class ReloadPolicy {
    public static final int CHECK_INTERVAL_TICKS = 5;
    public static final long DEBOUNCE_NANOS = 3_000_000_000L;

    public static final String REASON_SIGNAL = "default output changed (AirSwitch signal)";
    public static final String REASON_LOST = "OpenAL device disconnected";

    private int tickCounter;
    private long lastSignalMtime;
    private boolean signalPending;
    private boolean everReloaded;
    private long lastReloadNanos;

    /**
     * @param initialSignalMtime mtime of the signal file at startup (0 when it is missing);
     *                           an existing file is recorded as seen, never acted on.
     */
    public ReloadPolicy(long initialSignalMtime) {
        this.lastSignalMtime = Math.max(0L, initialSignalMtime);
    }

    /** Called every client tick; true once every {@link #CHECK_INTERVAL_TICKS} ticks. */
    public boolean tick() {
        if (++tickCounter < CHECK_INTERVAL_TICKS) return false;
        tickCounter = 0;
        return true;
    }

    /** Whether a reload would be allowed now; also used to skip device queries mid-reload. */
    public boolean canReload(long nowNanos) {
        return !everReloaded || nowNanos - lastReloadNanos >= DEBOUNCE_NANOS;
    }

    /**
     * Feed one check's observations. A newer signal mtime stays pending until the
     * debounce window allows a reload, so a switch made right after another one
     * is not lost.
     *
     * @param signalMtime current mtime of the signal file, 0 when missing
     * @param deviceLost  whether OpenAL reported ALC_CONNECTED == 0 this check
     * @return the reload reason, or null when nothing should happen now
     */
    public String check(long nowNanos, long signalMtime, boolean deviceLost) {
        if (signalMtime > lastSignalMtime) {
            lastSignalMtime = signalMtime;
            signalPending = true;
        }
        if (!signalPending && !deviceLost) return null;
        if (!canReload(nowNanos)) return null;
        String reason = signalPending && deviceLost ? REASON_SIGNAL + "; " + REASON_LOST
                : signalPending ? REASON_SIGNAL : REASON_LOST;
        signalPending = false;
        everReloaded = true;
        lastReloadNanos = nowNanos;
        return reason;
    }

    long lastSignalMtime() { return lastSignalMtime; }
    boolean signalPending() { return signalPending; }
}
