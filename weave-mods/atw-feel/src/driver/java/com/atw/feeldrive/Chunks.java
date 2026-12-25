package com.atw.feeldrive;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.ViewFrustum;
import net.minecraft.client.renderer.chunk.CompiledChunk;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S21PacketChunkData;
import net.minecraft.network.play.server.S26PacketMapChunkBulk;
import net.minecraft.util.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

/** Follows every piece of ground (16 blocks each way) from its packet to the screen, against worlds.py. A map that is not whole is found by building it all once more and comparing. */
final class Chunks {
    private static final Minecraft mc = Minecraft.getMinecraft();
    /** Chunk to the moment its packet was read from the line. */
    private static final Map<Long, Long> arrived = new ConcurrentHashMap<>();
    /** Pieces with something in them, and when they were in the world, built, and among those that are drawn. */
    private static final Map<BlockPos, long[]> pieces = new HashMap<>();
    /** Chunk to the packet of it that is in the world. A server may send one twice. */
    private static final Map<Long, Long> known = new HashMap<>();
    private static volatile long change, shown; private static volatile int drawn, open; private static volatile boolean ask; private static volatile Set<BlockPos> answer;
    private static final List<Long> frames = new ArrayList<>();
    /** The most pieces one of these maps ever had in view, and how many maps had some later than after the quiet. */
    private static int most, late;
    private static Field infos, frustum, piece; private static volatile int count; private static volatile boolean sent;
    /** Time without a change in which the game drew: a frame counts for 50 ms at most, so that a standstill of the computer is no quiet. And the longest frame of that time. */
    private static volatile long calm, stall; private static long drew, saw;

    static void packet(Packet<?> packet) {
        long now = System.nanoTime();
        // Behind the last chunk the server says so: before that nothing can be missing.
        if (packet instanceof S02PacketChat && ((S02PacketChat) packet).getChatComponent().getUnformattedText().equals("arrived")) { sent = true; change = now; }
        if (packet instanceof S07PacketRespawn) arrived.clear();
        if (packet instanceof S21PacketChunkData) arrived.put(key(((S21PacketChunkData) packet).getChunkX(), ((S21PacketChunkData) packet).getChunkZ()), now);
        if (packet instanceof S26PacketMapChunkBulk) for (int i = 0; i < ((S26PacketMapChunkBulk) packet).getChunkCount(); i++) arrived.put(key(((S26PacketMapChunkBulk) packet).getChunkX(i), ((S26PacketMapChunkBulk) packet).getChunkZ(i)), now);
    }
    private static long key(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }

    /** The game's thread, after each frame. */
    private static void frame() {
        try {
            long now = System.nanoTime();
            synchronized (frames) { frames.add(now); } count++;
            if (change != saw) { saw = change; calm = stall = 0; } else { calm += Math.min(now - drew, 50_000_000L); stall = Math.max(stall, now - drew); }
            drew = now;
            if (mc.theWorld == null) return;
            RenderGlobal all = mc.renderGlobal;
            if (infos == null) {
                infos = RenderGlobal.class.getDeclaredField("renderInfos"); frustum = RenderGlobal.class.getDeclaredField("viewFrustum"); infos.setAccessible(true); frustum.setAccessible(true);
            }
            for (Map.Entry<Long, Long> one : arrived.entrySet()) if (!one.getValue().equals(known.get(one.getKey()))) {
                int x = (int) (one.getKey() >> 32), z = (int) (long) one.getKey(); Chunk chunk = mc.theWorld.getChunkFromChunkCoords(x, z);
                if (chunk.isEmpty()) continue;
                known.put(one.getKey(), one.getValue());
                for (ExtendedBlockStorage part : chunk.getBlockStorageArray()) if (part != null && !part.isEmpty()) pieces.put(new BlockPos(x << 4, part.getYLocation(), z << 4), new long[]{one.getValue(), now, 0, 0});
                change = now;
            }
            Set<BlockPos> seen = new HashSet<>();
            for (Object info : (Collection<?>) infos.get(all)) {
                if (piece == null) { piece = info.getClass().getDeclaredField("renderChunk"); piece.setAccessible(true); }
                RenderChunk chunk = (RenderChunk) piece.get(info);
                if (chunk.getCompiledChunk() != CompiledChunk.DUMMY && !chunk.getCompiledChunk().isEmpty()) seen.add(chunk.getPosition());
            }
            ViewFrustum places = (ViewFrustum) frustum.get(all); int waiting = 0;
            for (Map.Entry<BlockPos, long[]> one : pieces.entrySet()) {
                long[] when = one.getValue();
                if (when[2] == 0) { RenderChunk chunk = at(places, one.getKey()); if (chunk != null && chunk.getPosition().equals(one.getKey()) && !chunk.isNeedsUpdate() && chunk.getCompiledChunk() != CompiledChunk.DUMMY) { when[2] = now; change = now; } else waiting++; }
                if (when[3] == 0 && seen.contains(one.getKey())) { when[3] = now; change = now; }
            }
            if (seen.size() != drawn) { drawn = seen.size(); change = now; }
            open = waiting;
            if (ask) { answer = seen; ask = false; }
        } catch (ReflectiveOperationException error) { Drive.say("ERROR chunks " + error); }
    }
    private static RenderChunk at(ViewFrustum places, BlockPos pos) throws ReflectiveOperationException {
        java.lang.reflect.Method get = ViewFrustum.class.getDeclaredMethod("getRenderChunk", BlockPos.class); get.setAccessible(true); return (RenderChunk) get.invoke(places, pos);
    }

    /** What the renderer thinks of this piece. */
    private static String state(BlockPos pos) throws ReflectiveOperationException {
        RenderChunk piece = at((ViewFrustum) frustum.get(mc.renderGlobal), pos); Chunk now = mc.theWorld.getChunkFromBlockCoords(pos), its = null; String own = "?";
        try { Field chunk = RenderChunk.class.getDeclaredField("chunk"); chunk.setAccessible(true); its = (Chunk) chunk.get(piece); own = its == null ? "no chunk" : its == now ? "chunk right" : "OLD chunk loaded=" + its.isLoaded(); } catch (NoSuchFieldException other) { }
        CompiledChunk built = piece.getCompiledChunk();
        return (piece.getPosition().equals(pos) ? "" : "elsewhere ") + (piece.isNeedsUpdate() ? "to build" : "not to build") + ", " + (built == CompiledChunk.DUMMY ? "nothing" : built.isEmpty() ? "empty" : "built") + ", " + own + ", blocks " + !now.getAreLevelsEmpty(pos.getY(), pos.getY() + 15) + ", world same " + (now.getWorld() == mc.theWorld);
    }

    private static Set<BlockPos> seen() { answer = null; ask = true; while (answer == null) Drive.Steps.nap(2); return answer; }
    private static boolean quiet(double ms, double most) {
        long began = System.nanoTime();
        while (System.nanoTime() - began < most * 1e6) { if (saw == change && calm > ms * 1e6) return true; Drive.Steps.nap(5); }
        return false;
    }

    /** One change of place. The result: pieces missing that show after building everything once more. */
    private static int[] change(String where, boolean talk) {
        long began = System.nanoTime(); int[] result = new int[3];
        final boolean hop = where.startsWith("hop");      // only another place in the same world, whose ground is there
        if (!hop) mc.addScheduledTask(() -> { pieces.clear(); known.clear(); arrived.clear(); });
        Drive.Steps.nap(30); synchronized (frames) { frames.clear(); } change = System.nanoTime();
        sent = false; mc.addScheduledTask(() -> mc.thePlayer.sendChatMessage("go " + where));
        while (!hop && arrived.isEmpty() && System.nanoTime() - began < 8e9) Drive.Steps.nap(2);
        while (!hop && pieces.isEmpty() && System.nanoTime() - began < 4e9) Drive.Steps.nap(2);
        if (hop) Drive.Steps.nap(300);
        while (!hop && !sent && System.nanoTime() - began < 30e9) Drive.Steps.nap(5);
        if (!hop && !sent) Drive.say("ERROR the server never finished " + where);
        quiet(900, 90000); long end = change, still = stall;
        // What is only late comes by itself while nobody moves; what is lost stays away.
        int now = seen().size(); long since = System.nanoTime();
        while (now < most && System.nanoTime() - since < 10e9) { Drive.Steps.nap(100); now = seen().size(); }
        if (!hop && since != 0 && now >= most && System.nanoTime() - since > 150e6) { late++; Drive.say("  late, not lost: the last piece came " + s(System.nanoTime() - since) + " s after the quiet"); }
        Set<BlockPos> before = seen(); List<long[]> times = new ArrayList<>(); long[] took;
        try { times = mc.addScheduledTask(() -> new ArrayList<>(pieces.values())).get(); } catch (Exception error) { Drive.say("ERROR " + error); }
        List<Long> drew; synchronized (frames) { drew = new ArrayList<>(frames); }
        int unbuilt = open; Map<BlockPos, String> states = new HashMap<>();
        try { mc.addScheduledTask((java.util.concurrent.Callable<Object>) () -> { for (BlockPos pos : pieces.keySet()) states.put(pos, state(pos)); return null; }).get(); } catch (Exception error) { Drive.say("ERROR " + error); }
        mc.addScheduledTask(() -> mc.renderGlobal.loadRenderers()); change = System.nanoTime(); Drive.Steps.nap(60); quiet(500, 60000);
        Set<BlockPos> after = seen(); after.removeAll(before); result[0] = after.size(); result[1] = before.size(); result[2] = unbuilt;
        Map<String, Integer> why = new java.util.TreeMap<>(); for (BlockPos pos : after) why.merge(states.getOrDefault(pos, "not known"), 1, Integer::sum);
        if (!talk && !why.isEmpty()) Drive.say("  missing ones were: " + why + ", longest frame while waiting " + still / 1000000 + " ms");
        if (talk) {
            long first = Long.MAX_VALUE, last = 0; for (long at : arrived.values()) { first = Math.min(first, at); last = Math.max(last, at); }
            List<Long> visible = new ArrayList<>(), wait = new ArrayList<>(), build = new ArrayList<>(), hand = new ArrayList<>();
            for (long[] one : times) { hand.add(one[1] - one[0]); if (one[2] != 0) build.add(one[2] - one[1]); if (one[3] != 0) { visible.add(one[3] - first); wait.add(one[3] - one[1]); } }
            long worst = 0; int n = 0; for (int i = 1; i < drew.size(); i++) if (drew.get(i) < end) { worst = Math.max(worst, drew.get(i) - drew.get(i - 1)); n++; }
            Drive.say("go " + where + ": " + arrived.size() + " chunks in " + s(last - first) + " s | pieces with blocks " + times.size() + ", drawn " + before.size() + ", MISSING " + result[0] + ", never built " + unbuilt);
            Drive.say("  from the first packet until pieces are on screen: first " + part(visible, 0) + ", half " + part(visible, .5) + ", nine tenths " + part(visible, .9) + ", last " + part(visible, 1) + " s");
            Drive.say("  packet to world " + part(hand, .5) + "/" + part(hand, 1) + " | world to built " + part(build, .5) + "/" + part(build, 1) + " | world to screen " + part(wait, .5) + "/" + part(wait, 1) + " s (middle/last)");
            if (!why.isEmpty()) Drive.say("  missing ones were: " + why);
            Drive.say("  " + Math.round(n / Math.max(.001, (end - first) / 1e9)) + " FPS meanwhile, longest frame " + worst / 1000000 + " ms");
        }
        return result;
    }
    private static String s(double nanos) { return String.format("%.2f", nanos / 1e9); }
    private static String part(List<Long> all, double share) { if (all.isEmpty()) return "-"; long[] a = all.stream().mapToLong(one -> one).sorted().toArray(); return s(a[(int) Math.min(a.length - 1, a.length * share)]); }

    private static void mode(boolean ours) { mode(ours, "PACE", "AIR", "SEARCH"); }
    private static void mode(boolean ours, String... parts) {
        try { for (String part : parts) { Field field = Class.forName("com.atw.renderboost.load.Loading").getDeclaredField(part); field.setAccessible(true); field.setBoolean(null, ours); } }
        catch (ReflectiveOperationException error) { Drive.say("ERROR mode " + error); }
    }

    /**
     * What playing costs with and without us, in turns within one game. fly: over ground nobody has built yet; turn: around, on a hill, after building nothing but the first view;
     * Names of parts, as PACE or AIR, switch only those. near: a block close by that the server changes, idle and while everything is being built.
     */
    static void price(String what, int rounds, String... only) throws Exception {
        Drive.frame = Chunks::frame;
        Drive.Steps.apart(() -> {
            List<List<Double>> all = Arrays.asList(new ArrayList<>(), new ArrayList<>()); double[][] worst = new double[2][rounds]; List<List<Double>> turns = Arrays.asList(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>()); List<List<Double>> late = Arrays.asList(new ArrayList<>(), new ArrayList<>());
            for (int i = 0; i < rounds * 2; i++) {
                final int which = (i + i / 2) % 2; final boolean fly = what.equals("fly"), near = what.equals("near");
                mode(true); if (only.length > 0) mode(which == 1, only); else mode(which == 1);
                final double y = 100;
                mc.addScheduledTask(() -> { mc.thePlayer.capabilities.isFlying = true; mc.thePlayer.setPositionAndRotation(fly ? -95 : 8.5, y, 8.5, fly ? -90 : 45, 25); mc.renderGlobal.loadRenderers(); });
                change = System.nanoTime(); Drive.Steps.nap(300); quiet(500, 20000);
                final BlockPos spot = new BlockPos(12, 92, 12);
                if (near) {
                    for (int k = 0; k < 14; k++) {
                        if (k == 7) mc.addScheduledTask(() -> mc.renderGlobal.loadRenderers());
                        final int id = k % 2; final CompiledChunk[] was = {null}; final RenderChunk[] at = {null};
                        try { mc.addScheduledTask((java.util.concurrent.Callable<Object>) () -> { at[0] = at((ViewFrustum) frustum.get(mc.renderGlobal), spot); was[0] = at[0].getCompiledChunk(); return null; }).get(); } catch (Exception error) { Drive.say("ERROR " + error); }
                        final long[] put = {0}; final int[] from = {0};
                        mc.addScheduledTask(() -> { mc.theWorld.invalidateRegionAndSetBlock(spot, id == 0 ? net.minecraft.init.Blocks.stone.getDefaultState() : net.minecraft.init.Blocks.air.getDefaultState()); from[0] = count; put[0] = System.nanoTime(); });
                        long began = System.nanoTime(); while ((put[0] == 0 || at[0].getCompiledChunk() == was[0] || at[0].getCompiledChunk() == CompiledChunk.DUMMY) && System.nanoTime() - began < 2e9) Drive.Steps.nap(.2);
                        (k < 7 ? all : late).get(which).add((System.nanoTime() - put[0]) / 1e6); turns.get(which + (k < 7 ? 0 : 2)).add((double) count - from[0]); Drive.Steps.nap(k < 7 ? 120 : 30);
                    }
                    continue;
                }
                synchronized (frames) { frames.clear(); }
                final long began = System.nanoTime();
                Runnable each = Drive.frame;
                Drive.frame = () -> {
                    double at = (System.nanoTime() - began) / 1e9; each.run();
                    if (fly) { mc.thePlayer.setPosition(-95 + at * 14, y, 8.5 + 20 * Math.sin(at / 2)); mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0; }
                    else { mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYaw = (float) (45 + at * 90); mc.thePlayer.setPosition(8.5, y, 8.5); }
                };
                Drive.Steps.nap(fly ? 13000 : 6000);
                Drive.frame = each; List<Long> drew; synchronized (frames) { drew = new ArrayList<>(frames); }
                for (int k = 2; k < drew.size(); k++) { double ms = (drew.get(k) - drew.get(k - 1)) / 1e6; all.get(which).add(ms); worst[which][i / 2] = Math.max(worst[which][i / 2], ms); }
            }
            for (int which = 0; which < 2; which++) {
                String name = "price " + what + " " + String.join(" ", only) + (which == 0 ? ", as in v9: " : ", with ours: ");
                if (what.equals("near")) { Drive.say(name + "block to screen, idle " + Drive.Steps.times(all.get(which)) + " ms | while building " + Drive.Steps.times(late.get(which)) + " | in frames, idle " + Drive.Steps.times(turns.get(which)) + " | while building " + Drive.Steps.times(turns.get(which + 2))); continue; }
                double[] a = all.get(which).stream().mapToDouble(one -> one).sorted().toArray(); double sum = Arrays.stream(a).sum();
                Drive.say(String.format("%s%d frames, %.0f FPS, middle %.2f ms, one of a hundred %.2f, of a thousand %.2f, longest of each round %s", name, a.length, a.length / sum * 1000, a[a.length / 2], a[a.length * 99 / 100], a[a.length * 999 / 1000],
                        Arrays.toString(Arrays.stream(worst[which]).mapToLong(Math::round).toArray())));
            }
            mode(true);
        });
    }

    /** At random places in caves and above them: what is drawn after going there, after building everything anew, and after OptiFine alone did that, without air being known at once. */
    static void air(int spots) throws Exception {
        Drive.frame = Chunks::frame;
        Drive.Steps.apart(() -> {
            java.util.Random random = new java.util.Random(5); int lack = 0, more = 0, under = 0, most = 0, least = 9999; long[] took = new long[2];
            for (int i = 0; i < spots; i++) {
                final boolean cave = i % 4 != 3; BlockPos spot = null;
                while (spot == null) {
                    BlockPos one = new BlockPos(random.nextInt(140) - 70, cave ? 8 + random.nextInt(60) : 60 + random.nextInt(50), random.nextInt(140) - 70);
                    if (mc.theWorld.isAirBlock(one) && mc.theWorld.isAirBlock(one.up()) && mc.theWorld.canSeeSky(one) != cave) spot = one;
                }
                final BlockPos to = spot; final float yaw = random.nextFloat() * 360, pitch = random.nextFloat() * 100 - 50; if (cave) under++;
                List<Set<BlockPos>> sets = new ArrayList<>();
                for (int k = 0; k < 3; k++) {
                    final int step = k; mode(k < 2, "AIR"); long began = System.nanoTime();
                    mc.addScheduledTask(() -> { mc.thePlayer.capabilities.isFlying = true; mc.thePlayer.motionX = mc.thePlayer.motionY = mc.thePlayer.motionZ = 0; mc.thePlayer.setPositionAndRotation(to.getX() + .5, to.getY(), to.getZ() + .5, yaw, pitch); if (step > 0) mc.renderGlobal.loadRenderers(); });
                    change = System.nanoTime(); Drive.Steps.nap(250); quiet(400, 20000); if (k > 0) took[k - 1] += change - began; sets.add(seen());
                }
                Set<BlockPos> theirs = sets.get(2); most = Math.max(most, theirs.size()); least = Math.min(least, theirs.size());
                for (int k = 0; k < 2; k++) {
                    Set<BlockPos> gone = new HashSet<>(theirs), extra = new HashSet<>(sets.get(k)); gone.removeAll(sets.get(k)); extra.removeAll(theirs); lack += gone.size(); more += extra.size();
                    if (gone.size() + extra.size() > 0) Drive.say("  place " + i + (cave ? " in a cave" : " above") + (k == 0 ? ", gone there" : ", built anew") + ": " + theirs.size() + " drawn by OptiFine, " + gone.size() + " lacking, " + extra.size() + " more");
                }
            }
            Drive.say("air: " + spots + " places, " + under + " in caves, " + least + " to " + most + " pieces drawn; with ours " + lack + " lacking, " + more + " more; built anew in " + s(took[0] / (double) spots) + " s, OptiFine " + s(took[1] / (double) spots) + " s"); mode(true);
        });
    }

    static void go(String where) throws Exception { Drive.frame = Chunks::frame; Drive.Steps.apart(() -> change(where, true)); }

    static void many(int times, String where) throws Exception {
        Drive.frame = Chunks::frame;
        Drive.Steps.apart(() -> {
            most = late = 0; int bad = 0; int[] lost = new int[times]; int whole = 0;
            for (int i = 0; i < times; i++) { int[] one = change(where, false); most = Math.max(most, one[0] + one[1]); if (one[0] > 0) bad++; lost[i] = one[0]; whole = Math.max(whole, one[0] + one[1]); }
            Drive.say("many " + where + ": " + bad + " of " + times + " maps not whole, pieces missing " + Arrays.toString(lost) + " of " + whole + ", late " + late); most = 0;
        });
    }
}
