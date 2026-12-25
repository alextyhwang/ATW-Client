package com.atw.renderboost.ground;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.ToIntBiFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.util.EnumWorldBlockLayer;
import net.optifine.render.VboRange;
import net.optifine.render.VboRegion;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;

/**
 * The ground for our Metal library (src/mac/atwgl), with 20 bytes a corner in place of 28 and functions that do only what ground needs. With nobody who takes
 * draws in one call, which is everywhere else, nothing here happens.
 *
 * Beside each of OptiFine's buffers lies a second one with the same corners in the same places. It follows whenever OptiFine sends ground, moves it or
 * drops the buffer. Places are kept in 128ths of a block. What does not lie on that grid, such as flowers, is drawn from OptiFine's own buffer.
 */
public final class PackedGround {
    static final int WIDE = 28, SLIM = 20, GRID = 128;
    /** Whether the ground is kept twice at all. */
    static final boolean WANTED = "true".equals(System.getProperty("atw.gl.on")) && !"false".equals(System.getProperty("atw.ground.packed"));
    /** Read in every frame. */
    public static boolean on = WANTED;
    /** For tests: calls that drew, and those the library refused, as it does while its functions are being built. */
    public static long drawn, refused;

    private static final class Second { int buffer, room; }
    private static final Map<VboRegion, Second> SECONDS = new IdentityHashMap<>();
    private static ByteBuffer slim = room(1 << 16), records = room(1 << 14);

    // The library's list: a head and an entry for each draw. gl.mm says how they look.
    private static final int HEAD = 16, ENTRY = 96, QUADS = 4;
    private static final ByteBuffer LIST = room(HEAD + 2 * ENTRY);
    /** Own corners and OptiFine's, each without and with the test for holes. */
    private static final int[] RECIPES = new int[4];
    private static final String SLIM_CORNER = "struct Corner { ushort x,y,z; uchar block,sky; uchar4 color; packed_float2 uv; }; static float3 place(const device Corner& c) { return float3(c.x,c.y,c.z)*(1.0f/" + GRID + "); }\n",
            WIDE_CORNER = "struct Corner { packed_float3 at; uchar4 color; packed_float2 uv; short block,sky; }; static float3 place(const device Corner& c) { return float3(c.at); }\n";
    /** The same sums as the library's own functions for old OpenGL make, or places and colors would differ by a hair. */
    private static final String TEXT = String.join("\n",
            "struct GroundOut { float4 position [[position,invariant]]; half4 tint; float2 uv; half2 light; float away; };",
            "vertex GroundOut groundCorner(uint id [[vertex_id]],const device Corner* all [[buffer(0)]],constant Builtin& b [[buffer(29)]]) {",
            "  const device Corner& c=all[id]; float4 at=float4(place(c),1); GroundOut o; float4 p=b.both*at; o.position=float4(p.x,-p.y,(p.z+p.w)*0.5f,p.w);",
            "  o.tint=half4(unpack_unorm4x8_to_float(as_type<uint>(uchar4(c.color)))); o.uv=(b.texture[0]*float4(float2(c.uv),0,1)).xy; o.light=half2((b.texture[1]*float4(float2(c.block,c.sky),0,1)).xy);",
            "  o.away=b.pad[1]!=0?abs((b.modelView*at).z):0; return o; }",
            "static half4 groundColor(GroundOut in,texture2d<half> t0,texture2d<half> t1,sampler s0,sampler s1) { half4 c=in.tint; c*=t0.sample(s0,in.uv); c*=t1.sample(s1,float2(in.light)); return c; }",
            "static half4 groundFog(half4 c,float away,constant Builtin& b) { if (b.pad[1]!=0) { float thick=b.fog.density*away;",
            "  c.rgb=mix(half3(b.fog.color.rgb),c.rgb,half(saturate(b.pad[0]==0?(b.fog.end-away)*b.fog.scale:exp(b.pad[0]==1?-thick:-thick*thick)))); } return c; }",
            "#define GROUND GroundOut in [[stage_in]],constant Builtin& b [[buffer(29)]],texture2d<half> t0 [[texture(0)]],texture2d<half> t1 [[texture(1)]],sampler s0 [[sampler(0)]],sampler s1 [[sampler(1)]]",
            "fragment half4 groundPlain(GROUND) { return groundFog(groundColor(in,t0,t1,s0,s1),in.away,b); }",
            "fragment half4 groundHoles(GROUND) { half4 c=groundColor(in,t0,t1,s0,s1); if (c.a<=half(b.cutoff)) discard_fragment(); return groundFog(c,in.away,b); }", "");
    private static int picture, lamps;

    private PackedGround() {}

    private static ByteBuffer room(int bytes) { return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()); }

    /** Whether all four corners lie on the grid and inside a region. */
    static boolean fits(int[] in, int at) {
        for (int corner = 0; corner < 4; corner++) for (int axis = 0; axis < 3; axis++) {
            float place = Float.intBitsToFloat(in[at + corner * GroundSides.CORNER + axis]) * GRID;
            if (!(place >= 0 && place <= 65535) || place != (int) place) return false;
        }
        return true;
    }

    static void pack(ByteBuffer in, int from, ByteBuffer out, int corners) {
        for (int i = 0; i < corners; i++) {
            int at = from + i * WIDE, to = i * SLIM;
            for (int axis = 0; axis < 3; axis++) out.putShort(to + axis * 2, (short) (int) (in.getFloat(at + axis * 4) * GRID));
            out.put(to + 6, (byte) in.getShort(at + 24)).put(to + 7, (byte) in.getShort(at + 26)).putInt(to + 8, in.getInt(at + 12)).putInt(to + 12, in.getInt(at + 16)).putInt(to + 16, in.getInt(at + 20));
        }
    }

    // ---- Called from OptiFine's region ----

    /** Ground was sent to its place in the buffer. Each layer has buffers of its own, and water stays as it is. */
    public static void sent(VboRegion region, ByteBuffer data, VboRange range, EnumWorldBlockLayer layer) {
        if (!WANTED || region.vertexBytes != WIDE || layer.ordinal() == Ground.WATER) return;
        int corners = data.remaining() / WIDE;
        Second second = second(region, range.position + corners);
        if (slim.capacity() < corners * SLIM) slim = room(corners * SLIM * 2);
        slim.clear();
        pack(data.duplicate().order(data.order()), data.position(), slim, corners);
        slim.limit(corners * SLIM);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, second.buffer);
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) range.position * SLIM, slim);
    }

    /** Ground was moved inside the buffer. */
    public static void moved(VboRegion region, int from, int to, int corners) {
        Second second = SECONDS.get(region);
        if (second == null || corners <= 0) return;
        second = second(region, to + corners);
        if (slim.capacity() < corners * SLIM) slim = room(corners * SLIM * 2);
        slim.clear().limit(corners * SLIM);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, second.buffer);
        GL15.glGetBufferSubData(GL15.GL_ARRAY_BUFFER, (long) from * SLIM, slim);
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) to * SLIM, slim);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    public static void dropped(VboRegion region) {
        Second second = SECONDS.remove(region);
        if (second != null) GL15.glDeleteBuffers(second.buffer);
    }

    private static Second second(VboRegion region, int corners) {
        Second second = SECONDS.computeIfAbsent(region, none -> new Second());
        if (second.room >= corners) return second;
        int more = Math.max(corners, region.capacity), old = second.buffer;
        ByteBuffer kept = null;
        if (old != 0) {
            kept = BufferUtils.createByteBuffer(second.room * SLIM);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, old);
            GL15.glGetBufferSubData(GL15.GL_ARRAY_BUFFER, 0, kept);
            GL15.glDeleteBuffers(old);
        }
        second.buffer = GL15.glGenBuffers();
        second.room = more;
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, second.buffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) more * SLIM, GL15.GL_STATIC_DRAW);
        if (kept != null) GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, 0, kept);
        return second;
    }

    // ---- Drawing ----

    /** Before a layer: which textures lie there. */
    static void layer() {
        if (!on) return;
        picture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(OpenGlHelper.lightmapTexUnit);
        lamps = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    /** With the region's matrix set: what lies on the grid, and what does not. False: nothing is drawn. */
    static boolean draw(VboRegion region, Ground.Ranges grid, Ground.Ranges odd, boolean test) {
        if (!on || Minecraft.getMinecraft().gameSettings.anaglyph) return false;
        Second second = SECONDS.get(region);
        if (second == null && grid.n > 0 || !made()) return false;
        int bytes = (grid.n + odd.n) * 8, draws = 0;
        if (records.capacity() < bytes) records = room(bytes * 2);
        if (grid.n > 0) entry(draws++, test ? 1 : 0, second.buffer, grid, 0);
        if (odd.n > 0) entry(draws++, test ? 3 : 2, region.glBufferId, odd, grid.n * 8);
        LIST.putInt(0, 1).putInt(4, draws).putInt(8, bytes).putInt(12, 0);
        Object hand = System.getProperties().get("atw.gl.hand");
        @SuppressWarnings("unchecked") boolean done = hand instanceof ToIntBiFunction && ((ToIntBiFunction<ByteBuffer, ByteBuffer>) hand).applyAsInt(LIST, records) == 1;
        if (done) drawn++; else refused++;
        return done;
    }

    private static void entry(int number, int recipe, int buffer, Ground.Ranges which, int from) {
        for (int i = 0; i < which.n; i++) records.putInt(from + i * 8, which.first[i]).putInt(from + i * 8 + 4, which.count[i]);
        int at = HEAD + number * ENTRY;
        for (int i = 0; i < ENTRY; i += 4) LIST.putInt(at + i, 0);
        LIST.putInt(at, RECIPES[recipe]).putInt(at + 4, QUADS).putInt(at + 16, 1).putInt(at + 20, from).putInt(at + 24, which.n).putInt(at + 28, -1);
        for (int i = 0; i < 4; i++) LIST.putInt(at + 32 + i * 8, -1);
        LIST.putInt(at + 32, buffer).putInt(at + 36, 0).putInt(at + 64, picture).putInt(at + 68, lamps);
    }

    @SuppressWarnings("unchecked") private static boolean made() {
        if (RECIPES[3] != 0) return true;
        Object maker = System.getProperties().get("atw.gl.make");
        if (!(maker instanceof BiFunction)) { on = false; return false; }
        int[] state = new int[16];
        state[5] = GL11.GL_LEQUAL;
        state[6] = 1;
        state[7] = 15;
        // Sides that look away are left out by the chip.
        state[15] = 1;
        for (int i = 0; i < 4; i++) RECIPES[i] = ((BiFunction<String[], int[], Integer>) maker).apply(new String[]{(i < 2 ? SLIM_CORNER : WIDE_CORNER) + TEXT, "groundCorner", i % 2 == 0 ? "groundPlain" : "groundHoles"}, state);
        if (RECIPES[3] == 0) on = false;
        return on;
    }
}
