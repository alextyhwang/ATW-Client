package com.atw.optimalzone.map;

/** Shared unit circle for expanded terrain, background, border and base zones. */
public final class MinimapCircle {
    public static final int SEGMENTS = 128;
    private static final float[] X = new float[SEGMENTS + 1];
    private static final float[] Y = new float[SEGMENTS + 1];

    static {
        for (int i = 0; i < SEGMENTS; i++) {
            double angle = 2.0D * Math.PI * i / SEGMENTS;
            X[i] = (float) Math.cos(angle);
            Y[i] = (float) Math.sin(angle);
        }
        X[SEGMENTS] = X[0];
        Y[SEGMENTS] = Y[0];
    }

    private MinimapCircle() {}

    public static float x(int segment) {
        return X[segment];
    }

    public static float y(int segment) {
        return Y[segment];
    }
}
