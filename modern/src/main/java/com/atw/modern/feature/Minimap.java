package com.atw.modern.feature;

import com.atw.modern.Config;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.game.Pixels;
import java.util.Arrays;
import java.util.Comparator;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The corner map and the big map: shaded ground, players' heads in team colours and the way you face. */
public final class Minimap {
    private static final int SIZE = 256, MASK = SIZE - 1, SMALL = 176, LARGE = 384, REACH = 7;
    private static final int EMPTY = 0xFF14181F;
    private static final double[] BLOCKS = {48, 72, 104, 150, 210}; // blocks across the corner map
    public boolean big;
    private final int[] color = new int[SIZE * SIZE], owner = new int[SIZE * SIZE];
    private final short[] height = new short[SIZE * SIZE];
    private final int[][] order;
    private int next;
    private Object world;
    private Pixels small, large;

    public Minimap() {
        order = new int[(REACH * 2 + 1) * (REACH * 2 + 1)][];
        for (int i = 0; i < order.length; i++) order[i] = new int[] {i % (REACH * 2 + 1) - REACH, i / (REACH * 2 + 1) - REACH};
        Arrays.sort(order, Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        Arrays.fill(owner, Integer.MIN_VALUE);
    }

    public void leave() {
        big = false;
        world = null;
    }

    public void zoom(int step) {
        Config c = Config.get();
        c.mapZoom = Math.max(0, Math.min(BLOCKS.length - 1, c.mapZoom - step));
        c.save();
    }

    public void tick() {
        if (!Config.get().minimap) return;
        if (world != Mc.mc().level) {
            Arrays.fill(owner, Integer.MIN_VALUE);
            world = Mc.mc().level;
            next = 0;
        }
        LocalPlayer me = Mc.mc().player;
        int cx = (int) Math.floor(me.getX()) >> 4, cz = (int) Math.floor(me.getZ()) >> 4;
        // The nine chunks around the player follow building at once; the rest take turns.
        scan(cx + order[next % 9][0], cz + order[next % 9][1]);
        for (int i = 0; i < 4; i++) {
            int[] o = order[(next * 4 + i) % order.length];
            scan(cx + o[0], cz + o[1]);
        }
        next++;
    }

    private static int key(int x, int z) {
        return (x >> 8) * 31 + (z >> 8);
    }

    private void scan(int chunkX, int chunkZ) {
        if (!Mc.loaded(chunkX, chunkZ)) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bottom = Mc.bottom();
        for (int i = 0; i < 256; i++) {
            int x = (chunkX << 4) + (i & 15), z = (chunkZ << 4) + (i >> 4), at = (z & MASK) * SIZE + (x & MASK);
            int y = Mc.surface(x, z) - 1, rgb = 0;
            BlockState state = null;
            for (int depth = 0; y >= bottom && depth < 24; y--, depth++) {
                state = Mc.mc().level.getBlockState(pos.set(x, y, z));
                rgb = Mc.mapColor(state, pos);
                if (rgb != 0) break;
            }
            if (rgb != 0 && !state.getFluidState().isEmpty()) {
                int deep = 0;
                while (deep < 12 && y - deep > bottom && !Mc.mc().level.getBlockState(pos.set(x, y - deep, z)).getFluidState().isEmpty()) deep++;
                rgb = shade(rgb, 1.08 - deep * 0.045);
            }
            color[at] = rgb;
            height[at] = (short) (rgb == 0 ? Short.MIN_VALUE : y);
            owner[at] = key(x, z);
        }
    }

    private static int shade(int rgb, double by) {
        int r = Math.min(255, (int) ((rgb >> 16 & 255) * by)), g = Math.min(255, (int) ((rgb >> 8 & 255) * by));
        return r << 16 | g << 8 | Math.min(255, (int) ((rgb & 255) * by));
    }

    /** One map pixel, lit from the north-west so steps in the ground show. */
    private int ground(int x, int z) {
        int at = (z & MASK) * SIZE + (x & MASK);
        if (owner[at] != key(x, z) || color[at] == 0) return EMPTY;
        int north = ((z - 1) & MASK) * SIZE + (x & MASK), west = (z & MASK) * SIZE + ((x - 1) & MASK), h = height[at];
        int step = clampStep(h, north) + clampStep(h, west);
        return 0xFF000000 | shade(color[at], 0.86 + step * 0.045);
    }

    private int clampStep(int h, int other) {
        return height[other] == Short.MIN_VALUE ? 2 : Math.max(-3, Math.min(3, h - height[other]));
    }

    public void draw(Canvas canvas, float partial) {
        Config c = Config.get();
        if (!c.minimap || Mc.screen() != null && !Mc.screen().getClass().getSimpleName().equals("ChatScreen") && !Selftest.running()) return;
        int box = big ? Math.min(Canvas.height() - 40, 300) : Math.max(64, Math.min(110, Canvas.height() / 4));
        // Lunar keeps its own readouts in the upper left.
        int left = big ? (Canvas.width() - box) / 2 : c.mapLeft ? 6 : Canvas.width() - box - 6, top = big ? (Canvas.height() - box) / 2 : 6;
        boolean round = big || c.mapRound;
        double across = big ? Math.min(240, BLOCKS[c.mapZoom] * 2) : BLOCKS[c.mapZoom];
        if (big && large == null) large = new Pixels("big_map", LARGE, LARGE);
        if (!big && small == null) small = new Pixels("minimap", SMALL, SMALL);
        Pixels map = big ? large : small;
        LocalPlayer me = Mc.mc().player;
        Vec3 at = Mc.at(me, partial);
        double turn = c.mapTurns ? Math.toRadians(Mc.yaw() + 180) : 0, cos = Math.cos(turn), sin = Math.sin(turn);
        paint(map, at, across, cos, sin, round);
        if (!round) {
            canvas.fill(left - 2, top - 2, left + box + 2, top + box + 2, 0xFF202020);
            canvas.fill(left - 1, top - 1, left + box + 1, top + box + 1, 0xFF3C3C3E);
        }
        map.draw(canvas, left, top, box, box);
        double cx = left + box / 2.0, cy = top + box / 2.0, scale = box / across, edge = box / 2.0 - 5;
        for (AbstractClientPlayer p : Mc.others()) {
            if (!p.isAlive() || !Outline.real(p)) continue;
            Vec3 there = Mc.at(p, partial);
            double dx = (there.x - at.x) * scale, dz = (there.z - at.z) * scale;
            double x = dx * cos + dz * sin, y = dz * cos - dx * sin;
            double out = round ? Math.hypot(x, y) / edge : Math.max(Math.abs(x), Math.abs(y)) / edge;
            if (out > 1) {
                x /= out;
                y /= out;
            }
            head(canvas, p, cx + x, cy + y, there.y - at.y);
        }
        canvas.push();
        canvas.translate(cx, cy);
        canvas.rotate(Math.toRadians(Mc.yaw() + 180) - turn);
        for (int i = 0; i < 2; i++) { // dark edge, then cyan
            double g = i == 0 ? 1.2 : 0;
            int ink = i == 0 ? 0xFF10202A : 0xFF45E0FF;
            for (int s = -1; s <= 1; s += 2) canvas.line(0, -4.5 - g, s * (3.4 + g), 3.6 + g, 2.4 + g, ink);
            canvas.line(0, -3, 0, 1.8 + g, 3 + g, ink);
        }
        canvas.pop();
    }

    private void head(Canvas canvas, AbstractClientPlayer p, double x, double y, double above) {
        int team = Mc.teamColor(p), edge = 0xFF000000 | (team < 0 ? 0xFFFFFF : team);
        canvas.push();
        canvas.translate(x, y);
        canvas.fill(-5, -5, 5, 5, 0xFF101010);
        canvas.fill(-4, -4, 4, 4, edge);
        canvas.image(Mc.skin(p), -3, -3, 6, 6, 8, 8, 8, 8, 64, 64);
        canvas.image(Mc.skin(p), -3, -3, 6, 6, 40, 8, 8, 8, 64, 64);
        if (Math.abs(above) > 3) {
            int s = above > 0 ? -1 : 1;
            for (int i = 0; i < 3; i++) canvas.fill(-i, s * (9 - i) - (s < 0 ? 0 : 1), i + 1, s * (9 - i) + (s < 0 ? 1 : 0), edge);
        }
        canvas.pop();
    }

    private void paint(Pixels map, Vec3 at, double across, double cos, double sin, boolean round) {
        int n = map.width;
        double per = across / n, half = n / 2.0;
        for (int py = 0; py < n; py++) {
            for (int px = 0; px < n; px++) {
                double x = px + 0.5 - half, y = py + 0.5 - half;
                int argb;
                double r = round ? Math.sqrt(x * x + y * y) : 0;
                if (r > half - 1) argb = 0;
                else if (r > half - 4) argb = 0xFF3C3C3E;
                else argb = ground((int) Math.floor(at.x + (x * cos - y * sin) * per), (int) Math.floor(at.z + (y * cos + x * sin) * per));
                map.set(px, py, argb);
            }
        }
        map.upload();
    }
}
