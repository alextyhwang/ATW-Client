package com.atw.renderboost.ground;

import java.util.Arrays;
import java.util.concurrent.locks.LockSupport;

/**
 * Which pieces of ground a straight look from the camera can reach at all. Caves are so connected that some winding way leads to nearly all of them.
 *
 * For each piece it is kept which looks come through all openings before it, as the least and the most slope between each two directions. An opening none of
 * them goes through ends the way. The answer holds for the camera anywhere within a block of where it was asked for.
 *
 * A helper works it out beside the frame. Until it is done, the larger answer of {@link GroundSearch} counts: too much is right, too little never is.
 */
final class StraightLooks {
    /**
     * So far, in blocks and in each direction, the camera may be from where the answer was asked for; from where on the next one is asked for; and what is left
     * open: the first, a walking player's sway, and plants that stand out of their piece.
     */
    static final double FREE = 1, NEXT = 0.5;
    static final float ROOM = 2;
    private static final int HIGH = 16;
    private static final int[] X = {0, 0, 0, 0, -1, 1}, Y = {-1, 1, 0, 0, 0, 0}, Z = {0, 0, -1, 1, 0, 0};
    /** All ways through a piece nobody knows. */
    static final long ANY = (1L << 36) - 1;

    /** What the helper needs to know. Places are counted from the camera's piece, the height from the bottom of the world. */
    static final class Question {
        double x, y, z;
        int centerX, centerY, centerZ, reach;
        /** The highest level that holds anything. What goes up beyond it does not come back. */
        int top = HIGH - 1;
        /** The ways through each piece, six rows of six bits. */
        long[] ways = {};
        /** Changes when a way through the ground opens. */
        int world;

        int wide() { return reach * 2 + 1; }
        int place(int dx, int y, int dz) { return ((dz + reach) * wide() + dx + reach) << 4 | y; }
    }

    static final class Answer {
        final double x, y, z;
        final int world;
        private final int fromX, fromZ, wide, top;
        private final boolean[] seen;

        Answer(Question asked, int top, boolean[] seen) {
            this.top = top;
            x = asked.x;
            y = asked.y;
            z = asked.z;
            world = asked.world;
            fromX = asked.centerX - asked.reach;
            fromZ = asked.centerZ - asked.reach;
            wide = asked.wide();
            this.seen = seen;
        }

        double far(double toX, double toY, double toZ) { return Math.max(Math.max(Math.abs(toX - x), Math.abs(toY - y)), Math.abs(toZ - z)); }

        /** Beyond what was asked for the answer is yes: somebody may build higher up meanwhile. */
        boolean sees(int pieceX, int y, int pieceZ) {
            int column = pieceX - fromX, row = pieceZ - fromZ;
            return y > top || column < 0 || column >= wide || row < 0 || row >= wide || seen[(row * wide + column) << 4 | y];
        }
    }

    // ---- The game's thread ----

    private static volatile Question asked;
    private static volatile Answer answer;
    private static Thread helper;
    private static Question spare = new Question();
    /** For tests: answers, and the time they took. */
    static volatile long answers, took;

    private StraightLooks() {}

    /** The newest answer, if it holds for this camera and this world. */
    static Answer now(double x, double y, double z, int world) {
        Answer is = answer;
        return is != null && is.world == world && is.far(x, y, z) <= FREE ? is : null;
    }

    static boolean busy() { return asked != null; }

    /** A question to fill in, or null while the helper works. */
    static Question question(int reach) {
        if (asked != null) return null;
        Question one = spare;
        one.reach = reach;
        int size = one.wide() * one.wide() * HIGH;
        if (one.ways.length != size) one.ways = new long[size];
        return one;
    }

    static void ask(Question one) {
        if (helper == null) {
            helper = new Thread(StraightLooks::work, "ATW Straight Looks");
            helper.setDaemon(true);
            helper.setPriority(Thread.NORM_PRIORITY - 1);
            helper.start();
        }
        asked = one;
        LockSupport.unpark(helper);
    }

    static void forget() { answer = null; }

    // ---- The helper ----

    private static void work() {
        StraightLooks looks = new StraightLooks();
        while (true) {
            Question one = asked;
            if (one == null) { LockSupport.park(asked); continue; }
            long began = System.nanoTime();
            try { answer = looks.find(one); }
            catch (RuntimeException other) {
                System.out.println("[ATW Render Boost] Straight looks are off: " + other);
                GroundSearch.narrow = false;
            }
            took += System.nanoTime() - began;
            answers++;
            asked = null;
        }
    }

    private float[] looks = {};
    private byte[] entered = {};
    private boolean[] waits = {};
    private int[] line = {};
    private final float[] through = new float[6];
    private Question one;

    Answer find(Question question) {
        one = question;
        int size = question.ways.length, wide = question.wide(), reach = question.reach;
        if (entered.length != size) {
            entered = new byte[size];
            waits = new boolean[size];
            line = new int[size];
            looks = new float[size * 6];
        }
        Arrays.fill(entered, (byte) 0);
        Arrays.fill(waits, false);
        boolean[] seen = new boolean[size];
        // The camera may be in any of these pieces before the next answer is there.
        int westmost = piece(question.x - ROOM) - question.centerX, eastmost = piece(question.x + ROOM) - question.centerX, lowest = Math.max(0, piece(question.y - ROOM)),
                highest = Math.min(HIGH - 1, piece(question.y + ROOM)), northmost = piece(question.z - ROOM) - question.centerZ, southmost = piece(question.z + ROOM) - question.centerZ;
        int top = Math.max(question.top, highest), head = 0, waiting = 0, steps = 0;
        for (int dz = northmost; dz <= southmost; dz++) for (int dx = westmost; dx <= eastmost; dx++) for (int y = lowest; y <= highest; y++) {
            int node = question.place(dx, y, dz);
            seen[node] = waits[node] = true;
            for (int i = 0; i < 6; i++) looks[node * 6 + i] = i % 2 == 0 ? 0 : Float.POSITIVE_INFINITY;
            line[waiting++] = node;
        }
        while (waiting > 0) {
            int node = line[head];
            head = head + 1 == size ? 0 : head + 1;
            waiting--;
            waits[node] = false;
            // Nothing comes back to a piece once all before it are done, except beside the first ones. So this only ends what should not be.
            if (++steps > size * 20) { Arrays.fill(seen, true); break; }
            int y = node & 15, row = node >> 4, dx = row % wide - reach, dz = row / wide - reach;
            boolean first = dx >= westmost && dx <= eastmost && dz >= northmost && dz <= southmost && y >= lowest && y <= highest;
            // Only away from the camera, as a look does.
            int out = (y <= highest ? 1 : 0) | (y >= lowest ? 2 : 0) | (dz <= southmost ? 4 : 0) | (dz >= northmost ? 8 : 0) | (dx <= eastmost ? 16 : 0) | (dx >= westmost ? 32 : 0);
            if (!first) out &= GroundSearch.through(question.ways[node], entered[node]);
            for (; out != 0; out &= out - 1) {
                int face = Integer.numberOfTrailingZeros(out), nx = dx + X[face], ny = y + Y[face], nz = dz + Z[face];
                if (ny < 0 || ny > top || nx < -reach || nx > reach || nz < -reach || nz > reach || !passes(node, face, dx, y, dz)) continue;
                int next = question.place(nx, ny, nz);
                boolean more = join(next, !seen[next]);
                int faces = entered[next] | 1 << (face ^ 1);
                if (faces != entered[next]) { entered[next] = (byte) faces; more = true; }
                seen[next] = true;
                if (!more || waits[next]) continue;
                waits[next] = true;
                line[(head + waiting++) % size] = next;
            }
        }
        return new Answer(question, top, seen);
    }

    private static int piece(double at) { return (int) Math.floor(at / 16); }

    /** Which looks go on through this face of the piece. False: none, so what lies behind it is not seen through it. */
    private boolean passes(int node, int face, int dx, int y, int dz) {
        double west = ((one.centerX + dx) << 4) - one.x, down = (y << 4) - one.y, north = ((one.centerZ + dz) << 4) - one.z;
        float xLow = least(west), xHigh = most(west), yLow = least(down), yHigh = most(down), zLow = least(north), zHigh = most(north);
        double at = Math.abs(face == 0 ? down : face == 1 ? down + 16 : face == 2 ? north : face == 3 ? north + 16 : face == 4 ? west : west + 16);
        float near = (float) Math.max(0, at - ROOM), far = (float) at + ROOM;
        if (face >= 4) { xLow = near; xHigh = far; } else if (face >= 2) { zLow = near; zHigh = far; } else { yLow = near; yHigh = far; }
        int from = node * 6;
        return slope(0, from, yLow, yHigh, xLow, xHigh) && slope(2, from, zLow, zHigh, xLow, xHigh) && slope(4, from, zLow, zHigh, yLow, yHigh);
    }

    private boolean slope(int which, int from, float upLow, float upHigh, float alongLow, float alongHigh) {
        float low = Math.max(looks[from + which], upLow / alongHigh * 0.9999F), high = Math.min(looks[from + which + 1], alongLow <= 0 ? Float.POSITIVE_INFINITY : upHigh / alongLow * 1.0001F);
        through[which] = low;
        through[which + 1] = high;
        return low <= high;
    }

    /** How near and how far 16 blocks from here on are, without a sign, wherever the camera stands within its room. */
    private static float least(double from) { return from <= 0 && from >= -16 ? 0 : (float) Math.max(0, Math.min(Math.abs(from), Math.abs(from + 16)) - ROOM); }
    private static float most(double from) { return (float) Math.max(Math.abs(from), Math.abs(from + 16)) + ROOM; }

    /** True when looks reach this piece that did not before. */
    private boolean join(int next, boolean fresh) {
        int at = next * 6;
        if (fresh) { System.arraycopy(through, 0, looks, at, 6); return true; }
        boolean more = false;
        for (int i = 0; i < 6; i += 2) {
            if (through[i] < looks[at + i]) { looks[at + i] = through[i]; more = true; }
            if (through[i + 1] > looks[at + i + 1]) { looks[at + i + 1] = through[i + 1]; more = true; }
        }
        return more;
    }
}
