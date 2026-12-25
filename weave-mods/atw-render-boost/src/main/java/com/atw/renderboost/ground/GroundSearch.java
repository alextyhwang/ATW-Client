package com.atw.renderboost.ground;

import com.atw.renderboost.load.Loading;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.ViewFrustum;
import net.minecraft.client.renderer.chunk.CompiledChunk;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;
import net.minecraft.world.chunk.Chunk;

/**
 * Which pieces of ground are in view, without walking through them again whenever the camera turns.
 *
 * OptiFine starts at the camera's piece and goes from neighbor to neighbor through openings, for every new direction of the camera. Here the walk ignores the
 * direction. Its result, everything that can be reached from the piece the camera is in, holds until the camera enters another piece or an opening somewhere
 * changes. Each frame only asks which of these are in the picture.
 *
 * A path only leads away from the camera, as sight does. So all ways into a piece are known before it is its turn, and it lets through what any of them
 * would. That is never less than OptiFine's walk finds.
 *
 * OptiFine keeps 36 answers for a piece but shifts by 32 at most, so four of them say yes when others do, and it draws ground nobody can see. Entities stay
 * with that wider result, since outlines show players behind walls. Ground takes the true one. Both come from the same walk.
 *
 * Of that only what a straight look can reach is drawn, see {@link StraightLooks}.
 *
 * While ground arrives, nearly every frame has a new piece that opens the way to others. A walk for each would make these frames longer, and the ground
 * later. So such walks wait a little, all others are made at once.
 */
public final class GroundSearch {
    public static boolean on = !"false".equals(System.getProperty("atw.ground.search"));
    /** For tests: OptiFine searches too, and what we would have missed or shown beyond it is counted. */
    public static boolean check;
    public static long walks, asked, reached, missed, beyond, shown, hidden;
    private static final EnumFacing[] FACES = EnumFacing.values();
    private static final int[] X = {0, 0, 0, 0, -1, 1}, Y = {-1, 1, 0, 0, 0, 0}, Z = {0, 0, -1, 1, 0, 0};
    private static final int HIGH = 16;
    /** Set by any thread after a piece got other openings or another place. */
    private static volatile boolean changed = true;
    private static Thread walking;
    /** A piece was built for the first time. It hid what lies behind it until now, so that may wait a little. */
    private static volatile boolean grown;
    /** While ground arrives, at most one part in this many of the time goes into walks. */
    static int SHARE = 5;
    private static long walkedAt, walkTook;
    private static boolean late;
    /** The same for what a piece holds. */
    private static volatile boolean touched = true;

    private static Object grid;
    private static int distance, centerX, centerY, centerZ, wide;
    /** One more than the distance: OptiFine's grid follows the player in steps and can lie one piece to a side of the camera. */
    private static int reach;
    private static CompiledChunk[] known = {};
    private static long[] openings = {}, sure = {};
    /** Whether only what a straight look can reach is drawn. */
    public static volatile boolean narrow = !"false".equals(System.getProperty("atw.ground.narrow"));
    /** For tests: what is left out because no straight look reaches it, in the last picture. */
    public static java.util.List<RenderChunk> left;
    /** Set by any thread after a finished piece got a way through it that it did not have. For the straight looks a piece that is not built counts as open, so nothing else can make an answer too small. */
    private static volatile boolean opened;
    /** Changes with that. And when the helper was last asked, after which walk. */
    private static int openingsNow;
    private static long askedAt, askedWalk;
    /** While ways open all the time the helper is not asked more often than this; and than that while they only close and the old answer is just larger than it has to be. */
    private static final long PAUSE = 50_000_000L, LARGER = 250_000_000L;
    // The walk: for each place the faces it was entered through, and the walk that did so.
    private static byte[] entered = {}, surely = {};
    private static int[] stamp = {}, queue = {};
    private static int turn;
    // What was found, nearest first.
    private static RenderChunk[] found = {};
    private static int[] foundX = {}, foundY = {}, foundZ = {}, foundCell = {};
    private static boolean[] seeable = {};
    /** The ways through each piece of the last walk, by its place there, and the highest level that holds anything. */
    private static long[] ways = {};
    private static int top;
    private static int many;
    // Those of them that hold ground, chests or signs, or wait to be built. Most of what is found is air.
    private static int[] held = {};
    private static int holds;
    // The columns of what was found, for entities: Minecraft only says whether a whole column has some.
    private static Chunk[] columns = {};
    private static int[] columnFirst = {}, columnNext = {}, columnAt = {}, crowd = {};
    private static int columnsFound;
    // Blocks of four by four by four pieces, asked together.
    private static byte[] cells = {};
    private static int cellsWide;
    private static final float[] P = new float[24];
    private static java.util.Set<Object> mine;
    private static java.util.List<Object> mineEntities, mineTiles;
    /** For tests: pieces with entities or signs that differ from OptiFine's, and those in another order. */
    public static long lacking, extra, order;

    private GroundSearch() {}

    // ---- Called from RenderChunk, by any thread ----

    public static void compiled(CompiledChunk was, CompiledChunk now) {
        // Air that the walk itself finishes is no news to it.
        if (walking == Thread.currentThread()) return;
        if (was == now) return;
        // While ground arrives this is nearly every call, and such a piece is among the held ones already.
        if (was == CompiledChunk.DUMMY && now != null) {
            if (pack(now) != 0) grown = true;
            return;
        }
        touched = true;
        long before = was == null ? 0 : pack(was), after = now == null ? 0 : pack(now);
        // First this one, which is only looked at together with the other.
        if ((after & ~before) != 0) opened = true;
        if (was == null || now == null || before != after) changed = true;
    }

    /** Whether to search in this frame although nothing moved: a walk was put off. */
    public static boolean late() { return late; }

    /** A piece waits to be built, or does not any more. Only the first can bring one to those that are held. */
    public static void touched(RenderChunk piece) { if (piece.isNeedsUpdate()) touched = true; }

    /** Another world, or none: nothing of the old one stays. */
    public static void forget() {
        Arrays.fill(found, null);
        Arrays.fill(columns, null);
        Arrays.fill(known, null);
        many = holds = columnsFound = 0;
        grid = null;
        changed = true;
        StraightLooks.forget();
    }

    public static void moved() { changed = true; }

    /** Six rows of six: through which faces one sees, coming in by a face. As OptiFine answers. */
    static long pack(CompiledChunk chunk) {
        long bits = 0;
        for (int in = 0; in < 6; in++) for (int out = 0; out < 6; out++) if (chunk.isVisible(FACES[in], FACES[out])) bits |= 1L << in * 6 + out;
        return bits;
    }

    /** Only what holds both ways. The four wrong answers are right the other way round. */
    static long both(long open) {
        long bits = 0;
        for (int in = 0; in < 6; in++) for (int out = 0; out < 6; out++) if ((open >> in * 6 + out & open >> out * 6 + in & 1) != 0) bits |= 1L << in * 6 + out;
        return bits;
    }

    // ---- Called where OptiFine would search ----

    /** True when the lists are filled. False: OptiFine searches. */
    @SuppressWarnings("unchecked")
    public static boolean run(GroundWorld world, Entity viewer, double part, Object camera, int highest, boolean spectator) {
        late = false;
        if (check) compare(world);
        if (!on || !(camera instanceof GroundCamera)) return false;
        Minecraft game = Minecraft.getMinecraft();
        // F3 and spectators inside blocks see through everything.
        if (!game.renderChunksMany || spectator) return false;
        ViewFrustum pieces = world.atw$grid();
        double eyeX = viewer.lastTickPosX + (viewer.posX - viewer.lastTickPosX) * part, eyeY = viewer.lastTickPosY + (viewer.posY - viewer.lastTickPosY) * part + viewer.getEyeHeight(),
                eyeZ = viewer.lastTickPosZ + (viewer.posZ - viewer.lastTickPosZ) * part;
        BlockPos eye = new BlockPos(eyeX, eyeY, eyeZ);
        int x = eye.getX() >> 4, y = eye.getY() >> 4, z = eye.getZ() >> 4;
        // Above or below the world OptiFine starts from a whole layer. In singleplayer it also names the highest piece with blocks; above it all is air.
        if (pieces == null || y < 0 || y >= HIGH) return false;
        highest = Math.max(highest, y << 4);
        RenderChunk start = at(pieces, x, y, z);
        if (start == null) return false;
        boolean walked = false;
        long now = grown ? System.nanoTime() : 0;
        boolean soon = grown && now - walkedAt >= walkTook * (SHARE - 1);
        if (changed || soon || grid != pieces.renderChunks || x != centerX || y != centerY || z != centerZ || distance != world.atw$distance()) {
            // Before reading: what changes from here on asks for the next walk.
            changed = grown = false;
            if (opened || grid != pieces.renderChunks) {
                opened = false;
                openingsNow++;
            }
            grid = pieces.renderChunks;
            distance = world.atw$distance();
            centerX = x;
            centerY = y;
            centerZ = z;
            walking = Thread.currentThread();
            long began = System.nanoTime();
            try { walk(pieces, start); } finally { walking = null; }
            walkedAt = System.nanoTime();
            walkTook = walkedAt - began;
            walked = true;
        } else late = grown;
        asked++;
        look((GroundCamera) camera);
        List<Object> infos, entities, tiles;
        if (check) { infos = new java.util.ArrayList<>(); entities = new java.util.ArrayList<>(); tiles = new java.util.ArrayList<>(); }
        else {
            world.atw$clear();
            infos = world.atw$infos();
            entities = world.atw$entities();
            tiles = world.atw$tiles();
        }
        int farthest = world.atw$distanceSquared();
        boolean fog = OptiFine.fog();
        if (touched || walked) {
            // Before looking, as above.
            touched = false;
            sort();
        }
        StraightLooks.Answer straight = straight(viewer, eyeX, eyeY, eyeZ);
        if (left != null) left.clear();
        int full = 0, open = 0;
        for (int n = 0; n < holds; n++) {
            int i = held[n];
            if (!inPicture(i, highest, fog, eye, farthest)) continue;
            RenderChunk piece = found[i];
            CompiledChunk compiled = piece.compiledChunk;
            boolean shows = seeable[i] && (straight == null || straight.sees(foundX[i] >> 4, foundY[i] >> 4, foundZ[i] >> 4));
            // Not built before it can be seen: with the wider answer the builders made ground for nobody, and the rest came later for it.
            if (compiled == CompiledChunk.DUMMY && !shows) { if (check) infos.add(((GroundPlace) piece).atw$info()); continue; }
            if (compiled == CompiledChunk.DUMMY) open++; else if (!compiled.isEmpty()) full++;
            Object info = ((GroundPlace) piece).atw$info();
            if (piece.isNeedsUpdate() || !compiled.isEmpty() && shows) infos.add(info);
            else if (!compiled.isEmpty()) {
                hidden++;
                if (check) infos.add(info);
                if (left != null && seeable[i]) left.add(piece);
            }
            if (!compiled.getTileEntities().isEmpty()) tiles.add(info);
        }
        if (!check) Loading.met(full, open);
        int people = 0;
        for (int c = 0; c < columnsFound; c++) {
            Chunk column = columns[c];
            if (!column.isLoaded()) column = columns[c] = ((GroundPlace) found[columnFirst[c]]).atw$chunk();
            if (!OptiFine.entities(column)) continue;
            for (int i = columnFirst[c]; i >= 0; i = columnNext[i]) if (inPicture(i, highest, fog, eye, farthest)) crowd[people++] = i;
        }
        // In the order in which they were found, nearest first, as OptiFine has them.
        if (people > 1) Arrays.sort(crowd, 0, people);
        for (int n = 0; n < people; n++) entities.add(((GroundPlace) found[crowd[n]]).atw$info());
        shown += infos.size();
        if (!check) return true;
        mine = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Object info : infos) mine.add(piece(info));
        mineEntities = pieces(entities);
        mineTiles = pieces(tiles);
        return false;
    }

    /** The helper's newest answer, or null if none holds. Asks for the next one in time. */
    private static StraightLooks.Answer straight(Entity viewer, double x, double y, double z) {
        // Behind the player, or wherever else another mod puts the camera, looks do not begin at the eyes.
        Vec3 from = ActiveRenderInfo.getPosition();
        boolean eyes = narrow && Math.abs(from.xCoord) < 0.4 && Math.abs(from.yCoord - viewer.getEyeHeight()) < 0.4 && Math.abs(from.zCoord) < 0.4;
        StraightLooks.Answer now = eyes ? StraightLooks.now(x, y, z, openingsNow) : null;
        boolean near = now != null && now.far(x, y, z) < StraightLooks.NEXT;
        if (!eyes || near && askedWalk == walks) return now;
        // With a still camera nobody would come back for the answer.
        if (now == null || near) late = true;
        long time = System.nanoTime();
        if (StraightLooks.busy() || (now == null || near) && time - askedAt < (near ? LARGER : PAUSE)) return now;
        StraightLooks.Question one = StraightLooks.question(reach);
        if (one == null) return now;
        askedAt = time;
        askedWalk = walks;
        one.x = x;
        one.y = y;
        one.z = z;
        one.centerX = centerX;
        one.centerY = centerY;
        one.centerZ = centerZ;
        one.world = openingsNow;
        one.top = top;
        System.arraycopy(ways, 0, one.ways, 0, ways.length);
        StraightLooks.ask(one);
        return now;
    }

    private static boolean inPicture(int i, int highest, boolean fog, BlockPos eye, int farthest) {
        byte cell = cells[foundCell[i]];
        if (cell == OUT || foundY[i] > highest) return false;
        if (cell == PART && !seen(foundX[i], foundY[i], foundZ[i], 16)) return false;
        if (!fog || i == 0) return true;
        int dx = eye.getX() - foundX[i], dz = eye.getZ() - foundZ[i];
        return dx * dx + dz * dz <= farthest;
    }

    private static void sort() {
        holds = top = 0;
        for (int i = 0; i < many; i++) {
            RenderChunk piece = found[i];
            CompiledChunk compiled = piece.compiledChunk;
            if (piece.isNeedsUpdate() || compiled == CompiledChunk.DUMMY || !compiled.isEmpty() || !compiled.getTileEntities().isEmpty()) {
                held[holds++] = i;
                top = Math.max(top, foundY[i] >> 4);
            }
        }
    }

    private static RenderChunk at(ViewFrustum pieces, int x, int y, int z) {
        RenderChunk piece = pieces.renderChunks[(Math.floorMod(z, wideOf(pieces)) * HIGH + y) * wideOf(pieces) + Math.floorMod(x, wideOf(pieces))];
        BlockPos place = piece.getPosition();
        return place.getX() == x << 4 && place.getY() == y << 4 && place.getZ() == z << 4 ? piece : null;
    }

    private static int wideOf(ViewFrustum pieces) {
        int length = pieces.renderChunks.length;
        if (length == lengthKnown) return wideKnown;
        lengthKnown = length;
        return wideKnown = (int) Math.round(Math.sqrt(length / (double) HIGH));
    }
    private static int lengthKnown, wideKnown;

    private static void walk(ViewFrustum pieces, RenderChunk start) {
        walks++;
        reach = distance + 1;
        wide = reach * 2 + 1;
        int size = wide * wide * HIGH;
        if (stamp.length != size) {
            stamp = new int[size];
            entered = new byte[size];
            surely = new byte[size];
            seeable = new boolean[size];
            ways = new long[size];
            queue = new int[size];
            found = new RenderChunk[size];
            foundX = new int[size];
            foundY = new int[size];
            foundZ = new int[size];
            foundCell = new int[size];
            held = new int[size];
            crowd = new int[size];
            columnNext = new int[size];
            columns = new Chunk[wide * wide];
            columnFirst = new int[wide * wide];
            columnAt = new int[wide * wide];
            turn = 0;
        }
        if (known.length != pieces.renderChunks.length) {
            known = new CompiledChunk[pieces.renderChunks.length];
            openings = new long[known.length];
            sure = new long[known.length];
        }
        cellsWide = (wide >> 2) + 1;
        if (cells.length != cellsWide * cellsWide * 4) cells = new byte[cellsWide * cellsWide * 4];
        if (++turn == Integer.MAX_VALUE) { Arrays.fill(stamp, 0); turn = 1; }
        int before = many, head = 0, tail = 0, grown = wideOf(pieces);
        many = 0;
        columnsFound = 0;
        Arrays.fill(columnAt, -1);
        Arrays.fill(columns, null);
        // What the walk does not come to is not known, and counts as open.
        Arrays.fill(ways, StraightLooks.ANY);
        int first = place(0, centerY, 0);
        stamp[first] = turn;
        entered[first] = surely[first] = 0;
        queue[tail++] = first;
        RenderChunk[] all = pieces.renderChunks;
        while (head < tail) {
            int node = queue[head++], y = node & 15, row = node >> 4, dx = row % wide - reach, dz = row / wide - reach;
            int index = (Math.floorMod(centerZ + dz, grown) * HIGH + y) * grown + Math.floorMod(centerX + dx, grown);
            RenderChunk piece = all[index];
            BlockPos place = piece.getPosition();
            if (place.getX() != centerX + dx << 4 || place.getZ() != centerZ + dz << 4) continue;
            found[many] = piece;
            foundX[many] = place.getX();
            foundY[many] = y << 4;
            foundZ[many] = place.getZ();
            seeable[many] = node == first || surely[node] != 0;
            int column = columnAt[row];
            if (column < 0) {
                column = columnAt[row] = columnsFound++;
                columns[column] = ((GroundPlace) piece).atw$chunk();
                columnFirst[column] = -1;
            }
            columnNext[many] = columnFirst[column];
            columnFirst[column] = many;
            foundCell[many++] = (((dz + reach) >> 2) * cellsWide + ((dx + reach) >> 2)) * 4 + (y >> 2);
            // Only away from the camera.
            int out = (y <= centerY ? 1 : 0) | (y >= centerY ? 2 : 0) | (dz <= 0 ? 4 : 0) | (dz >= 0 ? 8 : 0) | (dx <= 0 ? 16 : 0) | (dx >= 0 ? 32 : 0);
            int plain = out;
            if (node != first) {
                CompiledChunk compiled = Loading.reached(piece);
                if (known[index] != compiled) { known[index] = compiled; openings[index] = pack(compiled); sure[index] = both(openings[index]); }
                ways[node] = compiled == CompiledChunk.DUMMY ? StraightLooks.ANY : sure[index];
                out &= through(openings[index], entered[node]);
                plain &= through(sure[index], surely[node]);
            }
            for (; out != 0; out &= out - 1) {
                int face = Integer.numberOfTrailingZeros(out), nx = dx + X[face], ny = y + Y[face], nz = dz + Z[face];
                if (ny < 0 || ny >= HIGH || nx < -reach || nx > reach || nz < -reach || nz > reach) continue;
                int next = place(nx, ny, nz);
                if (stamp[next] != turn) { stamp[next] = turn; entered[next] = surely[next] = 0; queue[tail++] = next; }
                entered[next] |= 1 << (face ^ 1);
                if ((plain >> face & 1) != 0) surely[next] |= 1 << (face ^ 1);
            }
        }
        // Do not hold on to pieces of an older world.
        for (int i = many; i < before && i < found.length; i++) found[i] = null;
        reached = many;
    }

    static int through(long open, int faces) {
        int out = 0;
        for (; faces != 0; faces &= faces - 1) out |= (int) (open >> Integer.numberOfTrailingZeros(faces) * 6) & 63;
        return out;
    }

    private static int place(int dx, int y, int dz) { return ((dz + reach) * wide + dx + reach) << 4 | y; }

    // ---- The camera's planes ----

    private static final byte OUT = 0, PART = 1, IN = 2;
    private static double fromX, fromY, fromZ;
    private static boolean everything;

    private static void look(GroundCamera camera) {
        GroundPlanes planes = camera.atw$planes();
        everything = planes.atw$off();
        if (everything) { Arrays.fill(cells, IN); return; }
        float[][] frustum = planes.atw$frustum();
        for (int i = 0; i < 6; i++) System.arraycopy(frustum[i], 0, P, i * 4, 4);
        fromX = camera.atw$x();
        fromY = camera.atw$y();
        fromZ = camera.atw$z();
        for (int cz = 0; cz < cellsWide; cz++) for (int cx = 0; cx < cellsWide; cx++) for (int cy = 0; cy < 4; cy++)
            cells[(cz * cellsWide + cx) * 4 + cy] = cell((centerX - reach + cx * 4) << 4, cy << 6, (centerZ - reach + cz * 4) << 4);
    }

    private static byte cell(int x, int y, int z) {
        float ax = (float) (x - fromX), ay = (float) (y - fromY), az = (float) (z - fromZ);
        byte answer = IN;
        for (int i = 0; i < 24; i += 4) {
            float a = P[i], b = P[i + 1], c = P[i + 2], near = a * ax + b * ay + c * az + P[i + 3], most = near + 64 * (Math.max(a, 0) + Math.max(b, 0) + Math.max(c, 0));
            if (most <= -SLACK) return OUT;
            if (near + 64 * (Math.min(a, 0) + Math.min(b, 0) + Math.min(c, 0)) <= SLACK) answer = PART;
        }
        return answer;
    }

    /** Blocks. Our sum is rounded another way than Minecraft's, and must not lose a piece at the edge for it. */
    private static final float SLACK = 0.01F;

    private static boolean seen(int x, int y, int z, int size) {
        float ax = (float) (x - fromX), ay = (float) (y - fromY), az = (float) (z - fromZ);
        for (int i = 0; i < 24; i += 4) {
            float a = P[i], b = P[i + 1], c = P[i + 2];
            if (a * ax + b * ay + c * az + P[i + 3] + size * (Math.max(a, 0) + Math.max(b, 0) + Math.max(c, 0)) <= -SLACK) return false;
        }
        return true;
    }

    // ---- Tests ----

    private static Object piece(Object info) {
        try {
            java.lang.reflect.Field field = info.getClass().getDeclaredField("renderChunk");
            field.setAccessible(true);
            return field.get(info);
        } catch (ReflectiveOperationException other) { throw new IllegalStateException(other); }
    }

    private static java.util.List<Object> pieces(List<?> infos) {
        java.util.List<Object> all = new java.util.ArrayList<>();
        for (Object info : infos) all.add(piece(info));
        return all;
    }

    private static void differ(java.util.List<Object> ours, java.util.List<Object> theirs) {
        for (Object one : theirs) if (!ours.contains(one)) lacking++;
        for (Object one : ours) if (!theirs.contains(one)) extra++;
        if (ours.size() == theirs.size() && !ours.equals(theirs)) order++;
    }

    private static boolean walked(RenderChunk piece) { for (int i = 0; i < many; i++) if (found[i] == piece) return true; return false; }

    private static void compare(GroundWorld world) {
        if (mine == null) return;
        int theirs = 0;
        for (Object info : world.atw$infos()) {
            theirs++;
            if (mine.contains(piece(info))) continue;
            if (missed++ % 5000 == 0) { RenderChunk piece = (RenderChunk) piece(info); System.out.println("[ATW Render Boost] missed " + piece.getPosition() + " from " + centerX * 16 + "," + centerY * 16 + "," + centerZ * 16 + " compiled=" + (piece.compiledChunk != CompiledChunk.DUMMY) + " update=" + piece.isNeedsUpdate() + " walked=" + walked(piece)); }
        }
        beyond += Math.max(0, mine.size() - theirs);
        differ(mineEntities, pieces(world.atw$entities()));
        differ(mineTiles, pieces(world.atw$tiles()));
        mine = null;
    }

    /** One line for the lab. */
    public static String report() {
        String line = "walks=" + walks + " asked=" + asked + " reached=" + reached + " shown=" + shown / Math.max(1, asked) + " missed=" + missed + " beyond=" + beyond + " lacking=" + lacking + " extra=" + extra + " order=" + order + " hidden=" + hidden / Math.max(1, asked);
        walks = asked = shown = missed = beyond = lacking = extra = order = hidden = 0;
        return line;
    }
}
