package com.atw.renderboost.load;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkCompileTaskGenerator;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;

/**
 * Pieces of ground in which the player places or breaks a block. They have to be on the screen in the frame of that tick, so OptiFine builds them in it, one
 * after the other, while everything waits. Here helpers begin right after the player's clicks, beside the rest of the tick. Where OptiFine would build, the
 * finished piece is collected, or waited for: the same place, the same frame, and all pieces of an edge before anything is drawn.
 */
public final class OwnBlocks {
    /** Read in every frame, so that a test can compare within one game. */
    public static boolean on = Loading.on("own");
    /** About what building a piece takes on a slow computer. A helper that needs longer was pushed aside by another program, and it is quicker to build the piece ourselves. */
    private static final long LONGEST = 4_000_000L;
    /** Squared blocks to the middle of a piece. Those further away than 768 OptiFine leaves to the helpers anyway. */
    private static final double NEAR = 740;
    private static final Field QUEUE = Loading.queue("queueChunkUpdates"), FREE = Loading.queue("queueFreeRenderBuilders");
    private static final List<RenderChunk> changed = new ArrayList<>();
    private static final Map<RenderChunk, ChunkCompileTaskGenerator> begun = new IdentityHashMap<>();
    /** For tests: given to a helper, ready when needed, waited for, built as before, and of these those that changed once more. */
    public static int handed, ready, waited, alone, again;
    public static long waiting;

    private OwnBlocks() {}

    /** Something in this piece changed. What a helper began before that is worth nothing. */
    public static void marked(RenderChunk piece, boolean own) {
        if (!own && begun.isEmpty() || !Minecraft.getMinecraft().isCallingFromMinecraftThread()) return;
        if (begun.remove(piece) != null) again++;
        if (own && on && !changed.contains(piece)) changed.add(piece);
    }

    /** In the tick, after the player's clicks. */
    public static void hand(ChunkRenderDispatcher builders) {
        // Not in view since: it is still marked and is built when it comes into view.
        begun.clear();
        if (changed.isEmpty()) return;
        Entity eye = Minecraft.getMinecraft().getRenderViewEntity();
        if (on && eye != null && !Loading.first()) {
            int free = Loading.size(FREE, builders) - Loading.size(QUEUE, builders);
            for (RenderChunk piece : changed) {
                if (free <= 0) break;
                if (!piece.isNeedsUpdate() || !near(piece.getPosition(), eye) || !((Object) piece instanceof LoadPiece)) continue;
                if (!builders.updateChunkLater(piece)) break;
                ChunkCompileTaskGenerator task = ((LoadPiece) (Object) piece).atw$task();
                if (task == null) continue;
                begun.put(piece, task);
                handed++;
                free--;
            }
        }
        changed.clear();
    }

    private static boolean near(BlockPos piece, Entity eye) {
        return piece.add(8, 8, 8).distanceSq(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ) < NEAR;
    }

    /** Where OptiFine builds a piece at once. */
    public static boolean build(ChunkRenderDispatcher builders, RenderChunk piece) {
        ChunkCompileTaskGenerator task = begun.remove(piece);
        if (task != null && collect(builders, piece, task)) return true;
        alone++;
        return builders.updateChunkNow(piece);
    }

    private static boolean collect(ChunkRenderDispatcher builders, RenderChunk piece, ChunkCompileTaskGenerator task) {
        // No helper came to it yet, so we are faster.
        if (task.getStatus() == ChunkCompileTaskGenerator.Status.PENDING && Loading.take(QUEUE, builders, task)) return false;
        long from = 0;
        while (((LoadPiece) (Object) piece).atw$task() == task && !task.isFinished()) {
            // The last of its parts that is sent also puts the piece in its place.
            if (task.getCompiledChunk() != null && piece.getCompiledChunk() == task.getCompiledChunk()) {
                if (from == 0) ready++; else { waited++; waiting += System.nanoTime() - from; }
                return true;
            }
            if (builders.runChunkUploads(0)) continue;
            long now = System.nanoTime();
            if (from == 0) from = now; else if (now - from > LONGEST) return false;
            Thread.yield();
        }
        return false;
    }

    /** One line for the lab. */
    public static String report() {
        String line = "handed=" + handed + " ready=" + ready + " waited=" + waited + " for=" + Math.round(waiting / 1e3 / Math.max(1, waited)) + "us alone=" + alone + " again=" + again;
        handed = ready = waited = alone = again = 0;
        waiting = 0;
        return line;
    }
}
