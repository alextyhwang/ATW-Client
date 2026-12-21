package com.atw.levelhead;

import java.util.function.BooleanSupplier;

/** Render-thread only. FrameTimer is a ring, so also compare the client tick. */
final class WaitingRoomFrame {
    private Object sidebar;
    private int tick, frame;
    private boolean waiting;

    boolean check(Object objective, int playerTick, int frameIndex, BooleanSupplier read) {
        if (objective == null) {
            clear();
            return false;
        }
        if (sidebar != objective || tick != playerTick || frame != frameIndex) {
            waiting = read.getAsBoolean();
            sidebar = objective;
            tick = playerTick;
            frame = frameIndex;
        }
        return waiting;
    }

    void clear() {
        sidebar = null;
    }
}
