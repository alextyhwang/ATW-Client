package com.atw.optimalzone.map;

/** The coordinates below the map, "12.5, 64.0, -3.1". Written anew only when one of them has changed. */
public final class MapPosition {
    private final long[] shown = {Long.MIN_VALUE, 0, 0};
    private String text = "";

    /** Whether the text is another one now. */
    public boolean at(double x, double y, double z) {
        long a = Math.round(x * 10), b = Math.round(y * 10), c = Math.round(z * 10);
        if (a == shown[0] && b == shown[1] && c == shown[2]) return false;
        shown[0] = a;
        shown[1] = b;
        shown[2] = c;
        StringBuilder all = new StringBuilder(24);
        for (int i = 0; i < 3; i++) {
            if (i > 0) all.append(", ");
            if (shown[i] < 0) all.append('-');
            all.append(Math.abs(shown[i]) / 10).append('.').append(Math.abs(shown[i]) % 10);
        }
        text = all.toString();
        return true;
    }

    @Override public String toString() { return text; }
}
