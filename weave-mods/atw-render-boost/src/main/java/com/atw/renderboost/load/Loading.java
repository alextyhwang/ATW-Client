package com.atw.renderboost.load;

import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import com.atw.renderboost.ground.GroundSearch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.chunk.CompiledChunk;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.client.renderer.chunk.SetVisibility;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ClassInheritanceMultiMap;
import net.minecraft.world.chunk.Chunk;

/**
 * How the ground gets on the screen after a change of world, and that all of it does. The parts are in the README of this module; -Datw.ground.load names
 * those that are on, for comparisons.
 */
public final class Loading {
    /** How long finished pieces may be sent to the graphics card in a frame until the first view is whole. One always is sent. And a frame at 250 FPS. */
    private static final long EARLY = 10_000_000L, FRAME = 4_000_000L, MOST = 20_000_000_000L;
    /** Not final, so that a test can compare within one game. */
    static boolean PACE = on("pace"), AIR = on("air"), AGAIN = on("again"), SEARCH = on("search");
    static final int BUILDERS = Math.max(1, Runtime.getRuntime().availableProcessors() - 2);
    /** Pieces that wait for a builder, and finished ones that wait to be sent. */
    private static final Field BUILD = PACE ? queue("queueChunkUpdates") : null, SEND = PACE ? queue("queueChunkUploads") : null;
    private static CompiledChunk air;
    private static WorldClient world;
    private static long since, before;
    private static boolean whole;
    /** What the last search for ground in view met: pieces with something in them, and pieces that are not finished yet. */
    static int drawn, waiting;
    /** What would have stayed empty without us, since the last line in the log. */
    static int early, twice;
    private static boolean looked;
    /** Searches that have to be made, whether the player moves or not. */
    private static volatile int owed;
    private static volatile long until;

    private Loading() {}

    public static boolean on(String part) { return ("," + System.getProperty("atw.ground.load", "place,again,search,air,pace,own,spare") + ",").contains("," + part + ","); }

    /** True until the first view after a change of world is whole. Then a few long frames are fine. */
    static boolean first() {
        WorldClient now = Minecraft.getMinecraft().theWorld;
        if (now != world) { world = now; since = System.nanoTime(); whole = false; }
        if (!whole && (System.nanoTime() - since > MOST || drawn > 0 && waiting == 0 && Arrival.quiet())) whole = true;
        return !whole;
    }

    /**
     * How much OptiFine may give to the builders in this frame. By itself one or two pieces a frame, however long that is. Until the first view is whole now
     * as much as they can take; afterwards as many in a second as at 250 FPS. Not while others wait to be built or sent: a block that changes near the player
     * would wait behind them.
     */
    public static int pace(int chosen, Set<?> open, Object builders) {
        if (!PACE) return chosen;
        // By time and not by number, see there.
        if (SpareTime.limited() && !first()) return 1000;
        long now = System.nanoTime(), took = now - before;
        before = now;
        if (open.size() <= 2) return chosen;
        int queued = size(BUILD, builders), unsent = size(SEND, builders);
        if (queued < 0 || unsent < 0) return chosen;
        return first() ? unsent < BUILDERS * 4 ? Math.max(chosen, BUILDERS * 6) : chosen : playing(chosen, queued + unsent, took);
    }

    static int playing(int chosen, int before, long took) { return before == 0 ? (int) (chosen * Math.max(1, Math.min(4, took / FRAME))) : chosen; }

    static Field queue(String name) {
        try {
            Field field = ChunkRenderDispatcher.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException other) {
            System.out.println("[ATW Render Boost] Loading of the ground: no " + name + ", what needs it stays OptiFine's");
            return null;
        }
    }

    static boolean take(Field queue, Object builders, Object one) {
        try { return queue != null && ((Collection<?>) queue.get(builders)).remove(one); }
        catch (IllegalAccessException | RuntimeException other) { return false; }
    }

    static int size(Field queue, Object builders) {
        try { return queue == null ? -1 : ((Collection<?>) queue.get(builders)).size(); }
        catch (IllegalAccessException | RuntimeException other) { return -1; }
    }

    /** Until when finished pieces may be sent to the graphics card in this frame. OptiFine sends all there are; while playing there are few. */
    public static long until(long theirs) { return PACE && first() ? Math.min(theirs, System.nanoTime() + EARLY) : SpareTime.until(theirs); }

    /**
     * A place of the renderer's grid now stands for another piece of ground. Minecraft forgets to have it built: one that was looked at before the server had
     * said where the player is stayed empty for good, and hid what lies behind.
     */
    public static void moved(RenderChunk piece) {
        if (!piece.isNeedsUpdate() && filled(piece)) early++;
        // For a tick the camera glides from the old place to the new one, and a search from in between finds nothing.
        until = System.nanoTime() + 150_000_000L;
        owed = 3;
    }

    /** Ground came to a piece that was empty, so it is in no list. Minecraft searches again only when the player moves. */
    public static void marked(RenderChunk piece) {
        if (!SEARCH || owed > 0 || !piece.getCompiledChunk().isEmpty()) return;
        owed = 1;
    }

    /** At the start of a frame: whether to search although nothing moved. */
    public static boolean owed() {
        if (GroundSearch.late()) return true;
        if (!SEARCH || owed == 0) return false;
        if (System.nanoTime() > until && !gliding(Minecraft.getMinecraft().getRenderViewEntity())) owed--;
        return true;
    }

    /** After a hitch the camera may still be on its way when the time is over. */
    private static boolean gliding(Entity eye) { return eye != null && (eye.lastTickPosX != eye.posX || eye.lastTickPosY != eye.posY || eye.lastTickPosZ != eye.posZ); }

    /** What our own search ({@link com.atw.renderboost.ground.GroundSearch}) has in view: pieces with something in them, and pieces that are not finished yet. */
    public static void met(int full, int open) {
        drawn = full;
        waiting = open;
        looked = true;
    }

    /** A search begins. */
    public static void search() { drawn = waiting = 0; looked = true; }
    /** Whether there was a search at all: without one, as in another OptiFine, the counts say nothing. */
    static boolean looked() { return looked; }

    /** The search has come to this piece. Air needs no builder: it is done at once, so the search sees through it in the same frame and not one piece further in each. */
    public static CompiledChunk reached(RenderChunk piece) {
        CompiledChunk built = piece.getCompiledChunk();
        if (built == CompiledChunk.DUMMY) {
            if (AIR && piece.isNeedsUpdate() && (Object) piece instanceof LoadPiece && ((LoadPiece) piece).atw$always().isEmpty() && !filled(piece)) {
                piece.setCompiledChunk(air());
                piece.setNeedsUpdate(false);
                return air;
            }
            waiting++;
        } else if (!built.isEmpty()) drawn++;
        // Blocks came to a piece that was empty: it is not finished either.
        else if (piece.isNeedsUpdate() && filled(piece)) waiting++;
        return built;
    }

    private static boolean filled(RenderChunk piece) {
        BlockPos at = piece.getPosition();
        WorldClient now = Minecraft.getMinecraft().theWorld;
        return now != null && !now.getChunkFromBlockCoords(at).getAreLevelsEmpty(at.getY(), at.getY() + 15);
    }

    /** What a builder makes of a piece without blocks: nothing in it, and to be seen through from every side to every other. */
    private static CompiledChunk air() {
        if (air == null) {
            SetVisibility all = new SetVisibility();
            all.setAllVisible(true);
            CompiledChunk made = new CompiledChunk();
            made.setVisibility(all);
            air = made;
        }
        return air;
    }

    /**
     * A chunk came once more in place of an older one. OptiFine remembers the chunk of each piece for as long as that says it is loaded, and nobody told the
     * old one: a map that was sent empty first and then with its blocks stayed empty. Who stood in the old one stands in the new one.
     */
    public static Chunk replaced(Chunk now, Chunk old, List<?> all) {
        if (!AGAIN || old == null || old == now || old.isEmpty()) return now;
        if (old.getAreLevelsEmpty(0, 255)) twice++;
        old.setChunkLoaded(false);
        all.remove(old);
        for (ClassInheritanceMultiMap<Entity> level : old.getEntityLists()) for (Entity one : level.toArray(new Entity[0])) {
            level.remove(one);
            if (one.addedToChunk && !one.isDead) now.addEntity(one);
        }
        return now;
    }
}
