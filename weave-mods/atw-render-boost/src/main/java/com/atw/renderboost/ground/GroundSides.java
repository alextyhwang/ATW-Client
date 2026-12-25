package com.atw.renderboost.ground;

import com.atw.renderboost.MacOptions;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.util.Vec3;

/**
 * One layer of one piece, its quads sorted by the way they look. Those that all look away from the camera need not be sent: the graphics card would throw them
 * away one by one. Sorted on the thread that built the piece. Quads of the same direction keep their order, since some lie on top of each other.
 *
 * In the layers with holes those come first whose picture has none ({@link Holes}): most of all the top and the sides of grass, which stands there because of
 * the green edge over its sides.
 */
public final class GroundSides {
    /** Not on a Mac: there each piece in a draw costs more than the corners it saves. Sorted when built, so that the switch below works for ground that is there already. */
    private static final boolean SORT = Ground.on && Boolean.parseBoolean(System.getProperty("atw.ground.sides", String.valueOf(!MacOptions.mac())));
    public static boolean on = SORT;
    /** Bytes 0 to 11 of a corner are its place. OptiFine's shader packs use longer corners, which stay unsorted. */
    static final int CORNER = 7, QUAD = CORNER * 4;
    /** West, north, down, all others, up, south, east: what a camera sees lies together more often. */
    static final int WEST = 0, NORTH = 1, DOWN = 2, OTHER = 3, UP = 4, SOUTH = 5, EAST = 6;
    private static final int[][] SIDE = {{WEST, EAST}, {DOWN, UP}, {NORTH, SOUTH}};
    /** The camera moves a little between Minecraft's own sums and what the card gets. */
    private static final float SLACK = 0.125F;
    private static final ThreadLocal<int[][]> SPACE = ThreadLocal.withInitial(() -> new int[3][]);

    /** Sides without holes and then those with some, each by the way they look. */
    static final int WAYS = 7, ALL = WAYS * 2;
    /** Corners before each side, and all at the end. */
    final int[] from = new int[ALL + 1];
    /** The plane seen first: the lowest one that looks up, the highest one that looks down. */
    final float[] plane = new float[ALL];

    /** After a piece was built, on its thread. */
    public static void sort(WorldRenderer built, int layer) {
        GroundMesh mesh = (GroundMesh) built;
        mesh.atw$sides(null);
        if (!SORT || layer == Ground.WATER || built.getVertexFormat().getNextOffset() != CORNER * 4) return;
        int quads = built.getVertexCount() / 4;
        if (quads < 8 || quads * 4 != built.getVertexCount()) return;
        ByteBuffer bytes = built.getByteBuffer();
        IntBuffer ints = bytes.duplicate().order(bytes.order()).asIntBuffer();
        int[][] space = SPACE.get();
        int size = quads * QUAD;
        if (space[0] == null || space[0].length < size) { space[0] = new int[size + size / 2]; space[1] = new int[size + size / 2]; space[2] = new int[quads + quads / 2 + 1]; }
        ints.get(space[0], 0, size);
        GroundSides sides = new GroundSides();
        sides.sort(space[0], space[1], space[2], quads, layer == 0 ? null : Holes.now(), PackedGround.WANTED);
        ints.clear();
        ints.put(space[1], 0, size);
        mesh.atw$sides(sides);
    }

    /** Holes null: nothing here has any. */
    void sort(int[] in, int[] out, int[] side, int quads, Holes holes, boolean packed) {
        for (int i = 0; i < ALL; i++) plane[i] = i % WAYS < OTHER ? Float.NEGATIVE_INFINITY : Float.POSITIVE_INFINITY;
        for (int quad = 0; quad < quads; quad++) {
            int which = side(in, quad * QUAD, holes == null || holes.none(in, quad * QUAD) ? 0 : WAYS, packed);
            side[quad] = which;
            from[which + 1] += 4;
        }
        for (int i = 1; i <= ALL; i++) from[i] += from[i - 1];
        int[] at = from.clone();
        for (int quad = 0; quad < quads; quad++) {
            int which = side[quad];
            System.arraycopy(in, quad * QUAD, out, at[which] * CORNER, QUAD);
            at[which] += 4;
        }
    }

    private int side(int[] in, int at, int first, boolean packed) {
        // What cannot be packed stands with those that look everywhere, which are drawn from OptiFine's own buffer.
        if (packed && !PackedGround.fits(in, at)) return first + OTHER;
        for (int axis = 0; axis < 3; axis++) {
            int p = in[at + axis];
            if (p != in[at + CORNER + axis] || p != in[at + 2 * CORNER + axis] || p != in[at + 3 * CORNER + axis]) continue;
            int u = (axis + 1) % 3, v = (axis + 2) % 3;
            float du = f(in, at, 2, u) - f(in, at, 0, u), dv = f(in, at, 2, v) - f(in, at, 0, v), eu = f(in, at, 3, u) - f(in, at, 1, u), ev = f(in, at, 3, v) - f(in, at, 1, v);
            float way = du * ev - dv * eu, place = Float.intBitsToFloat(p);
            if (!(Math.abs(way) > 1e-6F) || !convex(in, at, u, v, way)) return first + OTHER;
            int look = SIDE[axis][way > 0 ? 1 : 0], which = first + look;
            plane[which] = look < OTHER ? Math.max(plane[which], place) : Math.min(plane[which], place);
            return which;
        }
        return first + OTHER;
    }

    /** Both triangles of the quad look the same way. A twisted one shows a side each way. */
    private static boolean convex(int[] in, int at, int u, int v, float way) {
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3, k = (i + 2) & 3;
            float turn = (f(in, at, j, u) - f(in, at, i, u)) * (f(in, at, k, v) - f(in, at, j, v)) - (f(in, at, j, v) - f(in, at, i, v)) * (f(in, at, k, u) - f(in, at, j, u));
            if (turn * way < 0) return false;
        }
        return true;
    }

    private static float f(int[] in, int at, int corner, int axis) { return Float.intBitsToFloat(in[at + corner * CORNER + axis]); }

    /** With the bytes the sides go along to the graphics card's part. */
    public static void hand(Object buffer, WorldRenderer built) {
        if (buffer instanceof GroundPart) ((GroundPart) buffer).atw$sides(((GroundMesh) built).atw$sides());
    }

    // ---- Drawing ----

    private static double eyeX, eyeY, eyeZ;

    /** Where the picture is really taken from: behind the player in third person, and moved a little by view bobbing. */
    static void look(double x, double y, double z) {
        Vec3 off = ActiveRenderInfo.getPosition();
        eyeX = x + off.xCoord;
        eyeY = y + off.yCoord;
        eyeZ = z + off.zCoord;
    }

    void add(Ground.Group group, int position) {
        float x = (float) (eyeX - group.x), y = (float) eyeY, z = (float) (eyeZ - group.z);
        for (int first = 0; first < ALL; first += WAYS) {
            if (from[first + WAYS] == from[first]) continue;
            int seen = seen(x, y, z, first);
            Ground.Ranges to = first == 0 ? group.plain : group.holes, odd = !PackedGround.WANTED ? to : first == 0 ? group.plainOdd : group.holesOdd;
            for (int i = 0; i < WAYS; i++) if ((seen >> i & 1) != 0 && from[first + i + 1] > from[first + i]) (i == OTHER ? odd : to).add(position + from[first + i], from[first + i + 1] - from[first + i], true);
        }
    }

    void addAll(Ground.Group group, int position) {
        if (from[WAYS] > 0) (PackedGround.WANTED ? group.plainOdd : group.plain).add(position, from[WAYS], true);
        if (from[ALL] > from[WAYS]) (PackedGround.WANTED ? group.holesOdd : group.holes).add(position + from[WAYS], from[ALL] - from[WAYS], true);
    }

    int seen(float x, float y, float z, int first) {
        int seen = 1 << OTHER;
        if (x < plane[first + WEST] + SLACK) seen |= 1 << WEST;
        if (z < plane[first + NORTH] + SLACK) seen |= 1 << NORTH;
        if (y < plane[first + DOWN] + SLACK) seen |= 1 << DOWN;
        if (y > plane[first + UP] - SLACK) seen |= 1 << UP;
        if (z > plane[first + SOUTH] - SLACK) seen |= 1 << SOUTH;
        if (x > plane[first + EAST] - SLACK) seen |= 1 << EAST;
        return seen;
    }
}
