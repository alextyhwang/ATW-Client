package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.map.DioramaShader;
import com.atw.optimalzone.map.Ground;
import com.atw.optimalzone.map.Inside;
import com.atw.optimalzone.map.MapChange;
import com.atw.optimalzone.map.MapProjection;
import com.atw.optimalzone.map.MapSheet;
import com.atw.optimalzone.map.MinimapCircle;
import com.atw.optimalzone.map.TerrainCache;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import java.util.Locale;

/** Keeps the two terrain caches going in 1.8.9, draws them and counts what they cost. */
final class MinimapTerrainManager {
    private static final long PERFORMANCE_LOG_INTERVAL_NANOS = 10000000000L;

    private final TerrainCache normalCache = TerrainCache.small(Sheet::new, OptimalZoneMod::log);
    private final TerrainCache expandedCache = TerrainCache.big(Sheet::new, OptimalZoneMod::log);
    private final Inside inside = new Inside(Sheet::new, OptimalZoneMod::log);
    private final LoadedGround ground = new LoadedGround();
    private final DioramaShader shader = new DioramaShader(OptimalZoneMod::log);
    private final MapPicture picture = new MapPicture();
    final MapGpuTimer gpuTimer = new MapGpuTimer();

    private boolean terrainEnabled = true, rooms = true;
    private MapProjection projection = MapProjection.FLAT;
    private boolean diorama = !"classic".equalsIgnoreCase(System.getProperty("atwoverlay.mapStyle"));
    private long performanceWindowStartNanos;
    private long hudRenderTotalNanos;
    private long hudRenderMaxNanos;
    private long sampleTickTotalNanos;
    private long sampleTickMaxNanos;
    private long prepareTickTotalNanos;
    private long prepareTickMaxNanos;
    private long terrainTickTotalNanos;
    private long terrainTickMaxNanos;
    private long uploadTickTotalNanos;
    private long uploadTickMaxNanos;
    private long prewarmTickTotalNanos;
    private long prewarmTickMaxNanos;
    private long prewarmSampleTickTotalNanos;
    private long prewarmSampleTickMaxNanos;
    private long prewarmUploadTickTotalNanos;
    private long prewarmUploadTickMaxNanos;
    private long sampledPixels;
    private long changedSamples;
    private long sampleLimitTotal;
    private long uploadedPixels;
    private long uploadRectangles;
    private long fullUploads;
    private long prewarmSampledPixels;
    private long prewarmUploadedPixels;
    private long prewarmUploadRectangles;
    private long prewarmFullUploads;
    private int lastSampleLimit;
    private int lastIdleTier;
    private int maxIdleTier;
    private int lastPrewarmSampleLimit;
    private int hudFrameCount;
    private int sampleTickCount;
    private int uploadTickCount;
    private int terrainTickCount;
    private int prewarmTickCount;
    private int prewarmUploadTickCount;

    boolean isTerrainEnabled() {
        return terrainEnabled;
    }

    boolean toggleTerrain() {
        terrainEnabled = !terrainEnabled;
        return terrainEnabled;
    }

    String mapStyle() {
        return diorama ? "diorama" : "classic";
    }

    void setDiorama(boolean enabled) {
        diorama = enabled;
        normalCache.setDiorama(enabled);
        expandedCache.setDiorama(enabled);
    }

    /** Whether caves and rooms get a map of their own. */
    void setRooms(boolean enabled) {
        if (rooms && !enabled) inside.reset();
        rooms = enabled;
    }

    boolean indoors() {
        return inside.active();
    }

    /** Blocks per map pixel on the big map. */
    double bigScale(double chosen) {
        return inside.bigScale(chosen);
    }

    void reset() {
        inside.reset();
        projection = MapProjection.FLAT;
        picture.forget();
        inParts = null;
        normalCache.reset();
        expandedCache.reset();
        ground.in(null);
    }

    private World bigIn;
    private double bigX, bigY, bigZ;
    private int bigIndoors;

    void tick(World world, double localX, double localY, double localZ, boolean expandedActive, boolean prewarmExpanded, double sight, int parts) {
        if (!terrainEnabled || world == null) {
            return;
        }

        long start = System.nanoTime();
        bigIn = null;
        inParts = null;
        ground.in(world);
        if (rooms) inside.tick(world, ground, localX, localY, localZ, diorama);
        int indoors = rooms ? inside.opening(localY) : diorama ? TerrainCache.indoors(ground, localX, localY, localZ) : Ground.NONE;
        TerrainCache active = expandedActive ? expandedCache : normalCache;
        boolean room = inside.active();
        if (room) {
            // The surface stays ready for the way out.
            active.tick(world, ground, localX, localY, localZ, indoors, TerrainCache.PREWARM_NANOS, TerrainCache.PREWARM_SAMPLES);
            recordTerrainTick(inside.cache().work);
            recordPrewarmTick(active.work);
            inside.show(active, sight(expandedActive, sight));
            maybeLogPerformance(System.nanoTime());
            return;
        }
        active.tick(world, ground, localX, localY, localZ, indoors, TerrainCache.BUDGET_NANOS, TerrainCache.MOST_SAMPLES, parts);
        inParts = active.unfinished() ? active : null;
        if (inParts == null) recordTerrainTick(active.work);
        if (rooms) inside.show(active, sight(expandedActive, sight));
        maybeLogPerformance(System.nanoTime());
        // Once the small map is whole, the big one gets ready in the time that is left, so it opens whole. In Bed Wars it doesn't wait.
        if (expandedActive || !prewarmExpanded && !normalCache.isWarm() || System.nanoTime() - start > TerrainCache.PREWARM_HEADROOM_NANOS) return;
        bigIn = world;
        bigX = localX;
        bigY = localY;
        bigZ = localZ;
        bigIndoors = indoors;
    }

    private TerrainCache inParts;

    /** One more part of the last tick's look at the ground. */
    void lookOn(World world) {
        if (inParts == null || !terrainEnabled) return;
        ground.in(world);
        inParts.more();
        if (inParts.unfinished()) return;
        recordTerrainTick(inParts.work);
        inParts = null;
    }

    /** The second half of a tick, for the map that is not in view. Nothing when the first had no time to spare. */
    void prepareBig() {
        World world = bigIn;
        bigIn = null;
        if (world == null || !terrainEnabled) return;
        ground.in(world);
        expandedCache.tick(world, ground, bigX, bigY, bigZ, bigIndoors, TerrainCache.PREWARM_NANOS, TerrainCache.PREWARM_SAMPLES);
        recordPrewarmTick(expandedCache.work);
    }

    /** wide is half of the map's side in blocks, seen from straight above. */
    private static int sight(boolean expanded, double wide) {
        return (expanded ? MapProjection.EXPANDED : MapProjection.CORNER).sight(1, wide);
    }

    /** Once a frame, before the zoom is asked. */
    void step(long now) { inside.change().step(now); }

    MapProjection draw(
            MapBatch pen,
            boolean expanded,
            boolean round,
            float centerX,
            float centerY,
            float mapRadius,
            double localX,
            double localY,
            double localZ,
            float partialTicks,
            double yawSin,
            double yawCos,
            double displayBlocksPerPixel
    ) {
        projection = MapProjection.FLAT;
        if (!terrainEnabled) return projection;
        MapChange change = inside.change();
        TerrainCache surface = expanded ? expandedCache : normalCache;
        MapProjection view = expanded ? MapProjection.EXPANDED : MapProjection.CORNER;
        TerrainCache only = change.roomBelow() ? inside.cache() : surface;
        if (change.running() || !diorama || only == null || !only.canDraw() || !shader.ready()) picture.forget();
        else {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            boolean laid = picture.lay(pen, only, new MapPose(view, localX, localY, localZ, yawSin, yawCos, displayBlocksPerPixel), round, centerX, centerY, mapRadius);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            if (laid) return projection = view;
        }
        for (int layer = 0; layer < (change.running() ? 2 : 1); layer++) {
            TerrainCache cache = change.roomBelow() == (layer == 0) ? inside.cache() : surface;
            if (cache == null || !cache.canDraw()) continue;
            boolean upper = layer == 1;
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, ((Sheet) cache.surfaceSheet()).id());
            projection = MapProjection.FLAT;
            if (diorama && shader.begin(cache, ((Sheet) cache.spanSheet()).id(), view, localX, localY, localZ, partialTicks, yawSin, yawCos)) {
                projection = view;
            } else {
                // Classic and shader fallback use the same RGB, ignoring the packed height.
                GL11.glPushAttrib(GL11.GL_TEXTURE_BIT);
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL13.GL_COMBINE);
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_RGB, GL11.GL_REPLACE);
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_RGB, GL11.GL_TEXTURE);
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_ALPHA, GL11.GL_REPLACE);
                GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_ALPHA, GL13.GL_PRIMARY_COLOR);
            }
            try {
                MapChange.Corner corner = (x, y, alpha) -> pen.corner(centerX + x, centerY + y,
                        cache.textureX(projection, x, y, localX, yawSin, yawCos, displayBlocksPerPixel) / TerrainCache.SIZE,
                        cache.textureY(projection, x, y, localZ, yawSin, yawCos, displayBlocksPerPixel) / TerrainCache.SIZE,
                        // The shader brings the ground's own alpha.
                        Math.round(alpha * (projection == MapProjection.FLAT ? 240 : 255)) << 24 | 0xFFFFFF);
                if (change.running()) {
                    change.ground(upper, mapRadius, round, corner);
                    pen.draw(GL11.GL_QUADS);
                } else {
                    if (round) corner.at(0, 0, 1);
                    for (int i = 0; i <= (round ? MinimapCircle.SEGMENTS : 3); i++) {
                        if (round) corner.at(MinimapCircle.x(i) * mapRadius, MinimapCircle.y(i) * mapRadius, 1);
                        else corner.at(i == 0 || i == 3 ? -mapRadius : mapRadius, i < 2 ? mapRadius : -mapRadius, 1);
                    }
                    pen.draw(GL11.GL_TRIANGLE_FAN);
                }
            } finally {
                if (projection == MapProjection.FLAT) GL11.glPopAttrib();
                else shader.end();
                GL11.glDisable(GL11.GL_TEXTURE_2D);
            }
        }
        return projection;
    }

    /** Whether the ground may be needed as a picture in this frame. */
    boolean pictured() { return picture.asked(); }

    /** Before the world. The place in the map's middle may differ a little from the one it is painted for. */
    void beforeWorld(MapBatch pen, boolean expanded, double x, double feet, double z, float partialTicks, double yawSin, double yawCos, double blocks) {
        TerrainCache cache = inside.change().roomBelow() ? inside.cache() : expanded ? expandedCache : normalCache;
        if (inside.change().running() || !terrainEnabled || !diorama || cache == null || !cache.canDraw()) return;
        Sheet surface = (Sheet) cache.surfaceSheet(), under = (Sheet) cache.spanSheet();
        picture.renew(pen, shader, cache, surface.id(), under.id(), new MapPose(expanded ? MapProjection.EXPANDED : MapProjection.CORNER, x, feet, z, yawSin, yawCos, blocks), partialTicks,
                surface.changes + under.changes);
    }

    void recordHudRender(long renderNanos) {
        long nowNanos = System.nanoTime();
        startPerformanceWindow(nowNanos);
        hudFrameCount++;
        hudRenderTotalNanos += renderNanos;
        hudRenderMaxNanos = Math.max(hudRenderMaxNanos, renderNanos);
        maybeLogPerformance(nowNanos);
    }

    String performanceSummary() {
        return performanceSummary(false);
    }

    void resetPerformance() {
        performanceSummary(true);
        gpuTimer.reset();
    }

    private void recordTerrainTick(TerrainCache.Work work) {
        startPerformanceWindow(System.nanoTime());
        terrainTickCount++;
        terrainTickTotalNanos += work.totalNanos;
        terrainTickMaxNanos = Math.max(terrainTickMaxNanos, work.totalNanos);
        prepareTickTotalNanos += work.prepareNanos;
        prepareTickMaxNanos = Math.max(prepareTickMaxNanos, work.prepareNanos);
        sampleTickCount++;
        sampleTickTotalNanos += work.sampleNanos;
        sampleTickMaxNanos = Math.max(sampleTickMaxNanos, work.sampleNanos);
        sampledPixels += work.samples;
        changedSamples += work.changed;
        sampleLimitTotal += work.limit;
        lastSampleLimit = work.limit;
        lastIdleTier = work.idleTier;
        maxIdleTier = Math.max(maxIdleTier, work.idleTier);
        if (work.uploadedPixels > 0) {
            uploadTickCount++;
            uploadTickTotalNanos += work.uploadNanos;
            uploadTickMaxNanos = Math.max(uploadTickMaxNanos, work.uploadNanos);
            uploadedPixels += work.uploadedPixels;
            uploadRectangles += work.rectangles;
            fullUploads += work.fullUploads;
        }
    }

    private void recordPrewarmTick(TerrainCache.Work work) {
        prewarmTickCount++;
        prewarmTickTotalNanos += work.totalNanos;
        prewarmTickMaxNanos = Math.max(prewarmTickMaxNanos, work.totalNanos);
        prewarmSampleTickTotalNanos += work.sampleNanos;
        prewarmSampleTickMaxNanos = Math.max(prewarmSampleTickMaxNanos, work.sampleNanos);
        prewarmSampledPixels += work.samples;
        lastPrewarmSampleLimit = work.limit;
        if (work.uploadedPixels > 0) {
            prewarmUploadTickCount++;
            prewarmUploadTickTotalNanos += work.uploadNanos;
            prewarmUploadTickMaxNanos = Math.max(prewarmUploadTickMaxNanos, work.uploadNanos);
            prewarmUploadedPixels += work.uploadedPixels;
            prewarmUploadRectangles += work.rectangles;
            prewarmFullUploads += work.fullUploads;
        }
    }

    private void startPerformanceWindow(long nowNanos) {
        if (performanceWindowStartNanos == 0L) {
            performanceWindowStartNanos = nowNanos;
        }
    }

    private void maybeLogPerformance(long nowNanos) {
        startPerformanceWindow(nowNanos);
        if (nowNanos - performanceWindowStartNanos < PERFORMANCE_LOG_INTERVAL_NANOS) {
            return;
        }

        OptimalZoneMod.log(performanceSummary(false));
        performanceWindowStartNanos = nowNanos;
    }

    private String performanceSummary(boolean reset) {
        double renderAverageMillis = averageMillis(hudRenderTotalNanos, hudFrameCount);
        double terrainTickAverageMillis = averageMillis(terrainTickTotalNanos, terrainTickCount);
        double prepareAverageMillis = averageMillis(prepareTickTotalNanos, terrainTickCount);
        double sampleAverageMillis = averageMillis(sampleTickTotalNanos, sampleTickCount);
        double sampleLimitAverage = average(sampleLimitTotal, sampleTickCount);
        double uploadAverageMillis = averageMillis(uploadTickTotalNanos, uploadTickCount);
        double prewarmAverageMillis = averageMillis(prewarmTickTotalNanos, prewarmTickCount);
        double prewarmSampleAverageMillis = averageMillis(prewarmSampleTickTotalNanos, prewarmTickCount);
        double prewarmUploadAverageMillis = averageMillis(prewarmUploadTickTotalNanos, prewarmUploadTickCount);
        String summary = String.format(
                Locale.ROOT,
                "[Minimap Perf] frames=%d hudAvg=%.3fms hudMax=%.3fms terrainTicks=%d terrainAvg=%.3fms terrainMax=%.3fms prepareAvg=%.3fms prepareMax=%.3fms sampleTicks=%d sampleAvg=%.3fms sampleMax=%.3fms sampleCapAvg=%.1f sampleCapLast=%d idleNow=%d idleMax=%d changed=%d uploadTicks=%d uploadAvg=%.3fms uploadMax=%.3fms uploadRects=%d fullUploads=%d sampled=%d uploaded=%d prewarmTicks=%d prewarmAvg=%.3fms prewarmMax=%.3fms prewarmSampleAvg=%.3fms prewarmSampleMax=%.3fms prewarmCapLast=%d prewarmUploadTicks=%d prewarmUploadAvg=%.3fms prewarmUploadMax=%.3fms prewarmRects=%d prewarmFullUploads=%d prewarmSampled=%d prewarmUploaded=%d expandedWarm=%d",
                hudFrameCount,
                renderAverageMillis,
                nanosToMillis(hudRenderMaxNanos),
                terrainTickCount,
                terrainTickAverageMillis,
                nanosToMillis(terrainTickMaxNanos),
                prepareAverageMillis,
                nanosToMillis(prepareTickMaxNanos),
                sampleTickCount,
                sampleAverageMillis,
                nanosToMillis(sampleTickMaxNanos),
                sampleLimitAverage,
                lastSampleLimit,
                lastIdleTier,
                maxIdleTier,
                changedSamples,
                uploadTickCount,
                uploadAverageMillis,
                nanosToMillis(uploadTickMaxNanos),
                uploadRectangles,
                fullUploads,
                sampledPixels,
                uploadedPixels,
                prewarmTickCount,
                prewarmAverageMillis,
                nanosToMillis(prewarmTickMaxNanos),
                prewarmSampleAverageMillis,
                nanosToMillis(prewarmSampleTickMaxNanos),
                lastPrewarmSampleLimit,
                prewarmUploadTickCount,
                prewarmUploadAverageMillis,
                nanosToMillis(prewarmUploadTickMaxNanos),
                prewarmUploadRectangles,
                prewarmFullUploads,
                prewarmSampledPixels,
                prewarmUploadedPixels,
                expandedCache.isWarm() ? 1 : 0
        );

        if (reset) {
            performanceWindowStartNanos = System.nanoTime();
            hudRenderTotalNanos = 0L;
            hudRenderMaxNanos = 0L;
            sampleTickTotalNanos = 0L;
            sampleTickMaxNanos = 0L;
            prepareTickTotalNanos = 0L;
            prepareTickMaxNanos = 0L;
            terrainTickTotalNanos = 0L;
            terrainTickMaxNanos = 0L;
            uploadTickTotalNanos = 0L;
            uploadTickMaxNanos = 0L;
            prewarmTickTotalNanos = 0L;
            prewarmTickMaxNanos = 0L;
            prewarmSampleTickTotalNanos = 0L;
            prewarmSampleTickMaxNanos = 0L;
            prewarmUploadTickTotalNanos = 0L;
            prewarmUploadTickMaxNanos = 0L;
            sampledPixels = 0L;
            changedSamples = 0L;
            sampleLimitTotal = 0L;
            uploadedPixels = 0L;
            uploadRectangles = 0L;
            fullUploads = 0L;
            prewarmSampledPixels = 0L;
            prewarmUploadedPixels = 0L;
            prewarmUploadRectangles = 0L;
            prewarmFullUploads = 0L;
            lastSampleLimit = 0;
            lastIdleTier = 0;
            maxIdleTier = 0;
            lastPrewarmSampleLimit = 0;
            hudFrameCount = 0;
            sampleTickCount = 0;
            uploadTickCount = 0;
            terrainTickCount = 0;
            prewarmTickCount = 0;
            prewarmUploadTickCount = 0;
        }

        return summary + " style=" + mapStyle() + " projection=" + projection + gpuTimer.summary();
    }

    private static double averageMillis(long totalNanos, int count) {
        return count == 0 ? 0.0D : nanosToMillis(totalNanos) / count;
    }

    private static double average(long total, int count) {
        return count == 0 ? 0.0D : (double) total / (double) count;
    }

    private static double nanosToMillis(long nanos) {
        return nanos / 1000000.0D;
    }

    /** A texture of Minecraft's, sent in parts. */
    private static final class Sheet implements MapSheet {
        private final DynamicTexture texture;
        private final int width;
        private int[] part = new int[1024];
        /** How often something was sent. */
        private int changes;

        private Sheet(String name, int width, int height) {
            texture = new DynamicTexture(width, height);
            this.width = width;
        }

        private int id() {
            return texture.getGlTextureId();
        }

        @Override public int[] data() {
            return texture.getTextureData();
        }

        @Override public void upload(int x, int y, int w, int h) {
            changes++;
            int[] from = data();
            if (w != width || y != 0) {
                if (part.length < w * h) part = new int[Math.max(w * h, 2 * part.length)];
                for (int row = 0; row < h; row++) System.arraycopy(from, (y + row) * width + x, part, row * w, w);
                from = part;
            }
            // Neither smoothed nor clamped: the map wraps around.
            TextureUtil.bindTexture(id());
            TextureUtil.uploadTextureSub(0, from, w, h, x, y, false, false, false);
        }
    }
}
