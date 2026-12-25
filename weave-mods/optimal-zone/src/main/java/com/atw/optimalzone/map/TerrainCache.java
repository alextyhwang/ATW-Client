package com.atw.optimalzone.map;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.function.Consumer;

/**
 * The ground around the player as two ring textures: the top of every column with its height, and what is under it. Looks at a
 * bounded number of places per tick, keeps what stays in view while the player moves, and uploads only what changed.
 */
public final class TerrainCache {
    public static final int SIZE = 256;
    private static final int HALF = SIZE / 2, MASK = SIZE - 1;
    /** What a tick may spend on the map in view: time and places. */
    public static final long BUDGET_NANOS = 500000;
    public static final int MOST_SAMPLES = 768;
    /** The same while a map in view has much to catch up with, as after its first opening, so that it soon looks whole. */
    public static final long FILL_NANOS = 2000000;
    public static final int FILL_SAMPLES = 8192;
    /** More places waiting than this are much. Flying brings about as many per tick as the usual samples. */
    private static final int MUCH = 2 * MOST_SAMPLES;
    /**
     * While it catches up it sends only every so many ticks. On 1.8.9 sending can wait for the graphics card for the length of a
     * frame, and those waits must not follow each other.
     */
    private static final int SEND_EVERY = 4, MANY_CHANGES = 4096;
    /** The same for the big map while the small one is in view. */
    public static final long PREWARM_NANOS = 125000, PREWARM_HEADROOM_NANOS = 350000;
    public static final int PREWARM_SAMPLES = 192;
    private static final int NEAR = 24, FIRST = 24, RING = 8;
    private static final int[] IDLE_TICKS = {20, 80, 200}, IDLE_SAMPLES = {256, 128, 64};
    private static final int NEAR_REFRESH_DIVISOR = 5;
    /** The second also stands for what was not looked at yet. The shader tells the two apart by their red. */
    private static final int VOID_COLOR = 0x101018, UNLOADED_COLOR = 0x181820, ROCK_COLOR = 0x26201f;
    private static final byte INVALID = 0, SOLID = 1, VOID = 2, UNLOADED = 3;
    private static final float RELIEF_PER_BLOCK = 0.035F, RELIEF_LIMIT = 0.16F;
    /** Under a roof of bedrock the world is cut open this far above the feet, and again once they come within or drop below the two others. */
    private static final int CUT_ABOVE = 12, CUT_NEAR = 5, CUT_FAR = 30, ROOF = 127;
    /** How high walls stand over the floor in a room's map, the light on their tops, and that on the ground outside. */
    private static final int WALL = 2;
    private static final float WALL_TOP = 0.6F, OUTSIDE = 0.75F;
    /** From higher above the ground than this the map follows the ground instead of the feet. */
    private static final double HIGH = 40;

    /** Writes to the log how each map fills: -Datw.map.trace=true. */
    private static final boolean TRACE = Boolean.getBoolean("atw.map.trace");

    /** What the last tick did, for the log. */
    public static final class Work {
        public long prepareNanos, sampleNanos, uploadNanos, totalNanos;
        public int samples, changed, limit, idleTier, uploadedPixels, rectangles, fullUploads;
        /** Changes wait for one of the next ticks. */
        public boolean held;
    }

    public final Work work = new Work();
    public final double blocksPerSample;
    private final int reach, cutRadius, sink;
    /** The room this is the map of, or null for the surface. */
    private final Slice slice;
    /** A sample of several blocks lies around its place, one of a single block begins there. In samples. */
    private final double shift;
    /** How high the ground and the trees on it are where the room does not reach, so that a new height of the cut only concerns the places between. */
    private final short[] tops, crowns;
    private final String name;
    private final MapSheet.Maker maker;
    private final Consumer<String> log;
    private final ArrayDeque<Task> tasks = new ArrayDeque<>();
    private final BitSet cutRefresh = new BitSet(), nearRefresh = new BitSet(), spanDirty = new BitSet(), missing = new BitSet();
    private final boolean[] valid = new boolean[SIZE * SIZE], dirty = new boolean[SIZE * SIZE];
    private final byte[] kinds = new byte[SIZE * SIZE];
    private final int[] surfaces = new int[SIZE * SIZE], colors = new int[SIZE * SIZE], shadows = new int[SIZE * SIZE];
    private final short[] lowest = new short[SIZE * SIZE];
    private final HeightRange heights = new HeightRange();

    private MapSheet surfaceSheet, spanSheet;
    private int[] pixels, spans;
    private Object world;
    private Ground ground;
    private boolean diorama = true, failed, needsFullUpload, moved, coarse;
    private int bottom, cutY = Ground.NONE, cutX, cutZ, cutSize, roofY = Ground.NONE;
    private int centerX, centerZ, baseX, baseZ;
    private int nearCursor, farCursor, refreshSelector, sinceArrivals, sinceSent, waiting, dirtyCount, relightCursor = SIZE * SIZE, stableTicks;
    private double drop, lastDrop;

    /** @param reach how many samples the map holds in each direction */
    private TerrainCache(String name, double blocksPerSample, int reach, MapSheet.Maker maker, Consumer<String> log, Slice slice) {
        this.slice = slice;
        shift = slice == null ? 0 : 0.5;
        tops = slice == null ? null : new short[SIZE * SIZE];
        crowns = slice == null ? null : new short[SIZE * SIZE];
        this.name = name;
        this.blocksPerSample = blocksPerSample;
        this.reach = reach;
        this.maker = maker;
        this.log = log;
        cutRadius = (int) Math.ceil(10 / blocksPerSample);
        sink = DioramaLighting.sink(blocksPerSample);
    }

    public static TerrainCache small(MapSheet.Maker maker, Consumer<String> log) {
        return new TerrainCache("small", 1.5, 92, maker, log, null);
    }

    public static TerrainCache big(MapSheet.Maker maker, Consumer<String> log) {
        return new TerrainCache("big", 2, HALF - 2, maker, log, null);
    }

    /** Every block has its own sample, so that a tunnel or a wall one block wide is there. */
    static TerrainCache inside(MapSheet.Maker maker, Consumer<String> log, Slice slice) {
        return new TerrainCache("inside", 1, HALF - 2, maker, log, slice);
    }

    public boolean canDraw() {
        return surfaceSheet != null && world != null && !failed;
    }

    public boolean isWarm() {
        return canDraw() && !busy();
    }

    /** Whether everything this many blocks around the player was looked at and sent: each place near them, and farther away every second one, from which the others are filled. */
    boolean knows(int blocks) {
        if (!canDraw() || !nearRefresh.isEmpty() || needsFullUpload || dirtyCount > 0) return false;
        int away = Math.min(reach, (int) (blocks / blocksPerSample)), near = Math.min(FIRST, away);
        for (int z = centerZ - away; z <= centerZ + away; z++) for (int x = centerX - away; x <= centerX + away; x++) {
            if (((x | z) & 1) != 0 && (Math.abs(x - centerX) > near || Math.abs(z - centerZ) > near)) continue;
            if (!valid[index(x, z)]) return false;
        }
        return true;
    }

    public MapSheet surfaceSheet() {
        return surfaceSheet;
    }

    /** Two texels per column: how thick it is and what lies below it, then the color of its side. */
    public MapSheet spanSheet() {
        return spanSheet;
    }

    public int minHeight() {
        return heights.min();
    }

    public int maxHeight() {
        return heights.max();
    }

    /** Colors for the view from above or for the angled one. What is known of the ground stays. */
    public void setDiorama(boolean on) {
        if (diorama == on) return;
        diorama = on;
        relightCursor = 0;
    }

    public void reset() {
        world = null;
        ground = null;
        failed = false;
        forget();
    }

    private void forget() {
        spanDirty.clear();
        if (spans != null) Arrays.fill(spans, 0);
        cutY = roofY = Ground.NONE;
        cutSize = 0;
        cutRefresh.clear();
        nearRefresh.clear();
        missing.clear();
        heights.clear();
        relightCursor = valid.length;
        clearTasks();
        Arrays.fill(valid, false);
        Arrays.fill(dirty, false);
        Arrays.fill(kinds, INVALID);
        Arrays.fill(surfaces, 0);
        Arrays.fill(colors, 0);
        Arrays.fill(lowest, (short) 0);
        centerX = centerZ = baseX = baseZ = 0;
        nearCursor = farCursor = refreshSelector = dirtyCount = stableTicks = 0;
        drop = lastDrop = 0;
        moved = false;
        if (pixels != null) {
            Arrays.fill(pixels, UNLOADED_COLOR);
            needsFullUpload = true;
        }
    }

    /**
     * Whether something covers the player overhead: then the height to look in at, one block above the feet, else NONE.
     * A room can be several blocks high, and a glass roof need not be in the game's height map.
     */
    public static int indoors(Ground ground, double x, double feet, double z) {
        int bx = floor(x), bz = floor(z);
        if (!ground.loaded(bx, bz)) return Ground.NONE;
        int highest = ground.below(bx, Integer.MAX_VALUE, bz);
        ground.release();
        return highest != Ground.NONE && highest >= Math.ceil(feet + 1.8) ? floor(feet) + 1 : Ground.NONE;
    }

    /** Looks at some places around the player and sends what changed. Never longer than nanos, apart from the last place. */
    public void tick(Object currentWorld, Ground from, double x, double feet, double z, int indoorY, long nanos, int most) { tick(currentWorld, from, x, feet, z, indoorY, nanos, most, 1); }

    /** What is left of a look that comes in parts. */
    private int partsLeft, partSamples;
    private long partNanos;

    /**
     * The same in up to that many parts, of which this is the first and {@link #more} the others. Only while everything in view is known and stands still: then the places are looked at again
     * one after the other, and nobody sees which come first. What they have changed is sent with the last part.
     */
    public void tick(Object currentWorld, Ground from, double x, double feet, double z, int indoorY, long nanos, int most, int parts) {
        partsLeft = 0;
        long start = System.nanoTime();
        work.samples = work.changed = work.uploadedPixels = work.rectangles = work.fullUploads = 0;
        prepare(currentWorld, from, x, feet, z);
        updateCutout(diorama ? indoorY : Ground.NONE);
        // What runs beside the map in view keeps to its small share.
        boolean filling = nanos >= BUDGET_NANOS && waiting + (slice == null ? 0 : cutRefresh.cardinality() + nearRefresh.cardinality()) > MUCH;
        if (filling) {
            nanos = Math.max(nanos, FILL_NANOS);
            most = Math.max(most, FILL_SAMPLES);
        }
        int before = waiting;
        long prepared = System.nanoTime();
        work.limit = sampleLimit(most);
        if (parts > 1 && !moved && !needsFullUpload && waiting == 0 && relightCursor >= valid.length && cutRefresh.isEmpty() && nearRefresh.isEmpty() && work.limit >= 8 * parts) {
            partsLeft = parts - 1;
            partNanos = nanos / parts;
            partSamples = work.limit / parts;
            sample(prepared + partNanos, partSamples);
        } else sample(prepared + nanos, work.limit);
        follow(feet);
        long sampled = System.nanoTime();
        // Not while the player moves: what wraps around to the far edge has to go at once.
        work.held = partsLeft > 0 || filling && !moved && !needsFullUpload && ++sinceSent < SEND_EVERY;
        if (!work.held) {
            sinceSent = 0;
            flush();
        }
        finishTick();
        long end = System.nanoTime();
        work.prepareNanos = prepared - start;
        work.sampleNanos = sampled - prepared;
        work.uploadNanos = end - sampled;
        work.totalNanos = end - start;
        work.idleTier = idleTier();
        if (TRACE && before > 0) log.accept(String.format(java.util.Locale.ROOT, "[Map trace] %s waiting=%d unseen=%d samples=%d total=%.2fms upload=%.2fms", name, waiting, unseen(), work.samples, work.totalNanos / 1e6, work.uploadNanos / 1e6));
    }

    /** Whether the last look has parts to come. Until then its numbers in work are not complete. */
    public boolean unfinished() { return partsLeft > 0 && !failed; }

    /** The next part of a look. False when there is none. */
    public boolean more() {
        if (partsLeft == 0 || failed) return false;
        partsLeft--;
        long start = System.nanoTime();
        int before = work.samples, changed = work.changed;
        sample(start + partNanos, before + partSamples);
        long sampled = System.nanoTime();
        if (partsLeft == 0) flush();
        if (work.changed > changed || work.uploadedPixels > 0) stableTicks = 0;
        long end = System.nanoTime();
        work.sampleNanos += sampled - start;
        work.uploadNanos += end - sampled;
        work.totalNanos += end - start;
        return true;
    }

    private int unseen() {
        int count = 0;
        for (int z = centerZ - reach; z <= centerZ + reach; z++) for (int x = centerX - reach; x <= centerX + reach; x++) if (!valid[index(x, z)]) count++;
        return count;
    }

    /** Its two pictures. */
    void make() {
        surfaceSheet = maker.make(name, SIZE, SIZE);
        spanSheet = maker.make(name + "_under", 2 * SIZE, SIZE);
        pixels = surfaceSheet.data();
        spans = spanSheet.data();
        Arrays.fill(pixels, UNLOADED_COLOR);
        Arrays.fill(spans, 0);
        needsFullUpload = true;
    }

    private void prepare(Object currentWorld, Ground from, double x, double feet, double z) {
        try {
            if (surfaceSheet == null) make();
            int targetX = floor(x / blocksPerSample), targetZ = floor(z / blocksPerSample);
            moved = false;
            ground = from;
            if (world != currentWorld) begin(currentWorld, targetX, targetZ);
            else moveCenter(targetX, targetZ);
            if (slice == null) updateRoof(floor(x), feet, floor(z));
            if (++sinceArrivals >= 5) arrivals();
        } catch (Throwable error) {
            fail("prepare", error);
        }
    }

    private void begin(Object currentWorld, int x, int z) {
        forget();
        world = currentWorld;
        bottom = ground.bottom();
        centerX = x;
        centerZ = z;
        moved = true;
        enqueueAll();
    }

    /** Chunks that were not there when one of their places was looked at. Once they are, all of their places go first, and the nearest chunk before the others. */
    private void arrivals() {
        sinceArrivals = 0;
        if (missing.isEmpty()) return;
        int span = (int) Math.ceil(reach * blocksPerSample / 16), atX = floor(centerX * blocksPerSample) >> 4, atZ = floor(centerZ * blocksPerSample) >> 4;
        // From the edge inwards, each before the ones already waiting.
        for (int away = span; away >= 0; away--) {
            for (int dz = -away; dz <= away; dz++) {
                for (int dx = -away; dx <= away; dx += Math.abs(dz) == away ? 1 : 2 * away) arrival(atX + dx, atZ + dz);
            }
        }
        ground.release();
    }

    private void arrival(int x, int z) {
        if (!missing.get(chunkSlot(x, z)) || !ground.loaded(x << 4, z << 4)) return;
        missing.clear(chunkSlot(x, z));
        Task task = new Task(floor(x * 16 / blocksPerSample), floor((x * 16 + 15) / blocksPerSample), floor(z * 16 / blocksPerSample), floor((z * 16 + 15) / blocksPerSample), Task.ALL);
        tasks.addFirst(task);
        waiting += task.count();
    }

    /** The map never reaches 64 chunks across, so two chunks in view never share a slot. */
    private static int chunkSlot(int x, int z) {
        return (z & 63) << 6 | x & 63;
    }

    /** The Nether has a roof: look at it cut open a little above the player, and cut anew when they climb or drop. */
    private void updateRoof(int x, double feet, int z) {
        int y = Ground.NONE;
        if (feet < bottom + ROOF && ground.roofed(x, z)) {
            if (roofY != Ground.NONE && feet <= roofY - CUT_NEAR && feet >= roofY - CUT_FAR) return;
            y = Math.min(floor(feet) + CUT_ABOVE, bottom + ROOF - 7);
        }
        if (y == roofY) return;
        roofY = y;
        clearTasks();
        enqueueAll();
    }

    /** The opening grows from the player outwards and closes the same way, a little in each tick. What it leaves is looked at again too, also while standing still. */
    private void updateCutout(int y) {
        if (failed || world == null || y == Ground.NONE && cutSize == 0) return;
        int size = Math.max(0, Math.min(cutRadius, cutSize + (y == Ground.NONE ? -1 : 1))), height = y == Ground.NONE ? cutY : y;
        if (size == cutSize && height == cutY && cutX == centerX && cutZ == centerZ) return;
        // Only the places that change. Each can be queued only once.
        refreshCutout(cutX, cutZ, cutSize, centerX, centerZ, size, height == cutY);
        refreshCutout(centerX, centerZ, size, cutX, cutZ, cutSize, height == cutY);
        cutX = centerX;
        cutZ = centerZ;
        cutSize = size;
        cutY = size == 0 ? Ground.NONE : height;
    }

    /** To be looked at again, and before all else near the player. */
    private void again(int x, int z) {
        double near = Inside.KNOWN / blocksPerSample;
        (Math.abs(x - centerX) <= near && Math.abs(z - centerZ) <= near ? nearRefresh : cutRefresh).set(index(x, z));
    }

    /** The room changed here: look at the place again, and at those beside it, whose walls depend on it. */
    void refresh(int x, int z) {
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) if (inside(x + dx, z + dz)) again(x + dx, z + dz);
    }

    /** The room is cut at another height: hills and roofs between the two come or go. */
    void recut(int before, int after) {
        for (int index = 0; index < tops.length; index++) {
            if (valid[index] && tops[index] != Short.MIN_VALUE && (tops[index] <= before != tops[index] <= after || crowns[index] <= before != crowns[index] <= after)) refresh(sampleX(index), sampleZ(index));
        }
    }

    private static boolean within(int dx, int dz, int size) {
        return size > 0 && dx * dx + dz * dz <= size * size;
    }

    private boolean insideCutout(int dx, int dz) {
        return within(dx, dz, cutSize);
    }

    private void refreshCutout(int x, int z, int size, int otherX, int otherZ, int otherSize, boolean skipOverlap) {
        for (int dz = -size; dz <= size; dz++) {
            for (int dx = -size; dx <= size; dx++) {
                if (!within(dx, dz, size) || !inside(x + dx, z + dz)) continue;
                if (skipOverlap && within(x + dx - otherX, z + dz - otherZ, otherSize)) continue;
                again(x + dx, z + dz);
            }
        }
    }

    /** From the player outwards, ring by ring, so the edge of what is not known yet stays away from the middle. */
    private void enqueueAll() {
        // Around the player each place at once. Farther away every second one first, and the others from it until it is their turn.
        enqueue(centerX - FIRST, centerX + FIRST, centerZ - FIRST, centerZ + FIRST, Task.ALL);
        enqueueAll(Task.COARSE);
        enqueueAll(Task.REST);
    }

    private void enqueueAll(int part) {
        for (int done = FIRST; done < reach; ) {
            int next = Math.min(reach, done + RING);
            enqueue(centerX - next, centerX + next, centerZ - next, centerZ - done - 1, part);
            enqueue(centerX - next, centerX + next, centerZ + done + 1, centerZ + next, part);
            enqueue(centerX - next, centerX - done - 1, centerZ - done, centerZ + done, part);
            enqueue(centerX + done + 1, centerX + next, centerZ - done, centerZ + done, part);
            done = next;
        }
    }

    private void clearTasks() {
        tasks.clear();
        waiting = 0;
    }

    private void enqueue(int minX, int maxX, int minZ, int maxZ, int part) {
        if (minX > maxX || minZ > maxZ) return;
        Task task = new Task(minX, maxX, minZ, maxZ, part);
        if (task.done) return;
        tasks.addLast(task);
        waiting += task.count();
    }

    private void moveCenter(int x, int z) {
        int dx = x - centerX, dz = z - centerZ;
        if (dx == 0 && dz == 0) return;
        moved = true;
        if (Math.abs(dx) > reach || Math.abs(dz) > reach) {
            begin(world, x, z);
            return;
        }
        int oldX = centerX, oldZ = centerZ;
        baseX = baseX + dx & MASK;
        baseZ = baseZ + dz & MASK;
        centerX = x;
        centerZ = z;
        if (dx > 0) expose(oldX + reach + 1, x + reach, z - reach, z + reach);
        else if (dx < 0) expose(x - reach, oldX - reach - 1, z - reach, z + reach);
        if (dz > 0) expose(x - reach, x + reach, oldZ + reach + 1, z + reach);
        else if (dz < 0) expose(x - reach, x + reach, z - reach, oldZ - reach - 1);
        if (tasks.size() > 256) {
            clearTasks();
            enqueueAll();
        }
    }

    private void expose(int minX, int maxX, int minZ, int maxZ) {
        if (minX > maxX || minZ > maxZ) return;
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                if (!inside(x, z)) continue;
                int index = index(x, z);
                valid[index] = false;
                kinds[index] = INVALID;
                surfaces[index] = 0;
                colors[index] = 0;
                updateSpan(index, 0, 0);
                paint(index, UNLOADED_COLOR);
                // This strip was outside the previous view, so no retained pixel
                // depended on it. set updates its neighbours once it arrives.
            }
        }
        enqueue(minX, maxX, minZ, maxZ, Task.ALL);
    }

    private int sampleLimit(int most) {
        int tier = idleTier();
        return tier == 0 ? most : Math.min(most, IDLE_SAMPLES[tier - 1]);
    }

    private boolean busy() {
        return moved || needsFullUpload || dirtyCount > 0 || !tasks.isEmpty() || !cutRefresh.isEmpty() || !nearRefresh.isEmpty() || relightCursor < valid.length;
    }

    private int idleTier() {
        if (busy()) return 0;
        int tier = 0;
        while (tier < IDLE_TICKS.length && stableTicks >= IDLE_TICKS[tier]) tier++;
        // Hills around a room depend on its height, and only this looks at them again.
        return slice == null ? tier : Math.min(tier, 1);
    }

    private void finishTick() {
        if (moved || work.changed > 0 || work.uploadedPixels > 0 || needsFullUpload || dirtyCount > 0 || !tasks.isEmpty()) stableTicks = 0;
        else if (stableTicks < 1400) stableTicks++;
        moved = false;
    }

    private void sample(long deadline, int most) {
        if (failed || world == null || most <= 0) return;
        if (relightCursor < valid.length) relight(deadline, most);
        while (work.samples < most && System.nanoTime() < deadline) {
            long place = nextPlace();
            int x = (int) (place >> 32), z = (int) place;
            if (!inside(x, z)) continue;
            try {
                if (look(x, z)) work.changed++;
                if (coarse) spread(x, z);
            } catch (Throwable error) {
                ground.release();
                fail("sample", error);
                break;
            }
            work.samples++;
        }
    }

    /** What was found stands for the three places beside it as well, until they are looked at themselves. */
    private void spread(int x, int z) {
        int from = index(x, z);
        for (int i = 1; i < 4; i++) {
            int toX = x + (i & 1), toZ = z + (i >> 1);
            if (inside(toX, toZ)) set(toX, toZ, kinds[from], surfaces[from], colors[from], spans[2 * from], spans[2 * from + 1], lowest[from]);
        }
    }

    // A style switch reuses sampled heights and colours. Work in physical texture
    // order so moving the ring during a switch can't skip a retained pixel.
    private void relight(long deadline, int most) {
        long now = System.nanoTime(), stop = now + (deadline - now) / 4;
        int end = Math.min(valid.length, relightCursor + most * 2);
        while (relightCursor < end && System.nanoTime() < stop) {
            int batch = Math.min(end, relightCursor + 32);
            for (; relightCursor < batch; relightCursor++) {
                if (kinds[relightCursor] == SOLID) recompose(sampleX(relightCursor), sampleZ(relightCursor), false);
            }
        }
    }

    private int sampleX(int index) {
        return centerX + ((index & MASK) - baseX & MASK) - HALF;
    }

    private int sampleZ(int index) {
        return centerZ + (index / SIZE - baseZ & MASK) - HALF;
    }

    private long nextPlace() {
        coarse = false;
        Task task = tasks.peekFirst();
        // The first look at the places around the player comes before a second one farther away.
        BitSet refresh = !nearRefresh.isEmpty() || task != null && (cutRefresh.isEmpty() || !valid[index(centerX, centerZ)]) ? nearRefresh : cutRefresh;
        if (!refresh.isEmpty() && !(refresh == cutRefresh && task != null && (refreshSelector++ & 1) == 0)) {
            int index = refresh.nextSetBit(0);
            refresh.clear(index);
            return pack(sampleX(index), sampleZ(index));
        }
        if (task != null) {
            coarse = task.part == Task.COARSE;
            long place = task.next();
            waiting--;
            if (task.done) tasks.removeFirst();
            return place;
        }
        if (refreshSelector++ % NEAR_REFRESH_DIVISOR == 0) {
            int at = nearCursor++;
            if (nearCursor >= (2 * NEAR + 1) * (2 * NEAR + 1)) nearCursor = 0;
            return pack(centerX + at % (2 * NEAR + 1) - NEAR, centerZ + at / (2 * NEAR + 1) - NEAR);
        }
        int at = farCursor++;
        if (farCursor >= (2 * reach + 1) * (2 * reach + 1)) farCursor = 0;
        return pack(centerX + at % (2 * reach + 1) - reach, centerZ + at / (2 * reach + 1) - reach);
    }

    /** One place: the highest column of the blocks it stands for, so that a bridge one block wide stays whole. */
    private boolean look(int sampleX, int sampleZ) {
        if (slice != null) return lookInside(sampleX, sampleZ);
        boolean cut = cutY != Ground.NONE && insideCutout(sampleX - cutX, sampleZ - cutZ);
        boolean near = Math.abs(sampleX - centerX) <= NEAR && Math.abs(sampleZ - centerZ) <= NEAR;
        int width = Math.max(1, (int) Math.ceil(blocksPerSample));
        int startX = floor(sampleX * blocksPerSample - (width - 1) * 0.5), startZ = floor(sampleZ * blocksPerSample - (width - 1) * 0.5);
        int top = Ground.NONE, topX = 0, topZ = 0;
        boolean loaded = false;
        for (int z = startZ; z < startZ + width; z++) {
            for (int x = startX; x < startX + width; x++) {
                if (!ground.loaded(x, z)) {
                    missing.set(chunkSlot(x >> 4, z >> 4));
                    continue;
                }
                loaded = true;
                int y;
                if (cut) y = ground.below(x, cutY, z);
                else if (roofY != Ground.NONE) y = underRoof(x, z);
                else {
                    y = ground.top(x, z);
                    if (y == Ground.NONE && near) y = ground.below(x, Integer.MAX_VALUE, z);
                }
                // The first column wins ties.
                if (y > top) {
                    top = y;
                    topX = x;
                    topZ = z;
                }
            }
        }
        boolean changed;
        if (top == Ground.NONE) {
            changed = set(sampleX, sampleZ, loaded ? VOID : UNLOADED, 0, 0, 0, 0, 0);
        } else {
            boolean rock = !cut && top == roofY;
            changed = columnAt(sampleX, sampleZ, topX, top, topZ, rock);
        }
        ground.release();
        return changed;
    }

    /**
     * One column of a room's map: its floor; or the wall beside a floor, as high as one can look over; or the ground under the sky,
     * where it is lower than the cut. Everything else is rock, or a hollow the player has no way into, and both look the same: empty.
     */
    private boolean lookInside(int x, int z) {
        if (!ground.loaded(x, z)) {
            missing.set(chunkSlot(x >> 4, z >> 4));
            ground.release();
            return set(x, z, UNLOADED, 0, 0, 0, 0, 0);
        }
        int own = slice.floor(x, z), high = Ground.NONE, low = Integer.MAX_VALUE, wall = 0;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            int floor = dx == 0 && dz == 0 ? Ground.NONE : slice.floor(x + dx, z + dz);
            if (floor == Slice.PIT && own > floor) low = Ground.NONE;
            if (floor == Ground.NONE || floor == Slice.PIT || own == Ground.NONE && ground.matter(x, floor + 1, z) < Ground.LEAVES) continue;
            if (floor > high) {
                high = floor;
                wall = floor + 1;
            }
            low = Math.min(low, floor);
        }
        boolean changed;
        tops[index(x, z)] = Short.MIN_VALUE;
        if (own == Slice.PIT) {
            changed = set(x, z, VOID, 0, 0, 0, 0, 0);
        } else if (own != Ground.NONE) {
            int color = scale(ground.color(x, own, z), slice.underSky(x, z) ? OUTSIDE : 1), side = low < own ? ground.color(x, Math.max(low + 1, own - 1), z) : color;
            // Over a pit or a slope its side goes down as far as it is solid, and no further: a bridge has air below.
            changed = part(x, z, own, low < own - 2 ? Math.max(low, ground.foot(x, own, z)) : own - 2, color, side);
        } else if (high != Ground.NONE) {
            int color = ground.color(x, wall, z);
            changed = part(x, z, high + WALL, low - 2, scale(color, WALL_TOP), color);
        } else {
            int top = ground.top(x, z);
            // A tree that ends below the cut is seen from above, as the slice will find it. Of a higher one the crown is cut away.
            crowns[index(x, z)] = top == Ground.NONE ? Short.MIN_VALUE : (short) top;
            if (top > slice.cut()) while (top != Ground.NONE && ground.matter(x, top, z) == Ground.LEAVES) top = ground.below(x, top - 1, z);
            if (top != Ground.NONE) tops[index(x, z)] = (short) top;
            changed = top == Ground.NONE || top > slice.cut() ? set(x, z, VOID, 0, 0, 0, 0, 0) : outside(x, top, z);
        }
        ground.release();
        return changed;
    }

    /** Ground the player sees from anywhere. Its side goes down only to what lies beside it, or it would hang into the empty rock like a curtain. */
    private boolean outside(int x, int top, int z) {
        int low = top - 2;
        for (int i = 0; i < 4; i++) {
            int index = solid(x + (i - 1) % 2, z + (i - 2) % 2);
            if (index >= 0) low = Math.min(low, surfaces[index]);
        }
        int color = scale(ground.color(x, top, z), OUTSIDE);
        if (low == top - 2) return part(x, z, top, low, color, color);
        return part(x, z, top, Math.max(low, ground.foot(x, top, z)), color, scale(ground.color(x, Math.max(low, top - 2), z), OUTSIDE));
    }

    /** From top down to low. What is under a floor is not shown, so there is never a gap below it. */
    private boolean part(int x, int z, int top, int low, int color, int side) {
        low = Math.max(low, bottom);
        int thick = Math.max(1, Math.min(255, top - low + 1));
        return set(x, z, SOLID, top, color, thick << 16, side & 0xFFFFFF, Math.max(1, level(top) - thick));
    }

    /** Where the cut meets rock, the hollow below it; the cut itself where there is none. */
    private int underRoof(int x, int z) {
        int y = ground.below(x, roofY, z);
        if (y != roofY) return y;
        int foot = ground.foot(x, y, z);
        int floor = foot - 2 < bottom ? Ground.NONE : ground.below(x, foot - 2, z);
        return floor == Ground.NONE ? roofY : floor;
    }

    // Only the winning column is inspected. Scan the two visible solid runs
    // down to air, so a thick floating island or its floor cannot become a
    // curtain reaching all the way down to the lowest terrain in the ring.
    private boolean columnAt(int sampleX, int sampleZ, int x, int top, int z, boolean rock) {
        int color = rock ? ROCK_COLOR : byHeight(ground.color(x, top, z), top);
        int foot = ground.foot(x, top, z), floor = foot - 2 < bottom ? Ground.NONE : ground.below(x, foot - 2, z);
        int thick = Math.min(255, top - foot + 1), span = thick << 16, detail = 0, low = level(top) - thick;
        if (floor != Ground.NONE) {
            int rgb = byHeight(ground.color(x, floor, z), floor), floorThick = Math.min(255, floor - ground.foot(x, floor, z) + 1);
            span |= Math.min(255, foot - floor - 1) << 24 | rgb >>> 8 & 0xf800 | rgb >>> 5 & 0x07e0 | rgb >>> 3 & 0x001f;
            detail = floorThick << 24;
            low = level(floor) - floorThick;
        }
        // A snow or grass cap should not paint the whole cliff. Sample
        // the wall below the cap only when there is an exposed side.
        if (foot < top) {
            int sideY = Math.max(foot, top - 2);
            detail |= byHeight(ground.color(x, sideY, z), sideY);
        }
        return set(sampleX, sampleZ, SOLID, top, color, span, detail, Math.max(1, low));
    }

    private int level(int y) {
        return HeightRange.level(y, bottom);
    }

    private static int byHeight(int rgb, int y) {
        return scale(rgb, 0.78F + clamp((y - 48) / 160F, 0, 0.22F));
    }

    private static int scale(int rgb, float by) {
        int red = (int) ((rgb >> 16 & 255) * by), green = (int) ((rgb >> 8 & 255) * by), blue = (int) ((rgb & 255) * by);
        return Math.min(255, red) << 16 | Math.min(255, green) << 8 | Math.min(255, blue);
    }

    private static float clamp(float value, float low, float high) {
        return Math.max(low, Math.min(high, value));
    }

    private boolean set(int x, int z, byte kind, int surface, int color, int span, int detail, int low) {
        int index = index(x, z);
        boolean spanChanged = updateSpan(index, span, detail);
        if (lowest[index] != low) {
            heights.replace(lowest[index], low);
            lowest[index] = (short) low;
        }
        boolean fresh = !valid[index];
        if (!fresh && kinds[index] == kind && surfaces[index] == surface && colors[index] == color) return spanChanged;
        kinds[index] = kind;
        surfaces[index] = surface;
        colors[index] = color;
        valid[index] = true;
        shadows[index] = shadowFrom(x - 1, z);
        recompose(x, z, false);
        if (!diorama) {
            recompose(x - 1, z, false);
            recompose(x, z - 1, false);
        }
        castFrom(x, z, fresh && dirty[index]);
        return true;
    }

    private boolean updateSpan(int index, int span, int detail) {
        int slot = index * 2;
        if (span == 0 && detail == 0 && lowest[index] != 0) {
            heights.replace(lowest[index], 0);
            lowest[index] = 0;
        }
        if (spans[slot] == span && spans[slot + 1] == detail) return false;
        spans[slot] = span;
        spans[slot + 1] = detail;
        spanDirty.set(index);
        markDirty(index);
        return true;
    }

    private int shadowFrom(int west, int z) {
        int index = solid(west, z);
        return index < 0 ? DioramaLighting.NO_SHADOW : DioramaLighting.cast(surfaces[index], shadows[index], sink);
    }

    /** Passes a changed column's shadow on to the east for as long as it makes a difference. It ends at gaps, so bridges stay clear. */
    private void castFrom(int x, int z, boolean newStrip) {
        // Include the short lighting footprint in the incoming strip's dirty
        // rectangle. Otherwise every break in a shadow can cost an upload.
        if (diorama) recompose(x, z + 1, newStrip);
        for (int step = 1; step <= 2 * reach; step++) {
            int index = solid(x + step, z);
            if (index < 0) return;
            int shadow = shadowFrom(x + step - 1, z);
            boolean same = shadows[index] == shadow;
            shadows[index] = shadow;
            if (diorama && (!same || step == 1 || newStrip && step <= 3)) recompose(x + step, z, newStrip && step <= 3);
            if (same && step >= (newStrip ? 3 : 1)) return;
        }
    }

    private void recompose(int x, int z, boolean includeInStrip) {
        if (!inside(x, z)) return;
        int index = index(x, z);
        if (!valid[index]) return;
        int color = composed(x, z, index);
        if (includeInStrip) markDirty(index);
        paint(index, color);
    }

    private void paint(int index, int color) {
        if (pixels[index] == color) return;
        heights.replace(HeightRange.level(pixels[index]), HeightRange.level(color));
        pixels[index] = color;
        markDirty(index);
    }

    private int composed(int x, int z, int index) {
        if (kinds[index] == VOID) return VOID_COLOR;
        if (kinds[index] != SOLID) return UNLOADED_COLOR;
        // Keep elevations in both styles so a style change never reads stale heights.
        int y = surfaces[index], north = solid(x, z - 1), west = solid(x - 1, z), rgb;
        if (diorama) {
            rgb = DioramaLighting.shade(colors[index], north < 0 ? 0 : surfaces[north] - y, west < 0 ? 0 : surfaces[west] - y, shadows[index] - (y << 4));
        } else {
            int east = solid(x + 1, z), south = solid(x, z + 1), rise = (east < 0 ? 0 : y - surfaces[east]) + (south < 0 ? 0 : y - surfaces[south]);
            rgb = scale(colors[index], 1 + clamp(rise * 0.5F * RELIEF_PER_BLOCK, -RELIEF_LIMIT, RELIEF_LIMIT));
        }
        return HeightRange.pack(level(y), rgb);
    }

    private int solid(int x, int z) {
        if (!inside(x, z)) return -1;
        int index = index(x, z);
        return valid[index] && kinds[index] == SOLID ? index : -1;
    }

    private void markDirty(int index) {
        if (dirty[index]) return;
        dirty[index] = true;
        dirtyCount++;
    }

    private int index(int x, int z) {
        // The power-of-two ring wraps negative coordinates with the same mask.
        return (baseZ + z - centerZ + HALF & MASK) * SIZE + (baseX + x - centerX + HALF & MASK);
    }

    private boolean inside(int x, int z) {
        return Math.abs(x - centerX) <= reach && Math.abs(z - centerZ) <= reach;
    }

    // ---- sending

    private void flush() {
        if (failed || surfaceSheet == null) return;
        try {
            // Every piece sent can wait for the graphics card, so many changes go as one whole picture.
            if (needsFullUpload || dirtyCount > MANY_CHANGES) {
                send(spanSheet, 0, 0, 2 * SIZE, SIZE);
                send(surfaceSheet, 0, 0, SIZE, SIZE);
                work.fullUploads += 2;
                spanDirty.clear();
                Arrays.fill(dirty, false);
                dirtyCount = 0;
                needsFullUpload = false;
                return;
            }
            for (int start = firstDirty(0); start >= 0; start = dirtyCount == 0 ? -1 : firstDirty(start + 1)) {
                int startY = start / SIZE, startX = start & MASK, endX = startX, endY = startY;
                while (endX + 1 < SIZE && dirty[startY * SIZE + endX + 1]) endX++;
                while (endY + 1 < SIZE && rowIsDirty(endY + 1, startX, endX)) endY++;
                int width = endX - startX + 1, height = endY - startY + 1;
                boolean withSpans = false;
                for (int y = startY; y <= endY; y++) {
                    int row = y * SIZE + startX;
                    if (!withSpans && !spanDirty.isEmpty()) {
                        int first = spanDirty.nextSetBit(row);
                        withSpans = first >= 0 && first < row + width;
                    }
                    Arrays.fill(dirty, row, row + width, false);
                    dirtyCount -= width;
                }
                if (withSpans) send(spanSheet, 2 * startX, startY, 2 * width, height);
                send(surfaceSheet, startX, startY, width, height);
            }
            spanDirty.clear();
        } catch (Throwable error) {
            fail("upload", error);
        }
    }

    private void send(MapSheet sheet, int x, int y, int width, int height) {
        sheet.upload(x, y, width, height);
        work.uploadedPixels += width * height;
        work.rectangles++;
    }

    private int firstDirty(int from) {
        if (dirtyCount == 0) return -1;
        for (int index = from; index < dirty.length; index++) if (dirty[index]) return index;
        return -1;
    }

    private boolean rowIsDirty(int row, int startX, int endX) {
        for (int x = startX; x <= endX; x++) if (!dirty[row * SIZE + x]) return false;
        return true;
    }

    private void fail(String phase, Throwable error) {
        if (failed) return;
        failed = true;
        log.accept("Minimap terrain disabled after " + phase + " error: " + error.getClass().getName() + ": " + error.getMessage());
    }

    // ---- looking at it

    /** High in the air the ground straight below would slide out of the picture, so there the map comes down with it. */
    private void follow(double feet) {
        long sum = 0;
        int seen = 0;
        for (int dz = -8; dz <= 8; dz += 2) {
            for (int dx = -8; dx <= 8; dx += 2) {
                int index = solid(centerX + dx, centerZ + dz);
                if (index < 0) continue;
                sum += surfaces[index];
                seen++;
            }
        }
        lastDrop = drop;
        double wanted = !diorama || seen < 20 ? 0 : Math.max(0, feet - 1 - (double) sum / seen - HIGH);
        drop += (wanted - drop) * 0.15;
        if (Math.abs(wanted - drop) < 0.01) drop = wanted;
    }

    /**
     * One frame's numbers for the shader: which way the camera looks, the heights, the filled square and the opening, three to four each.
     *
     * @param x the player's place, interpolated for this frame, as is the turn given by sin and cos
     */
    public void look(MapProjection view, double x, double feet, double z, float partial, double sin, double cos, float[] out) {
        double eye = feet - (lastDrop + (drop - lastDrop) * partial) - bottom + 1;
        double slope = view.lift / view.depth / blocksPerSample;
        out[0] = (float) sin;
        out[1] = (float) -cos;
        out[2] = (float) eye;
        out[3] = (float) slope;
        // Empty sky and void outside the cached height bounds need no traversal.
        out[4] = (float) ((heights.max() - eye) * slope + 0.001);
        out[5] = (float) ((heights.min() - eye - 1.501) * slope);
        out[6] = baseX + HALF + 0.5F;
        out[7] = baseZ + HALF + 0.5F;
        out[8] = reach + 0.499F;
        out[9] = out[6] + (float) (x / blocksPerSample - shift - centerX);
        out[10] = out[7] + (float) (z / blocksPerSample - shift - centerZ);
        out[11] = cutSize <= 2 ? -1 : (cutSize - 2) * (cutSize - 2);
    }

    /** The place on the texture under a point of the map, in texels. mapX and mapY count from the player, blocks is what one of them spans. */
    public float textureX(MapProjection view, float mapX, float mapY, double x, double sin, double cos, double blocks) {
        double scale = blocks / blocksPerSample / view.scale;
        return (float) (baseX + HALF + 0.5 - shift + x / blocksPerSample - centerX + (-cos * mapX + sin * view.groundY(mapY)) * scale);
    }

    public float textureY(MapProjection view, float mapX, float mapY, double z, double sin, double cos, double blocks) {
        double scale = blocks / blocksPerSample / view.scale;
        return (float) (baseZ + HALF + 0.5 - shift + z / blocksPerSample - centerZ + (-sin * mapX - cos * view.groundY(mapY)) * scale);
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }

    private static long pack(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    private static final class Task {
        /** Every place, or first every second one in both directions and later the rest. */
        private static final int ALL = 0, COARSE = 1, REST = 2;
        private final int minX, maxX, minZ, maxZ, part;
        private int x, z;
        private boolean done;

        private Task(int minX, int maxX, int minZ, int maxZ, int part) {
            this.minX = x = minX;
            this.maxX = maxX;
            this.minZ = z = minZ;
            this.maxZ = maxZ;
            this.part = part;
            skip();
        }

        private int count() {
            int all = (maxX - minX + 1) * (maxZ - minZ + 1), even = even(minX, maxX) * even(minZ, maxZ);
            return part == ALL ? all : part == COARSE ? even : all - even;
        }

        private static int even(int min, int max) {
            return (max >> 1) - (min - 1 >> 1);
        }

        private void step() {
            if (++x > maxX) {
                x = minX;
                done = ++z > maxZ;
            }
        }

        private void skip() {
            while (!done && part != ALL && ((x | z) & 1) == 0 != (part == COARSE)) step();
        }

        private long next() {
            long place = pack(x, z);
            step();
            skip();
            return place;
        }
    }
}
