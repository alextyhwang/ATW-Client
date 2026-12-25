package com.atw.optimalzone.map;

import java.util.Arrays;

/**
 * The room or cave the player is in, as one floor per column: a flood of open space that starts at the player, stays below a cut
 * and stops at whatever stops a person. A cave that is not connected is never found, so the map cannot give it away.
 * Each pass begins at the player again, a few hundred columns per tick, and what it no longer finds is forgotten at its end.
 */
final class Slice {
    /** How far it looks, in blocks, and how far below the player. */
    static final int REACH = 122, DEEP = 32;
    /** So far it looks into another covered place once it was out under the sky: a porch, not the neighbour's rooms. */
    static final int PORCH = 6;
    /** The floor is further down than it looks. */
    static final int PIT = Short.MIN_VALUE + 1;
    private static final int SIZE = 256, MASK = SIZE - 1, BATCH = 16;
    private static final int[] AROUND_X = {1, -1, 0, 0}, AROUND_Z = {0, 0, 1, -1};
    private static final byte SKY = -1;

    /** Hears which columns look different now. */
    interface Changes {
        void at(int x, int z);
    }

    private final Changes changes;
    /** The pass that found the column last, zero for none, and which column of the world it is. */
    private final int[] found = new int[SIZE * SIZE], owner = new int[SIZE * SIZE];
    private final short[] floors = new short[SIZE * SIZE], roofs = new short[SIZE * SIZE];
    /** Steps since the sky, zero in the player's own room, or SKY. */
    private final byte[] steps = new byte[SIZE * SIZE];
    /**
     * A column comes twice at most: from outside, and then from the player's own room. That room is at the front and goes first. What was found under the sky and beyond it
     * waits at the back, from the end downwards, or a landscape in front of a door would keep the next room waiting.
     */
    private final int[] queue = new int[2 * SIZE * SIZE];
    private int head, tail, laterHead, laterTail, pass, before, centerX, centerZ, level, cut, lowest, runFloor, runRoof;
    private boolean running, swimming;

    Slice(Changes changes) {
        this.changes = changes;
    }

    void clear() {
        Arrays.fill(found, 0);
        running = false;
        head = tail = laterHead = laterTail = pass = before = 0;
        cut = Ground.NONE;
    }

    boolean running() {
        return running;
    }

    /** Whether one pass has ended since the last clear. */
    boolean whole() {
        return pass > 1 || pass == 1 && !running;
    }

    /** The player comes from elsewhere: what the passes until now found stays, but says nothing about the room they are in now. */
    void renew() {
        before = pass;
    }

    /** Whether a pass has begun since then. */
    boolean begun() {
        return pass > before;
    }

    /** Whether it knows the player's own room up to so many blocks away. It looks from the player outwards. */
    boolean knows(int blocks) {
        if (!begun()) return false;
        if (pass > before + 1 || !running) return true;
        if (head == tail) return true;
        int dx = x(queue[head]) - centerX, dz = z(queue[head]) - centerZ;
        return dx * dx + dz * dz > blocks * blocks;
    }

    /** Columns looked at in this pass, or the last. */
    int size() {
        return tail + laterTail;
    }

    int centerX() {
        return centerX;
    }

    int centerZ() {
        return centerZ;
    }

    int cut() {
        return cut;
    }

    boolean has(int x, int z) {
        int slot = slot(x, z);
        return found[slot] != 0 && owner[slot] == name(x, z);
    }

    /** The block to stand on, PIT, or NONE where the slice does not reach. */
    int floor(int x, int z) {
        return has(x, z) ? floors[slot(x, z)] : Ground.NONE;
    }

    boolean underSky(int x, int z) {
        return has(x, z) && steps[slot(x, z)] == SKY;
    }

    /**
     * A new pass from the player's place.
     *
     * @param level the height of the block their feet are in
     * @param cut   the highest block of the slice
     */
    void begin(Ground ground, int x, int level, int z, int cut) {
        if (!ground.loaded(x, z)) return;
        // Who wades sees the water. Only who is under it looks through it, to its ground.
        int y = start(ground, x, level, z, Ground.OPEN);
        boolean under = y == Ground.NONE;
        if (under) y = start(ground, x, level, z, Ground.LIQUID);
        // Inside a block, as spectators can be: what is known stays.
        if (y == Ground.NONE) return;
        swimming = under;
        this.level = level;
        this.cut = Math.max(cut, y);
        lowest = Math.max(ground.bottom(), level - DEEP);
        centerX = x;
        centerZ = z;
        pass++;
        head = tail = laterHead = laterTail = 0;
        running = true;
        run(ground, x, y, z);
        add(x, z, (byte) (ground.top(x, z) <= runRoof ? SKY : 0));
        ground.release();
    }

    private static int start(Ground ground, int x, int level, int z, int matter) {
        for (int y = level; y <= level + 2; y++) if (ground.matter(x, y, z) == matter) return y;
        return ground.matter(x, level - 1, z) == matter ? level - 1 : Ground.NONE;
    }

    void step(Ground ground, long deadline) {
        while (running && System.nanoTime() < deadline) {
            for (int i = 0; i < BATCH && head < tail; i++) spread(ground, queue[head++]);
            for (int i = 0; i < BATCH && head == tail && laterHead < laterTail; i++) spread(ground, queue[queue.length - ++laterHead]);
            if (head == tail && laterHead == laterTail) end();
        }
        ground.release();
    }

    private void end() {
        running = false;
        for (int slot = 0; slot < found.length; slot++) {
            if (found[slot] == 0 || found[slot] == pass) continue;
            found[slot] = 0;
            changes.at(x(slot), z(slot));
        }
    }

    private void spread(Ground ground, int slot) {
        int fromX = x(slot), fromZ = z(slot), low = floors[slot] == PIT ? lowest : floors[slot] + 1, high = roofs[slot];
        for (int i = 0; i < 4; i++) {
            int x = fromX + AROUND_X[i], z = fromZ + AROUND_Z[i], dx = x - centerX, dz = z - centerZ;
            if (dx * dx + dz * dz > REACH * REACH) continue;
            int to = slot(x, z);
            boolean known = found[to] == pass && owner[to] == name(x, z);
            // Only the player's own room can still correct what was found from outside.
            if (known && (steps[slot] != 0 || steps[to] <= 0)) continue;
            if (!ground.loaded(x, z)) continue;
            int y = opening(ground, x, z, low, high);
            if (y == Ground.NONE) continue;
            run(ground, x, y, z);
            boolean sky = ground.top(x, z) <= runRoof;
            int count = sky ? SKY : steps[slot] == SKY ? 1 : steps[slot] == 0 ? 0 : steps[slot] + 1;
            if (count > PORCH || known && count != 0) continue;
            add(x, z, (byte) count);
        }
    }

    private boolean passes(int matter) {
        return matter == Ground.OPEN || swimming && matter == Ground.LIQUID;
    }

    /** Where one gets from a column open from low to high into this one: at the player's height if that is part of it, else along the floor. */
    private int opening(Ground ground, int x, int z, int low, int high) {
        int start = low < level && level <= high ? level : low;
        for (int y = start; y <= high; y++) if (passes(ground.matter(x, y, z))) return y;
        for (int y = start - 1; y >= low; y--) if (passes(ground.matter(x, y, z))) return y;
        return Ground.NONE;
    }

    /** The open space around y in this column: the block below it and its highest place under the cut. */
    private void run(Ground ground, int x, int y, int z) {
        int floor = y;
        do floor = ground.below(x, floor - 1, z);
        while (floor >= lowest && passes(ground.matter(x, floor, z)));
        runFloor = floor < lowest ? PIT : floor;
        runRoof = y;
        while (runRoof < cut && passes(ground.matter(x, runRoof + 1, z))) runRoof++;
    }

    private void add(int x, int z, byte count) {
        int slot = slot(x, z);
        boolean same = has(x, z) && floors[slot] == runFloor && steps[slot] == SKY == (count == SKY);
        found[slot] = pass;
        owner[slot] = name(x, z);
        floors[slot] = (short) runFloor;
        roofs[slot] = (short) runRoof;
        steps[slot] = count;
        if (count == 0) queue[tail++] = slot;
        else queue[queue.length - ++laterTail] = slot;
        if (!same) changes.at(x, z);
    }

    private static int slot(int x, int z) {
        return (z & MASK) << 8 | x & MASK;
    }

    private static int name(int x, int z) {
        return z << 16 | x & 0xFFFF;
    }

    private int x(int slot) {
        return centerX + (short) (owner[slot] - centerX);
    }

    private int z(int slot) {
        return centerZ + (short) ((owner[slot] >> 16) - centerZ);
    }
}
