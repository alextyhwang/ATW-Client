package com.atw.fast.still;

/** A place and a turn, put together step by step as OpenGL's old matrices are. The last step works first. */
public final class Pose {
    private double a = 1, b, c, x, d, e = 1, f, y, g, h, i = 1, z;

    public Pose copy() {
        Pose p = new Pose();
        p.a = a; p.b = b; p.c = c; p.x = x; p.d = d; p.e = e; p.f = f; p.y = y; p.g = g; p.h = h; p.i = i; p.z = z;
        return p;
    }

    public Pose move(double mx, double my, double mz) {
        x += a * mx + b * my + c * mz;
        y += d * mx + e * my + f * mz;
        z += g * mx + h * my + i * mz;
        return this;
    }

    public Pose size(double sx, double sy, double sz) {
        a *= sx; d *= sx; g *= sx;
        b *= sy; e *= sy; h *= sy;
        c *= sz; f *= sz; i *= sz;
        return this;
    }

    /** About the x axis, in radians. */
    public Pose turnX(double by) {
        double cos = Math.cos(by), sin = Math.sin(by), k;
        k = b; b = k * cos + c * sin; c = c * cos - k * sin;
        k = e; e = k * cos + f * sin; f = f * cos - k * sin;
        k = h; h = k * cos + i * sin; i = i * cos - k * sin;
        return this;
    }

    public Pose turnY(double by) {
        double cos = Math.cos(by), sin = Math.sin(by), k;
        k = a; a = k * cos - c * sin; c = c * cos + k * sin;
        k = d; d = k * cos - f * sin; f = f * cos + k * sin;
        k = g; g = k * cos - i * sin; i = i * cos + k * sin;
        return this;
    }

    public Pose turnZ(double by) {
        double cos = Math.cos(by), sin = Math.sin(by), k;
        k = a; a = k * cos + b * sin; b = b * cos - k * sin;
        k = d; d = k * cos + e * sin; e = e * cos - k * sin;
        k = g; g = k * cos + h * sin; h = h * cos - k * sin;
        return this;
    }

    public double x(double px, double py, double pz) { return a * px + b * py + c * pz + x; }
    public double y(double px, double py, double pz) { return d * px + e * py + f * pz + y; }
    public double z(double px, double py, double pz) { return g * px + h * py + i * pz + z; }

    /**
     * How bright Minecraft's two lamps make a side that looks this way: 0 to 1. For poses that are as large in every direction, which all of these are. LENGTH is that of
     * the direction once OpenGL has scaled it back.
     */
    public float shade(double nx, double ny, double nz, double length) {
        double wx = a * nx + b * ny + c * nz, wy = d * nx + e * ny + f * nz, wz = g * nx + h * ny + i * nz, long1 = Math.sqrt(wx * wx + wy * wy + wz * wz);
        if (long1 == 0) return 0.4F;
        double k = length / long1 / LAMP;
        double one = (0.2F * wx + wy - 0.7F * wz) * k, two = (-0.2F * wx + wy + 0.7F * wz) * k;
        return (float) Math.min(1, 0.4F + 0.6F * Math.max(0, one) + 0.6F * Math.max(0, two));
    }

    private static final double LAMP = Math.sqrt(0.2F * 0.2F + 1 + 0.7F * 0.7F);
}
