package com.atw.measure;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.optifine.render.VboRange;
import net.optifine.render.VboRegion;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

/**
 * Whether the graphics card holds the ground that was built. "bytes note" keeps a sum of every piece as OptiFine writes it ({@link GroundBytesHook}), into a Render
 * Region or into a buffer of its own; "bytes check" reads all pieces back and compares. "bytes move on" takes two pieces of each region out and writes them again in
 * every frame, so that OptiFine moves others into the gaps between its draws all the time, as it does by itself after a change of shader pack.
 */
public final class GroundBytes {
    private static boolean noting, moving;
    /** By the piece's place in a region, or its own VertexBuffer. */
    private static final Map<Object, long[]> WRITTEN = new IdentityHashMap<>();
    private static long rewritten, found, turn, whole;

    private GroundBytes() {}

    static void step(Minecraft game, String[] w) throws Exception {
        switch (w[1]) {
            case "note":
                noting = true;
                WRITTEN.clear();
                // Where Render Boost writes a piece itself, it says so: our hook in OptiFine's method may never be reached.
                Class.forName("com.atw.renderboost.terrain.RegionGaps").getField("watcher").set(null, (java.util.function.BiConsumer<Object, ByteBuffer>) (range, data) -> wrote(data, range));
                break;
            case "check": check(game); break;
            case "move":
                moving = w[2].equals("on");
                if (!moving) { Measure.say("BYTES moved: rewritten=" + rewritten + " damaged=" + found); rewritten = found = 0; }
                break;
            default: throw new IllegalArgumentException(w[1]);
        }
    }

    /** From the hook, before the bytes leave. */
    public static void wrote(ByteBuffer data, Object where) {
        Slow.sent(data.limit());
        if (!noting || where == null) return;
        ByteBuffer all = data.duplicate();
        all.rewind();
        // A building buffer that was begun again while it was being sent goes out whole.
        if (all.limit() == all.capacity() && all.capacity() >= 1 << 17) whole++;
        WRITTEN.put(where, new long[]{sum(all), all.limit()});
    }

    private static long sum(ByteBuffer bytes) { CRC32 sum = new CRC32(); sum.update(bytes); return sum.getValue(); }

    private static ByteBuffer read(int buffer, long at, int size) {
        ByteBuffer bytes = BufferUtils.createByteBuffer(size);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        GL15.glGetBufferSubData(GL15.GL_ARRAY_BUFFER, at, bytes);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return bytes;
    }

    private static void check(Minecraft game) throws Exception {
        Object frustum = get(game.renderGlobal, "viewFrustum"), chunks = get(frustum, "renderChunks");
        int pieces = 0, damaged = 0, emptied = 0, unknown = 0, inRegions = 0;
        String example = "";
        List<String> wrong = new ArrayList<>();
        java.util.Set<Object> known = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object[] layers : ((Map<?, Object[]>) get(frustum, "mapVboRegions")).values()) for (Object region : layers) if (region != null) known.add(region);
        while (GL11.glGetError() != 0) { }
        for (int i = 0; i < Array.getLength(chunks); i++) for (int layer = 0; layer < 4; layer++) {
            RenderChunk piece = (RenderChunk) Array.get(chunks, i);
            Object part = piece.getVertexBufferByLayer(layer);
            if (part == null) continue;
            VboRegion region = (VboRegion) get(part, "vboRegion");
            VboRange range = (VboRange) get(part, "vboRange");
            long[] then = WRITTEN.get(region != null ? range : part);
            if (then == null) { if (region != null ? range.getSize() > 0 : (Integer) get(part, "count") > 0) unknown++; continue; }
            if (then[1] == 0) continue;
            // Taken out of its region: many sides of a piece go when its neighbor appears, and not every way of writing tells us.
            if (region != null && range.getPosition() < 0 && range.getSize() == 0) { emptied++; continue; }
            pieces++;
            if (region != null) inRegions++;
            ByteBuffer now = region != null ? read(region.glBufferId, (long) range.getPosition() * region.vertexBytes, (int) then[1]) : read((Integer) get(part, "glBufferId"), 0, (int) then[1]);
            int error = GL11.glGetError();
            if (error != 0 && wrong.size() < 6) wrong.add(piece.getPosition() + " layer " + layer + " error " + error + (region == null ? "" : " buffer " + region.glBufferId + " place " + range.getPosition() + "+" + range.getSize() + " noted " + then[1] / region.vertexBytes
                    + " top " + region.positionTop + " capacity " + region.capacity + " bytes " + region.vertexBytes + " holds " + size(region.glBufferId) + (known.contains(region) ? "" : " NOT IN THE MAP")));
            if (sum(now) != then[0]) { damaged++; if (error == 0 && wrong.size() < 12) wrong.add(piece.getPosition() + " layer " + layer + " differs, place " + (region == null ? "" : range.getPosition() + "+" + range.getSize() + " noted " + then[1] / region.vertexBytes)); example = " | " + piece.getPosition() + " layer " + layer + ", " + then[1] + " bytes"; }
        }
        int errors = 0;
        while (GL11.glGetError() != 0 && errors < 100) errors++;
        Measure.say("BYTES check pieces=" + pieces + " damaged=" + damaged + " emptied=" + emptied + " inRegions=" + inRegions + " unknown=" + unknown + " whole=" + whole + " corner=" + DefaultVertexFormats.BLOCK.getNextOffset() + " errors=" + errors + example);
        for (String one : wrong) Measure.say("BYTES   " + one);
    }

    private static int size(int buffer) {
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        int size = GL15.glGetBufferParameteri(GL15.GL_ARRAY_BUFFER, GL15.GL_BUFFER_SIZE);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        return size;
    }

    static void swap(Minecraft game) {
        if (!moving) return;
        try {
            for (Object[] layers : ((Map<?, Object[]>) get(get(game.renderGlobal, "viewFrustum"), "mapVboRegions")).values()) for (Object region : layers) if (region != null) move((VboRegion) region);
            turn++;
        } catch (Exception error) { Measure.say("ERROR bytes " + error); moving = false; }
    }

    private static void move(VboRegion region) {
        List<VboRange> all = new ArrayList<>();
        if (!region.rangeList.isEmpty()) for (VboRange range = (VboRange) region.rangeList.getFirst().getItem(); range != null; range = range.getNext()) all.add(range);
        if (all.size() < 4) return;
        for (int i = 0; i < 2; i++) {
            VboRange range = all.get((int) ((turn * 7 + i * 31) % all.size()));
            long[] then = WRITTEN.get(range);
            if (then == null || range.getPosition() < 0) continue;
            ByteBuffer bytes = read(region.glBufferId, (long) range.getPosition() * region.vertexBytes, (int) then[1]);
            if (sum(bytes) != then[0]) found++;
            bytes.rewind();
            region.bufferData((ByteBuffer) BufferUtils.createByteBuffer(region.vertexBytes).limit(0), range);
            region.bufferData(bytes, range);
            rewritten++;
        }
    }

    private static Object get(Object of, String name) throws Exception {
        for (Class<?> type = of.getClass(); type != null; type = type.getSuperclass()) try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        } catch (NoSuchFieldException next) { /* In the class above. */ }
        throw new NoSuchFieldException(of.getClass().getName() + "." + name);
    }
}
