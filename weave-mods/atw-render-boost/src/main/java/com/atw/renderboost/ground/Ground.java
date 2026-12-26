package com.atw.renderboost.ground;

import java.util.Arrays;
import java.util.List;
import net.minecraft.client.renderer.GlStateManager;
import net.optifine.render.VboRange;
import net.optifine.render.VboRegion;
import org.lwjgl.opengl.GL15;

/**
 * Draws one layer of the ground from OptiFine's Render Regions with one draw per region.
 *
 * OptiFine keeps the order in which its search found the pieces and draws whenever the next one lies in another region, hundreds of times a frame. Here the
 * pieces of a region come together. Regions are cells of a grid, and along any line of sight the number of cells away from the camera only grows, so sorting
 * the regions by it is a true order from near to far, and for water from far to near. Inside a region the pieces keep OptiFine's order.
 */
public final class Ground {
    public static boolean on = !"false".equals(System.getProperty("atw.ground.regions")), packs = !"false".equals(System.getProperty("atw.pack.regions"));
    /** Read in every frame. */
    public static boolean plain = !"false".equals(System.getProperty("atw.ground.plain"));
    static final int SOLID = 0, WATER = 3, QUADS = 7;
    /** For a comparison: solid ground with one side only in a shadow map. */
    public static boolean sun = true;
    private static final Group[] NONE = {};
    static Group[] groups = NONE;
    static int used;
    private static boolean told;
    /** For tests: draws and pieces since the start. */
    public static long draws, pieces, ranges;

    /** LAB */
    public static int skip;

    private Ground() {}

    /** Whether we draw by region now. Then an area can have several: OptiFine would begin a draw at each change from one to another. */
    public static boolean regions() { return on && com.atw.renderboost.hook.GroundHook.ready() && (packs || !OptiFine.shaders()); }

    /** Pieces of a region's buffer that are drawn with one call. */
    static final class Ranges {
        int n;
        int[] first = new int[256], count = new int[256];

        void add(int from, int size, boolean ordered) {
            if (n > 0) {
                int last = n - 1;
                if (first[last] + count[last] == from) { count[last] += size; return; }
                if (!ordered && from + size == first[last]) { first[last] = from; count[last] += size; return; }
            }
            if (n == first.length) { first = Arrays.copyOf(first, n * 2); count = Arrays.copyOf(count, n * 2); }
            first[n] = from;
            count[n++] = size;
        }
    }

    static final class Group implements Comparable<Group> {
        VboRegion region;
        int x, z, far;
        /** What nobody can see through, and the rest. */
        final Ranges plain = new Ranges(), holes = new Ranges();
        /** The same of what {@link PackedGround} cannot pack. Empty everywhere else. */
        final Ranges plainOdd = new Ranges(), holesOdd = new Ranges();

        @Override public int compareTo(Group other) { return Integer.compare(far, other.far); }
    }
    private static final java.util.Comparator<Group> FARTHEST = (one, other) -> Integer.compare(other.far, one.far);

    /** True when the layer is drawn. False before anything was drawn: OptiFine does it. */
    public static boolean draw(GroundList list, int layer) {
        // With a shader pack the pieces come from OptiFine's own search, once for the shadow map and once for the picture, and the pointers and the draw are its own.
        if (!on || !packs && OptiFine.shaders()) return false;
        List<?> all = list.atw$pieces();
        int size = all.size();
        if (size == 0) return false;
        if (skip != 0 && OptiFine.shaders() && (skip >> layer + (OptiFine.shadowMap() ? 0 : 4) & 1) != 0) { all.clear(); return true; } // LAB
        double x = list.atw$x(), y = list.atw$y(), z = list.atw$z();
        int cellX = (int) Math.floor(x / 256), cellZ = (int) Math.floor(z / 256);
        boolean water = layer == WATER;
        used = 0;
        if (GroundSides.on) GroundSides.look(x, y, z);
        Group last = null;
        for (int i = 0; i < size; i++) {
            GroundPiece piece = (GroundPiece) all.get(i);
            GroundPart part = piece.atw$part(layer);
            VboRegion region = part.atw$region();
            int how = part.atw$mode();
            if (region == null || how != 0 && how != QUADS) { forget(); return false; }
            VboRange range = part.atw$range();
            if (range.size <= 0 || range.position < 0) continue;
            // A piece that moved to another place keeps its buffer. So one buffer has pieces of several corners.
            int cornerX = piece.atw$regionX(), cornerZ = piece.atw$regionZ();
            if (last == null || last.region != region || last.x != cornerX || last.z != cornerZ) last = group(region, cornerX, cornerZ, cellX, cellZ, water);
            GroundSides sides = part.atw$sides();
            if (sides != null && sides.from[GroundSides.ALL] == range.size) {
                if (GroundSides.on) sides.add(last, range.position);
                else sides.addAll(last, range.position);
            } else (!PackedGround.WANTED || water ? layer == 0 ? last.plain : last.holes : layer == 0 ? last.plainOdd : last.holesOdd).add(range.position, range.size, water);
        }
        order(water);
        // OptiFine draws both sides of everything into a shadow map. What is solid is closed, so the side that looks at the sun always lies before the other one.
        boolean front = layer == SOLID && sun && OptiFine.shaders() && OptiFine.shadowMap();
        if (front) GlStateManager.enableCull();
        if (!water) PackedGround.layer();
        // The top of grass and its sides stand in the layer with holes. Without the test for holes a graphics chip can tell before it paints a pixel whether it shows.
        boolean some = false;
        for (int i = 0; i < used; i++) some |= groups[i].plain.n + groups[i].plainOdd.n > 0;
        boolean test = layer != 0 && !water && plain && some;
        if (test) GlStateManager.disableAlpha();
        for (int i = 0; i < used; i++) draw(list, groups[i], groups[i].plain, groups[i].plainOdd, x, y, z, water, false);
        if (test) GlStateManager.enableAlpha();
        for (int i = 0; i < used; i++) draw(list, groups[i], groups[i].holes, groups[i].holesOdd, x, y, z, water, true);
        for (int i = 0; i < used; i++) {
            VboRegion region = groups[i].region;
            // As OptiFine does after each draw: holes are closed bit by bit.
            if (region.positionTop > region.sizeUsed * 11L / 10) region.compactRanges(1);
        }
        pieces += size;
        forget();
        if (front) GlStateManager.disableCull();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GlStateManager.resetColor();
        all.clear();
        if (!told) { told = true; System.out.println("[ATW Render Boost] Ground drawn by region"); }
        return true;
    }

    private static void draw(GroundList list, Group group, Ranges which, Ranges odd, double x, double y, double z, boolean water, boolean test) {
        if (which.n + odd.n == 0) return;
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) (group.x - x), (float) -y, (float) (group.z - z));
        if (water || !PackedGround.draw(group.region, which, odd, test)) {
            group.region.bindBuffer();
            list.atw$pointers();
            if (which.n > 0) GroundArrays.draw(which);
            if (odd.n > 0) GroundArrays.draw(odd);
        }
        GlStateManager.popMatrix();
        draws++;
        ranges += which.n + odd.n;
    }

    /** Water is drawn from far to near. An area can have several buffers, and going back to one of them would put its pieces before others that lie behind them: then it begins anew. */
    static Group group(VboRegion region, int x, int z, int cellX, int cellZ, boolean ordered) {
        for (int i = used - 1; i >= 0; i--) if (groups[i].x == x && groups[i].z == z) {
            if (groups[i].region == region) return groups[i];
            if (ordered) break;
        }
        if (used == groups.length) {
            groups = Arrays.copyOf(groups, used + 16);
            for (int i = used; i < groups.length; i++) groups[i] = new Group();
        }
        Group group = groups[used++];
        group.region = region;
        group.x = x;
        group.z = z;
        group.far = Math.abs((group.x >> 8) - cellX) + Math.abs((group.z >> 8) - cellZ);
        group.plain.n = group.holes.n = group.plainOdd.n = group.holesOdd.n = 0;
        return group;
    }

    /** Near ones first, water the other way round. The buffers of one area stay in the order of their pieces: this sort leaves equals as they are. */
    static void order(boolean water) { if (used > 1) Arrays.sort(groups, 0, used, water ? FARTHEST : null); }

    private static void forget() { for (int i = 0; i < used; i++) groups[i].region = null; }

}
