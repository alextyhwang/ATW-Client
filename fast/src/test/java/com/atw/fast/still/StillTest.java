package com.atw.fast.still;

import java.nio.ByteBuffer;

/** Java's assertions have to be on. */
public final class StillTest {
    /** As the OpenGL books have them: column vectors, the new matrix on the right. */
    private static double[][] times(double[][] m, double[][] n) {
        double[][] r = new double[4][4];
        for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) for (int k = 0; k < 4; k++) r[i][j] += m[i][k] * n[k][j];
        return r;
    }

    private static double[][] turn(double angle, double x, double y, double z) {
        double c = Math.cos(angle), s = Math.sin(angle), k = 1 - c;
        return new double[][]{{x * x * k + c, x * y * k - z * s, x * z * k + y * s, 0}, {y * x * k + z * s, y * y * k + c, y * z * k - x * s, 0}, {x * z * k - y * s, y * z * k + x * s, z * z * k + c, 0}, {0, 0, 0, 1}};
    }

    public static void main(String[] args) {
        java.util.Random random = new java.util.Random(5);
        for (int round = 0; round < 500; round++) {
            Pose pose = new Pose();
            double[][] gl = {{1, 0, 0, 0}, {0, 1, 0, 0}, {0, 0, 1, 0}, {0, 0, 0, 1}};
            for (int step = 0; step < 6; step++) {
                double a = random.nextDouble() * 6 - 3, b = random.nextDouble() * 4 - 2, c = random.nextDouble() * 4 - 2;
                switch (random.nextInt(5)) {
                    case 0: pose.move(a, b, c); gl = times(gl, new double[][]{{1, 0, 0, a}, {0, 1, 0, b}, {0, 0, 1, c}, {0, 0, 0, 1}}); break;
                    case 1: pose.size(0.7, -0.7, -0.7); gl = times(gl, new double[][]{{0.7, 0, 0, 0}, {0, -0.7, 0, 0}, {0, 0, -0.7, 0}, {0, 0, 0, 1}}); break;
                    case 2: pose.turnX(a); gl = times(gl, turn(a, 1, 0, 0)); break;
                    case 3: pose.turnY(a); gl = times(gl, turn(a, 0, 1, 0)); break;
                    default: pose.turnZ(a); gl = times(gl, turn(a, 0, 0, 1));
                }
            }
            double x = random.nextDouble(), y = random.nextDouble(), z = random.nextDouble();
            assert Math.abs(pose.x(x, y, z) - (gl[0][0] * x + gl[0][1] * y + gl[0][2] * z + gl[0][3])) < 1e-9;
            assert Math.abs(pose.y(x, y, z) - (gl[1][0] * x + gl[1][1] * y + gl[1][2] * z + gl[1][3])) < 1e-9;
            assert Math.abs(pose.z(x, y, z) - (gl[2][0] * x + gl[2][1] * y + gl[2][2] * z + gl[2][3])) < 1e-9;
            assert Math.abs(pose.copy().move(1, 2, 3).x(0, 0, 0) - pose.x(1, 2, 3)) < 1e-9;
        }
        // Up is as bright as it gets, down gets only what is everywhere.
        assert new Pose().shade(0, 1, 0, 1) == 1 && new Pose().shade(0, -1, 0, 1) == 0.4F;
        assert new Pose().size(0.5, -0.5, -0.5).shade(0, -1, 0, 1) == 1;
        assert Pen.gray(1) == -1 && Pen.shaded(0xFF804020, 0.5F) == 0xFF402010;

        QuadBank bank = new QuadBank();
        Pen pen = new Pen();
        int[] first = new int[300];
        for (int i = 0; i < 300; i++) {
            pen.begin(i);
            for (int c = 0; c < 4 * (1 + i % 7); c++) pen.corner(new Pose(), i, c, 0, 0, 0, i);
            first[i] = bank.put(pen.quads(), pen.count());
        }
        int at = bank.generation();
        assert at > 0;
        ByteBuffer all = bank.all();
        for (int i = 0; i < 300; i++) for (int c = 0; c < 4 * (1 + i % 7); c++) assert all.getFloat(first[i] * QuadBank.BYTES + c * 28) == i && all.getFloat(first[i] * QuadBank.BYTES + c * 28 + 4) == c;
        assert bank.changed() == null;
        bank.free(first[10], 4);
        pen.begin(7);
        for (int c = 0; c < 16; c++) pen.corner(new Pose(), -1, 0, 0, 0, 0, 0);
        assert bank.put(pen.quads(), 4) == first[10] && bank.generation() == at;
        ByteBuffer part = bank.changed();
        assert part.position() == first[10] * QuadBank.BYTES && part.remaining() == 4 * QuadBank.BYTES && part.getFloat(part.position()) == -1;
        // After only the first quads were sent, there is still room behind them.
        QuadBank next = new QuadBank();
        next.put(pen.quads(), 1);
        assert next.changed().limit() == QuadBank.BYTES;
        for (int i = 0; i < 60; i++) next.put(pen.quads(), 4);
        next.changed();
        assert next.put(pen.quads(), 4) >= 240;
    }
}
