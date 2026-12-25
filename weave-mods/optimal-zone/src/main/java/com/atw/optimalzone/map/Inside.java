package com.atw.optimalzone.map;

import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Notices when the player is in a cave or a building and then keeps a map of that place ready, cut open below its ceiling.
 * It is a map of its own beside the one of the surface, so changing over is a matter of drawing the other one.
 * <p>
 * Inside means: something solid is overhead, and in most directions there is a wall before there is sky. A tree, a bridge or an
 * overhang fails the second part. A place has to stay like that for a moment before the map changes, in both directions.
 */
public final class Inside {
    /** Of so many directions this many have to be closed to go in, are closed in what is clearly a room, and have to stay closed. */
    private static final int WAYS = 16, ENTER = 11, SURE = 15, STAY = 8;
    /** Ticks until the map changes. */
    static final int SURE_TICKS = 8, ENTER_TICKS = 16, LEAVE_TICKS = 10, SKY_TICKS = 40;
    /** Who comes straight back, as in a doorway, waits so much longer. */
    static final int AGAIN_TICKS = 15, AGAIN_WITHIN = 100;
    /** A place with a cover but no walls opens in the map of the surface after the first, and closes after the second. */
    private static final int COVER_TICKS = 30, UNCOVER_TICKS = 30;
    /** So many blocks around the player the room itself has to be found before its map comes. It is not waited for longer than so many ticks, which only a busy computer needs: the old map is right until then, the new one would have holes. */
    static final int KNOWN = 32;
    private static final int WAIT_IN = 60, WAIT_OUT = 10;
    private static final int PROBE_EVERY = 4;
    /** How far a direction is followed, by the height of the ceiling, and how many columns under the sky end it. */
    private static final int NEAR = 8, FAR = 32, SKY_COLUMNS = 3;
    /** The slice ends at least and at most this far above the feet. A change of its height has to last. */
    private static final int CUT_LEAST = 3, CUT_MOST = 12, CUT_TICKS = 8, CUT_JUMP = 4;
    /** What a tick may spend on finding the room: while its map is shown, and before that. */
    private static final long FIND_NANOS = 150000, FIRST_NANOS = 400000, PREPARE_NANOS = 1500000;
    private static final int PREPARE_SAMPLES = TerrainCache.FILL_SAMPLES;
    /** A new pass comes early after this many blocks, but never sooner than after so many ticks. */
    private static final int WALKED = 8, PASS_TICKS = 8, REST_LEAST = 20, REST_MOST = 100;
    private static final double[] WAY_X = new double[WAYS], WAY_Z = new double[WAYS];

    static {
        for (int i = 0; i < WAYS; i++) {
            WAY_X[i] = Math.cos(2 * Math.PI * (i + 0.5) / WAYS);
            WAY_Z[i] = Math.sin(2 * Math.PI * (i + 0.5) / WAYS);
        }
    }

    private final MapSheet.Maker maker;
    private final Consumer<String> log;
    private final int[] ceilings = new int[2 * WAYS + 1];
    private TerrainCache cache;
    private Slice slice;
    private Object world;
    private boolean inside, trying, covered, opened;
    private int probeIn, closed, enterTicks, leaveTicks, skyTicks, coverTicks, uncoverTicks, sinceChange = AGAIN_WITHIN;
    private int level, cut = Ground.NONE, cutTicks, sincePass;
    /** The slice changed its height since the last pass began. */
    private boolean stale;
    private int waited;
    private final MapChange change = new MapChange();
    /** What the last tick took, for measurements. */
    public long nanos;

    public Inside(MapSheet.Maker maker, Consumer<String> log) {
        this.maker = maker;
        this.log = log;
    }

    /** Costs nothing when there is nothing to forget, so it can be called on every tick. */
    public void reset() {
        if (world == null) return;
        world = null;
        inside = trying = covered = opened = false;
        probeIn = closed = enterTicks = leaveTicks = skyTicks = coverTicks = uncoverTicks = cutTicks = sincePass = 0;
        sinceChange = AGAIN_WITHIN;
        cut = Ground.NONE;
        stale = false;
        waited = 0;
        change.set(false);
        if (cache != null) cache.reset();
        if (slice != null) slice.clear();
    }

    /** Whether the map to draw is cache(), or will be at the end of the change that is going on. */
    public boolean active() {
        return change.running() ? inside : change.resting(true);
    }

    /** Once per tick, after the map of the surface: whether the map changes now. sight is how many blocks away the farthest place on it is. */
    public void show(TerrainCache surface, int sight) {
        if (world == null || change.resting(inside)) { waited = 0; return; }
        // Not while the player is within a block, where no room begins.
        if (inside && (slice.size() == 0 || !cache.canDraw()) || !surface.canDraw()) return;
        boolean known = inside ? slice.knows(KNOWN) && cache.knows(sight) : surface.knows(sight);
        if (!change.running() && !known && ++waited < (inside ? WAIT_IN : WAIT_OUT)) return;
        waited = 0;
        change.aim(inside, System.nanoTime());
    }

    /** What to draw: one of the two maps, or both while they change. */
    public MapChange change() {
        return change;
    }

    public TerrainCache cache() {
        return cache;
    }

    /** Blocks per map pixel: the big map comes closer inside, because its map of the room is smaller than the one of the surface. */
    public double bigScale(double chosen) {
        return change.room() == 0 || chosen <= 1 ? chosen : Math.pow(chosen, 1 - change.room());
    }

    /** Where the map of the surface opens around the player, one block above the feet, or NONE. */
    public int opening(double feet) {
        return opened ? floor(feet) + 1 : Ground.NONE;
    }

    /** Once per tick, before the map of the surface. */
    public void tick(Object currentWorld, Ground ground, double x, double feet, double z, boolean angled) {
        long start = System.nanoTime();
        if (world != currentWorld) {
            reset();
            world = currentWorld;
            make();
        }
        int bx = floor(x), bz = floor(z), at = floor(feet + 0.01);
        if (ground.loaded(bx, bz)) {
            covered = covered(ground, bx, at + 1, bz);
            if (--probeIn <= 0 && (covered || inside)) {
                probeIn = PROBE_EVERY;
                probe(ground, x, at, z);
            }
            decide();
        }
        ground.release();
        if (inside || trying) prepare(ground, x, at, z, feet, angled, start);
        nanos = System.nanoTime() - start;
    }

    private void decide() {
        // Where a room may come the surface does not open first, and after one it does not open on the way out: one change, not two.
        if (change.resting(true)) opened = false;
        if (covered) {
            uncoverTicks = 0;
            if (inside || closed >= ENTER) coverTicks = Math.min(0, coverTicks);
            else if (++coverTicks >= COVER_TICKS) opened = true;
        } else {
            coverTicks = Math.min(0, coverTicks);
            if (++uncoverTicks >= UNCOVER_TICKS) opened = false;
        }
        boolean tried = trying;
        trying = false;
        int again = ++sinceChange < AGAIN_WITHIN ? AGAIN_TICKS : 0;
        if (inside) {
            skyTicks = covered ? 0 : skyTicks + 1;
            leaveTicks = closed < STAY ? leaveTicks + 1 : 0;
            if (leaveTicks < LEAVE_TICKS + again && skyTicks < SKY_TICKS) return;
            inside = false;
            enterTicks = sinceChange = 0;
            coverTicks = -AGAIN_TICKS;
        } else if (covered && closed >= ENTER) {
            trying = true;
            if (!tried && change.resting(false)) slice.renew();
            if (++enterTicks < (closed >= SURE ? SURE_TICKS : ENTER_TICKS) + again) return;
            inside = true;
            trying = false;
            leaveTicks = skyTicks = sinceChange = 0;
        } else {
            enterTicks = 0;
            if (!covered) closed = 0;
        }
    }

    /** Whether there is something solid above y. Leaves and water do not count. */
    static boolean covered(Ground ground, int x, int y, int z) {
        for (int at = ground.below(x, Integer.MAX_VALUE, z); at > y; at = ground.below(x, at - 1, z)) if (ground.matter(x, at, z) == Ground.SOLID) return true;
        return false;
    }

    /** Looks around at the height of the head: how many directions are closed, and how high the ceiling is. */
    private void probe(Ground ground, double x, int at, double z) {
        int head = at + 1, count = 0;
        ceilings[count++] = ceiling(ground, floor(x), head, floor(z), at);
        int far = Math.min(FAR, Math.max(NEAR, (ceilings[0] - at) * 3 / 2));
        closed = 0;
        for (int way = 0; way < WAYS; way++) {
            int sky = 0;
            boolean wall = false;
            for (int i = 1; i <= far && sky < SKY_COLUMNS; i++) {
                int px = floor(x + WAY_X[way] * i), pz = floor(z + WAY_Z[way] * i);
                if (!ground.loaded(px, pz)) break;
                wall = ground.matter(px, head, pz) == Ground.SOLID;
                if (wall) break;
                if (!covered(ground, px, head, pz)) sky++;
                else if (i == 2 || i == 4) ceilings[count++] = ceiling(ground, px, head, pz, at);
            }
            if (wall || sky < SKY_COLUMNS) closed++;
        }
        // On the way out there is no ceiling to go by, and the room is still in the picture.
        if (!covered || closed < STAY) return;
        // Half of the ceiling around is lower than this. A stairwell or a gap does not lift it to the next floor.
        Arrays.sort(ceilings, 0, count);
        want(at, Math.max(at + CUT_LEAST, Math.min(at + CUT_MOST, ceilings[(count - 1) / 2] - 1)));
    }

    private static int ceiling(Ground ground, int x, int head, int z, int at) {
        for (int y = head + 1; y <= at + CUT_MOST; y++) if (ground.matter(x, y, z) == Ground.SOLID) return y;
        return at + CUT_MOST + 1;
    }

    /** A jump must not move the slice, stairs must. */
    private void want(int at, int height) {
        if (cut == Ground.NONE || !inside && !trying || Math.abs(at - level) >= CUT_JUMP) cutTicks = CUT_TICKS;
        else if (at == level && height == cut) cutTicks = 0;
        else cutTicks += PROBE_EVERY;
        if (cutTicks < CUT_TICKS) return;
        cutTicks = 0;
        if (at == level && height == cut) return;
        level = at;
        cut = height;
        stale = true;
    }

    /** On joining a world, not at the first door: it takes about 4 MB and the length of a frame or two. */
    private void make() {
        if (cache != null) return;
        slice = new Slice((bx, bz) -> cache.refresh(bx, bz));
        cache = TerrainCache.inside(maker, log, slice);
        cache.make();
    }

    private void prepare(Ground ground, double x, int at, double z, double feet, boolean angled, long start) {
        cache.setDiorama(angled);
        int bx = floor(x), bz = floor(z);
        sincePass++;
        int away = Math.max(Math.abs(bx - slice.centerX()), Math.abs(bz - slice.centerZ()));
        boolean due = !slice.begun() || !slice.whole() && !slice.running() || sincePass >= PASS_TICKS && (stale || away >= WALKED)
                || !slice.running() && (away > 0 || sincePass >= Math.max(REST_LEAST, Math.min(REST_MOST, slice.size() / 200)));
        if (due) {
            int before = slice.cut();
            slice.begin(ground, bx, level, bz, cut);
            if (before != Ground.NONE && before != slice.cut()) cache.recut(before, slice.cut());
            sincePass = 0;
            stale = false;
        }
        // Until it is shown it may take more, to be ready soon.
        boolean shown = inside && !change.resting(false);
        slice.step(ground, System.nanoTime() + (shown && slice.whole() ? FIND_NANOS : FIRST_NANOS));
        long left = (shown ? TerrainCache.BUDGET_NANOS : PREPARE_NANOS) - (shown ? System.nanoTime() - start : 0);
        // The full share also allows it to catch up after a change of place.
        if (shown && !cache.isWarm()) left = TerrainCache.BUDGET_NANOS;
        cache.tick(world, ground, x, feet, z, Ground.NONE, left, shown ? TerrainCache.MOST_SAMPLES : PREPARE_SAMPLES);
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
