//#only MC == 260401
package com.atw.modern.shaders;

import com.atw.modern.Atw;
import com.atw.modern.mixin.IrisPipelineAccess;
import com.atw.modern.mixin.IrisShadowAccess;
import com.atw.modern.mixin.IrisUniformsAccess;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.LocalSectionIndex;
import net.caffeinemc.mods.sodium.client.render.chunk.UniformBufferManager;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.util.iterator.ByteIterator;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.shadows.frustum.BoxCuller;
import net.irisshaders.iris.shadows.frustum.fallback.BoxCullingFrustum;
import net.irisshaders.iris.targets.ClearPass;
import net.irisshaders.iris.targets.RenderTarget;
import net.irisshaders.iris.uniforms.CameraUniforms;
import net.irisshaders.iris.uniforms.buffer.FrameUniforms;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * The ground's shadow, kept between frames. One map is finished and used, a second one grows by a slice of the ground in each
 * frame and then takes its place, about every 50 ms. What moves is drawn into the finished map in every frame, as always. The pack
 * is told the matrix its map was made with, moved along with the camera, so a shadow never lies beside its place.
 *
 * <p>All frames cost the same: there is none that draws everything. The slices hold the ground on all sides, also behind the
 * player, because a quick turn must not find holes. Packs that write something else than the map while the ground is drawn, such
 * as colored light, and those that work on the map afterwards, get every frame drawn anew, as Iris does it.
 */
public final class KeptShadow {
    /** Off: it gained 3 % on an RTX 4070 and lost on an M3 Pro. -Datw.shadow.keep=true tries it, and the test driver changes it while playing. */
    public static boolean wanted = Boolean.getBoolean("atw.shadow.keep");
    /** How long one map may take to grow, in seconds. What changes in the ground shows after one to two of these. */
    private static final double PERIOD = 0.05;
    private static final int MOST = 12;
    /**
     * The ground on all sides is about three times what Iris draws, the part that throws shadows into view. With few slices that costs more
     * than it saves: on an M3 Pro three were slower and five the same. So it begins from about 130 FPS and ends below 100.
     */
    private static final double BEGIN = 6.5, END = 5;
    /** A jump of the camera in blocks, or of the sun, after which the whole map is drawn at once. */
    private static final double JUMP = 16, TURN = 0.03;
    private static final String[] MATRICES = {"shadowModelView", "iris_ShadowModelViewMatrix"};

    private static KeptShadow now;
    /** The original matrix is asked for, not ours. */
    private static boolean plain;
    private static boolean failed, told;
    private static double frameTime = 1 / 60.0;
    private static long lastFrame;

    private final IrisRenderingPipeline pipeline;
    private final ShadowRenderTargets targets;
    private Kept used, growing;
    private boolean valid, whole, active, slicing, drawing;
    private int slice, slices = 1;
    private final Map<GpuTexture, GpuTextureView> instead = new IdentityHashMap<>();
    private UniformBufferManager uniforms;
    private ByteBuffer changed;
    private GpuBuffer forSlice;

    private KeptShadow(IrisRenderingPipeline pipeline, ShadowRenderTargets targets) {
        this.pipeline = pipeline;
        this.targets = targets;
    }

    /** Depth and colors of one map, and where the sun and the camera were. */
    private static final class Kept {
        private final GpuTexture depth;
        private final GpuTextureView depthView;
        private final GpuTexture[] colors;
        private final GpuTextureView[] views;
        private Matrix4f matrix = new Matrix4f();
        private Vector3d from = new Vector3d();

        Kept(ShadowRenderTargets like) {
            int size = like.getResolution();
            depth = RenderSystem.getDevice().createTexture("ATW kept shadow", 15, like.getDepthTexture().getFormat(), size, size, 1, 1);
            depthView = RenderSystem.getDevice().createTextureView(depth);
            colors = new GpuTexture[like.getRenderTargetCount()];
            views = new GpuTextureView[colors.length];
            for (int i = 0; i < colors.length; i++) {
                RenderTarget target = like.get(i);
                if (target == null) continue;
                colors[i] = RenderSystem.getDevice().createTexture("ATW kept shadow color " + i, 15, target.getTextureView(false, false).texture().getFormat(), size, size, 1, 1);
                views[i] = RenderSystem.getDevice().createTextureView(colors[i]);
            }
        }

        boolean fits(ShadowRenderTargets like) {
            for (int i = 0; i < colors.length; i++) if ((colors[i] == null) != (like.get(i) == null)) return false;
            return depth.getWidth(0) == like.getResolution();
        }

        Matrix4f at(Vector3d camera) {
            return new Matrix4f(matrix).translate((float) (camera.x - from.x), (float) (camera.y - from.y), (float) (camera.z - from.z));
        }

        void close() {
            depthView.close();
            depth.close();
            for (int i = 0; i < colors.length; i++) if (colors[i] != null) {
                views[i].close();
                colors[i].close();
            }
        }
    }

    // What the hooks call.

    /** Before anything of a frame is drawn or told to the pack. */
    public static void begin(IrisRenderingPipeline pipeline) {
        long time = System.nanoTime();
        if (lastFrame != 0) frameTime += (Math.min(0.2, (time - lastFrame) / 1e9) - frameTime) * 0.05;
        lastFrame = time;
        if (now != null && now.pipeline != pipeline) drop();
        if (!wanted || failed) {
            if (now != null) now.active = now.valid = false;
            return;
        }
        try {
            if (now == null) {
                ShadowRenderTargets targets = ((IrisPipelineAccess) pipeline).atw$shadowTargets();
                if (((IrisPipelineAccess) pipeline).atw$shadows() == null || targets == null) return;
                now = new KeptShadow(pipeline, targets);
            }
            now.start();
        } catch (Throwable t) {
            fail(t);
        }
    }

    private boolean possible() {
        IrisShadowAccess shadows = (IrisShadowAccess) ((IrisPipelineAccess) pipeline).atw$shadows();
        if (!shadows.atw$ground() || shadows.atw$voxels() || shadows.atw$distant() || !((com.atw.modern.mixin.IrisShadowPassesAccess) shadows.atw$passes()).atw$passes().isEmpty()) return false;
        for (int i = 0; i < targets.getRenderTargetCount(); i++) if (targets.isFlipped(i)) return false;
        return net.irisshaders.iris.gui.option.IrisVideoSettings.getOverriddenShadowDistance(net.irisshaders.iris.gui.option.IrisVideoSettings.shadowDistance) != 0;
    }

    private void start() {
        drawing = slicing = false;
        double room = PERIOD / frameTime;
        active = room >= (active ? END : BEGIN) && possible();
        if (!active) {
            valid = false;
            return;
        }
        Vector3d camera = CameraUniforms.getUnshiftedCameraPosition();
        Matrix4f fresh = fresh();
        if (used == null || !used.fits(targets)) {
            closeMaps();
            used = new Kept(targets);
            growing = new Kept(targets);
            valid = false;
        }
        if (valid && slice == slices) {
            Kept done = growing;
            growing = used;
            used = done;
            slice = 0;
        }
        whole = !valid || camera.distance(used.from) > JUMP || turned(fresh, used.matrix);
        Kept next = whole ? used : growing;
        if (whole) slice = 0;
        if (slice == 0) {
            next.matrix = fresh;
            next.from = camera;
            slices = whole ? 1 : Math.max(2, Math.min(MOST, (int) Math.round(PERIOD / frameTime)));
        }
        if (!told) {
            told = true;
            Atw.log("The ground's shadow is kept between frames");
        }
    }

    private Matrix4f fresh() {
        IrisShadowAccess shadows = (IrisShadowAccess) ((IrisPipelineAccess) pipeline).atw$shadows();
        plain = true;
        try {
            return new Matrix4f(ShadowRenderer.createShadowModelView(shadows.atw$rotation(), shadows.atw$interval(), shadows.atw$near(), shadows.atw$far()).last().pose());
        } finally {
            plain = false;
        }
    }

    private static boolean turned(Matrix4f a, Matrix4f b) {
        for (int column = 0; column < 3; column++) for (int row = 0; row < 3; row++) if (Math.abs(a.get(column, row) - b.get(column, row)) > TURN) return true;
        return false;
    }

    /** The matrix of the map that is used, for everything but the slice. Null: Iris's own. */
    public static Matrix4f matrix() {
        return plain || now == null || !now.active ? null : now.used.at(CameraUniforms.getUnshiftedCameraPosition());
    }

    /** The ground on all sides, for the search of its sections. Null: only what Iris would draw. */
    public static BoxCullingFrustum around(ShadowRenderer shadows) {
        if (now == null || !now.active) return null;
        IrisShadowAccess access = (IrisShadowAccess) shadows;
        float far = access.atw$multiplier() < 0 ? net.irisshaders.iris.gui.option.IrisVideoSettings.shadowDistance * 16 : access.atw$half() * access.atw$multiplier();
        BoxCullingFrustum box = new BoxCullingFrustum(new BoxCuller(far));
        Vector3d camera = CameraUniforms.getUnshiftedCameraPosition();
        box.prepare(camera.x, camera.y, camera.z);
        now.slicing = true;
        return box;
    }

    public static boolean slicing() {
        return now != null && now.slicing;
    }

    /** Of a region's sections those in this frame's slice, spread so that each slice has about as much to draw. */
    public static ByteIterator slice(RenderRegion region, ByteIterator all) {
        if (all == null || now == null || now.slices == 1) return all;
        int slice = now.slice, slices = now.slices, x = region.getChunkX(), y = region.getChunkY(), z = region.getChunkZ();
        return new ByteIterator() {
            private int next = -1;

            @Override public boolean hasNext() {
                while (next < 0 && all.hasNext()) {
                    int at = all.nextByteAsInt();
                    int mixed = (x + LocalSectionIndex.unpackX(at)) * 0x9E3779B1 ^ (y + LocalSectionIndex.unpackY(at)) * 0x85EBCA77 ^ (z + LocalSectionIndex.unpackZ(at)) * 0xC2B2AE3D;
                    mixed = (mixed ^ mixed >>> 15) * 0x2C1B3C6D;
                    if (Math.floorMod(mixed ^ mixed >>> 13, slices) == slice) next = at;
                }
                return next >= 0;
            }

            @Override public int nextByteAsInt() {
                if (!hasNext()) throw new java.util.NoSuchElementException();
                int found = next;
                next = -1;
                return found;
            }
        };
    }

    /** The slice goes into the growing map, with that map's matrix. */
    public static void beforeGround() {
        if (now == null || !now.slicing) return;
        try {
            now.open();
        } catch (Throwable t) {
            fail(t);
        }
    }

    private void open() {
        Kept into = whole ? used : growing;
        instead.clear();
        instead.put(targets.getDepthTexture(), into.depthView);
        for (int i = 0; i < into.views.length; i++) if (into.views[i] != null) instead.put(targets.get(i).getTextureView(false, false).texture(), into.views[i]);
        drawing = true;
        if (slice == 0) {
            encoder().clearDepthTexture(into.depth, 1.0);
            List<ClearPass> clears = ((IrisPipelineAccess) pipeline).atw$shadowClears();
            ClearPass.executeAll(clears, new Vector4f(1));
        }
        if (!whole) tell(into.at(CameraUniforms.getUnshiftedCameraPosition()));
    }

    private static CommandEncoder encoder() {
        return RenderSystem.getDevice().createCommandEncoder();
    }

    /** Writes another shadow matrix into what the pack reads, or its own values again. The chip does this in its place between the passes. */
    private void tell(Matrix4f matrix) {
        FrameUniforms frame = ((IrisPipelineAccess) pipeline).atw$frameUniforms();
        ByteBuffer own = ((IrisUniformsAccess) frame).atw$data();
        // Metal does writes of a frame ahead of its passes, but keeps for each draw which buffer it reads: there the slice gets one of its own.
        boolean metal = RenderSystem.getDevice().getDeviceInfo().backendName().equals("Metal");
        if (matrix == null) {
            if (metal) ((IrisPipelineAccess) pipeline).atw$samplers().beginFrame(frame.snapshot());
            else encoder().writeToBuffer(frame.snapshot(), own.duplicate().order(ByteOrder.nativeOrder()));
            return;
        }
        if (changed == null || changed.capacity() != own.remaining()) {
            MemoryUtil.memFree(changed);
            changed = MemoryUtil.memAlloc(own.remaining());
        }
        changed.clear();
        changed.put(own.duplicate()).flip();
        Matrix4f inverse = new Matrix4f(matrix).invert();
        for (String name : MATRICES) {
            put(frame, name, matrix);
            put(frame, name + "Inverse", inverse);
        }
        if (!metal) {
            encoder().writeToBuffer(frame.snapshot(), changed);
            return;
        }
        if (forSlice == null || forSlice.size() < changed.remaining()) {
            if (forSlice != null) forSlice.close();
            forSlice = RenderSystem.getDevice().createBuffer(() -> "ATW kept shadow uniforms", 136, (long) changed.remaining());
        }
        encoder().writeToBuffer(forSlice.slice(), changed);
        ((IrisPipelineAccess) pipeline).atw$samplers().beginFrame(forSlice.slice());
    }

    private void put(FrameUniforms frame, String name, Matrix4f value) {
        var place = frame.getLayout().uniforms().get(name);
        if (place != null) value.get(place.offset(), changed);
    }

    /** What Iris draws into, exchanged while the slice is drawn. */
    public static GpuTextureView instead(GpuTextureView view) {
        if (now == null || !now.drawing || view == null) return view;
        return now.instead.getOrDefault(view.texture(), view);
    }

    public static List<GpuTextureView> instead(List<GpuTextureView> views) {
        return now == null || !now.drawing ? views : views.stream().map(KeptShadow::instead).toList();
    }

    public static ChunkRenderMatrices matrices(UniformBufferManager manager, ChunkRenderMatrices given) {
        if (now == null || !now.drawing) return given;
        now.uniforms = manager;
        return now.whole ? given : new ChunkRenderMatrices(given.projection(), now.growing.at(CameraUniforms.getUnshiftedCameraPosition()));
    }

    /** The finished map becomes the one that players and water are drawn into. */
    public static void afterGround() {
        if (now == null || !now.drawing) return;
        try {
            now.finish();
        } catch (Throwable t) {
            fail(t);
        }
    }

    private void finish() {
        drawing = slicing = false;
        // Water comes next, with the matrix of the finished map.
        if (uniforms != null) uniforms.prepareFrame();
        uniforms = null;
        if (!whole) tell(null);
        slice = whole ? 0 : slice + 1;
        valid = true;
        int size = targets.getResolution();
        encoder().copyTextureToTexture(used.depth, targets.getDepthTexture(), 0, 0, 0, 0, 0, size, size);
        for (int i = 0; i < used.colors.length; i++)
            if (used.colors[i] != null) encoder().copyTextureToTexture(used.colors[i], targets.get(i).getTextureView(false, false).texture(), 0, 0, 0, 0, 0, size, size);
    }

    /** What is kept, for the test driver. */
    public static String state() {
        return failed ? "failed" : now == null ? "none" : now.active ? "kept in " + now.slices + " slices" : "not with this pack or at this frame rate";
    }

    public static void gone(ShadowRenderTargets targets) {
        if (now != null && now.targets == targets) drop();
    }

    private void closeMaps() {
        if (used != null) used.close();
        if (growing != null) growing.close();
        used = growing = null;
    }

    private static void drop() {
        now.closeMaps();
        MemoryUtil.memFree(now.changed);
        if (now.forSlice != null) now.forSlice.close();
        now = null;
    }

    private static void fail(Throwable t) {
        failed = true;
        if (now != null) now.active = now.slicing = now.drawing = false;
        Atw.log("The ground's shadow is drawn anew in every frame: " + t);
        t.printStackTrace();
    }
}
