package com.atw.modern.feature;

import com.atw.modern.Atw;
import com.atw.modern.Config;
import com.atw.modern.game.Batch;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Diorama;
import com.atw.modern.game.Land;
import com.atw.modern.game.Mc;
import com.atw.modern.game.Pixels;
import com.atw.modern.game.Sheet;
import com.atw.optimalzone.map.AutoZoom;
import com.atw.optimalzone.map.Ground;
import com.atw.optimalzone.map.Inside;
import com.atw.optimalzone.map.MapArt;
import com.atw.optimalzone.map.MapPen;
import com.atw.optimalzone.map.MapProjection;
import com.atw.optimalzone.map.MapSheet;
import com.atw.optimalzone.map.MapZoom;
import com.atw.optimalzone.map.MinimapCircle;
import com.atw.optimalzone.map.TerrainCache;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
//#if MC >= 12111
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
//#else
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
//#endif
import net.minecraft.world.phys.Vec3;

/** The corner map and the big map. How they look is the 1.8.9 client's own code (com.atw.optimalzone.map); this ties it to the game. */
public final class Minimap {
    private static final int SMALL = 0, BIG = 1, PLAIN = 224;
    /** Lunar writes one line at the upper edge ("Flying", "Sprinting"), this high in interface pixels. The small map stays below it. */
    private static final double READOUT = 11;
    private static final int GONE = 0xFF949494, UNKNOWN = 0xFFADADAD;

    public boolean big;
    private final MapZoom zoom = new MapZoom();
    private final AutoZoom auto = new AutoZoom();
    private final Land land = new Land();
    private final Inside inside = new Inside(Sheet::new, Atw::log);
    private final TerrainCache[] caches = new TerrainCache[2];
    private final Diorama[] shaders = new Diorama[2];
    private Diorama insideShader;
    private final Batch shape = new Batch(), ground = new Batch();
    private final Pen pen = new Pen();
    private final List<Mark> marks = new ArrayList<>();
    private final List<AbstractHurtingProjectile> fireballs = new ArrayList<>();
    private Pixels plain;
    private Object world;
    private boolean angled;

    /** A player on the map, looked up once per tick. */
    private record Mark(AbstractClientPlayer player, int color, boolean invisible) {}

    /** Collects shapes until something else is drawn. The game leaves out shapes that run the wrong way round. */
    private final class Pen implements MapPen {
        private Canvas canvas;

        @Override
        public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb) {
            boolean turned = (x3 - x1) * (y4 - y2) - (y3 - y1) * (x4 - x2) > 0;
            shape.corner(x1, y1, 0, 0, argb);
            shape.corner(turned ? x4 : x2, turned ? y4 : y2, 0, 0, argb);
            shape.corner(x3, y3, 0, 0, argb);
            shape.corner(turned ? x2 : x4, turned ? y2 : y4, 0, 0, argb);
        }

        private void flush() {
            canvas.draw(shape, null);
            shape.clear();
        }
    }

    public void leave() {
        big = false;
        if (world == null) return;
        world = null;
        for (TerrainCache cache : caches) if (cache != null) cache.reset();
        inside.reset();
        land.in(null);
        auto.reset();
        marks.clear();
        fireballs.clear();
    }

    /** in, out or auto, for the map on screen. */
    public void zoom(String way) {
        zoom.change(way, big, auto.wanted());
    }

    /** Counted from close to far. On the small map 0 is automatic. */
    public int zoomLevel(boolean big) {
        return zoom.level(big);
    }

    public void zoomLevel(boolean big, int level) {
        zoom.setLevel(big, level);
    }

    private TerrainCache cache(int which) {
        if (caches[which] == null) {
            MapSheet.Maker maker = Sheet::new;
            caches[which] = which == BIG ? TerrainCache.big(maker, Atw::log) : TerrainCache.small(maker, Atw::log);
            shaders[which] = new Diorama(which == BIG ? "big" : "small");
        }
        return caches[which];
    }

    public void tick() {
        Config c = Config.get();
        if (!c.minimap) return;
        if (world != Mc.mc().level) {
            boolean open = big;
            leave();
            big = open;
            world = Mc.mc().level;
        }
        LocalPlayer me = Mc.mc().player;
        double x = me.getX(), y = me.getY(), z = me.getZ();
        land.in(Mc.mc().level);
        look(me);
        int which = big ? BIG : SMALL;
        TerrainCache cache = cache(which);
        angled = c.map3d && Diorama.ready();
        cache.setDiorama(angled);
        long start = System.nanoTime();
        if (c.mapRooms) inside.tick(world, land, x, y, z, angled);
        else inside.reset();
        int indoors = c.mapRooms ? inside.opening(y) : angled ? TerrainCache.indoors(land, x, y, z) : Ground.NONE;
        if (inside.active()) {
            // The surface stays ready for the way out.
            cache.tick(world, land, x, y, z, indoors, TerrainCache.PREWARM_NANOS, TerrainCache.PREWARM_SAMPLES);
            return;
        }
        cache.tick(world, land, x, y, z, indoors, TerrainCache.BUDGET_NANOS, TerrainCache.MOST_SAMPLES);
        // Once the small map is whole, the big one gets ready in the time that is left, so it opens whole. In Bed Wars it doesn't wait.
        if (!big && (BaseAlert.base != null || cache.isWarm()) && System.nanoTime() - start <= TerrainCache.PREWARM_HEADROOM_NANOS) {
            cache(BIG).setDiorama(angled);
            cache(BIG).tick(world, land, x, y, z, indoors, TerrainCache.PREWARM_NANOS, TerrainCache.PREWARM_SAMPLES);
        }
    }

    /** Who is near, for the markers and for the zoom. */
    private void look(LocalPlayer me) {
        marks.clear();
        fireballs.clear();
        double reach = reach();
        boolean count = auto.due();
        int entered = 0, around = 0, mine = BaseAlert.base == null ? -1 : Mc.teamColor(me);
        for (AbstractClientPlayer p : Mc.others()) {
            if (!p.isAlive() || !Outline.real(p)) continue;
            double dx = p.getX() - me.getX(), dz = p.getZ() - me.getZ(), away = Math.sqrt(dx * dx + dz * dz);
            int team = away <= Math.max(reach, AutoZoom.EXIT) ? Mc.teamColor(p) : -1;
            if (away <= reach) marks.add(new Mark(p, team < 0 ? UNKNOWN : 0xFF000000 | MapArt.bright(team), p.isInvisible()));
            if (!count || away > AutoZoom.EXIT || mine >= 0 && mine == team) continue;
            around++;
            if (away <= AutoZoom.ENTER) entered++;
        }
        if (count) auto.update(entered, around);
        for (Entity e : Mc.mc().level.entitiesForRendering()) {
            if (!(e instanceof AbstractHurtingProjectile) || !e.isAlive()) continue;
            double dx = e.getX() - me.getX(), dz = e.getZ() - me.getZ();
            if (dx * dx + dz * dz <= reach * reach) fireballs.add((AbstractHurtingProjectile) e);
        }
    }

    private double reach() {
        return big ? MapArt.markerReach(size(true) * 0.5F - MapArt.PADDING, true) * inside.bigScale(zoom.expandedScale()) : MapArt.markerReach(MapArt.SMALL * 0.5F - MapArt.PADDING, Config.get().mapRound) * auto.shown();
    }

    /** Map pixels per interface pixel. The map keeps its size on the screen when the interface is set larger than 1.8.9 would have it. */
    private static double unit() {
        double scale = Canvas.scale();
        return Math.min(scale, Math.max(1, Math.ceil(Mc.mc().getWindow().getHeight() / 480.0))) / scale;
    }

    private static float size(boolean big) {
        double unit = unit();
        return big ? MapArt.bigSize((int) (Canvas.width() / unit), (int) (Canvas.height() / unit)) : MapArt.SMALL;
    }

    public void draw(Canvas canvas, float partial) {
        Config c = Config.get();
        if (!c.minimap || world != Mc.mc().level || Mc.screen() != null && !Mc.screen().getClass().getSimpleName().equals("ChatScreen") && !Selftest.running() && !arranging) return;
        // The editor is for the small map.
        boolean big = this.big && !arranging, indoors = inside.active();
        TerrainCache cache = indoors ? inside.cache() : caches[big ? BIG : SMALL];
        if (cache == null) return;
        if (indoors && insideShader == null) insideShader = new Diorama("inside");
        double unit = unit(), width = Canvas.width() / unit, height = Canvas.height() / unit;
        float size = size(big), radius = size * 0.5F - MapArt.PADDING;
        boolean round = big || c.mapRound;
        // Lunar keeps its own readouts in the upper left.
        float x = (float) width / 2, y = (float) height / 2;
        if (!big) {
            if (dragging) drag(c, (float) width, (float) height, size, unit);
            x = c.place().left((float) width, size) + size / 2;
            y = c.place().top((float) height, size, above(unit)) + size / 2;
        }
        double blocks = auto.step(zoom.normalScale(auto.wanted()), System.nanoTime());
        if (big) blocks = inside.bigScale(zoom.expandedScale());
        LocalPlayer me = Mc.mc().player;
        Vec3 at = Mc.at(me, partial);
        // North up looks south to north, as someone who faces north would.
        double yaw = Math.toRadians(c.mapTurns ? Mc.yaw() : 180), sin = Math.sin(yaw), cos = Math.cos(yaw);

        pen.canvas = canvas;
        shape.clear();
        canvas.push();
        // Over the crosshair, which sits where the big map has the player's arrow.
        if (big) canvas.above();
        canvas.scale(unit, unit);
        MapArt.back(pen, x, y, radius, round);
        pen.flush();
        MapProjection view = MapProjection.FLAT;
        if (cache.canDraw()) {
            if (Diorama.ready()) {
                if (c.map3d) view = big ? MapProjection.EXPANDED : MapProjection.CORNER;
                place(cache, view, x, y, radius, round, at, sin, cos, blocks);
                (indoors ? insideShader : shaders[big ? BIG : SMALL]).draw(canvas, ground, cache, view, at.x, at.y, at.z, partial, sin, cos);
            } else {
                paint(canvas, cache, x, y, radius, round, at, sin, cos, blocks);
            }
        }
        float scale = (float) (view.scale / blocks);
        if (big && BaseAlert.base != null) {
            double dx = BaseAlert.base.x - at.x, dz = BaseAlert.base.z - at.z;
            float zoneX = x + (float) (-dx * cos - dz * sin) * scale, zoneY = y + (float) view.screenY(dx * sin - dz * cos, BaseAlert.base.y - at.y) * scale;
            MapArt.zone(pen, x, y, radius, zoneX, zoneY, (float) BaseAlert.OUTER * scale, (float) view.depth, MapArt.OUTER_ZONE);
            MapArt.zone(pen, x, y, radius, zoneX, zoneY, (float) BaseAlert.INNER * scale, (float) view.depth, MapArt.INNER_ZONE);
        }
        MapArt.frame(pen, x, y, radius, round);
        for (Mark mark : marks) {
            Vec3 there = Mc.at(mark.player, partial);
            double dx = there.x - at.x, dz = there.z - at.z, above = there.y - at.y;
            float mapX = (float) (-dx * cos - dz * sin) * scale, mapY = (float) view.screenY(dx * sin - dz * cos, above) * scale, fit = view.markerFit(mapX, mapY, radius, round);
            head(canvas, mark, x + mapX * fit, y + mapY * fit, above, there.y < land.bottom());
        }
        for (AbstractHurtingProjectile ball : fireballs) {
            Vec3 there = Mc.at(ball, partial), way = ball.getDeltaMovement();
            double dx = there.x - at.x, dz = there.z - at.z;
            float mapX = (float) (-dx * cos - dz * sin) * scale, mapY = (float) view.screenY(dx * sin - dz * cos, there.y - at.y) * scale, fit = view.markerFit(mapX, mapY, radius, round);
            MapArt.fireball(pen, x + mapX * fit, y + mapY * fit, -way.x * cos - way.z * sin, view.screenY(way.x * sin - way.z * cos, way.y));
        }
        MapArt.self(pen, x, y, Math.toRadians(Mc.yaw()) - yaw);
        if (arranging) outline(x - size / 2, y - size / 2, size, dragging || over(Mc.pointerX(), Mc.pointerY()));
        pen.flush();
        canvas.pop();
    }

    // ---- Moving it, while Lunar's HUD editor is open

    /** Set by Menus while that editor is on the screen. */
    public boolean arranging;
    private boolean dragging;
    private double gripX, gripY;

    private static float above(double unit) { return (float) Math.max(MapArt.MARGIN, READOUT / unit); }

    /** x and y are interface pixels. */
    private boolean over(double x, double y) {
        double unit = unit(), left = Config.get().place().left((float) (Canvas.width() / unit), MapArt.SMALL), top = Config.get().place().top((float) (Canvas.height() / unit), MapArt.SMALL, above(unit));
        gripX = x / unit - left;
        gripY = y / unit - top;
        return gripX >= 0 && gripY >= 0 && gripX < MapArt.SMALL && gripY < MapArt.SMALL;
    }

    /** The left button went down or up. True keeps it from the editor, which would start a selection of its own. */
    public boolean mouse(boolean down) {
        if (!down && dragging) {
            dragging = false;
            Config.get().placed();
            return true;
        }
        if (!down || !arranging || !Config.get().minimap || world == null) return false;
        return dragging = over(Mc.pointerX(), Mc.pointerY());
    }

    private void drag(Config c, float width, float height, float size, double unit) {
        if (!arranging) { mouse(false); return; }
        c.place().drag((float) (Mc.pointerX() / unit - gripX), (float) (Mc.pointerY() / unit - gripY), width, height, size);
    }

    private void outline(float left, float top, float size, boolean lit) {
        int color = lit ? 0xFF000000 | com.atw.rebrand.skin.Theme.accent().top : 0x88FFFFFF;
        for (float at = 0; at < size; at += 8) {
            float end = Math.min(size, at + 5);
            pen.quad(left + at, top - 1, left + at, top, left + end, top, left + end, top - 1, color);
            pen.quad(left + at, top + size, left + at, top + size + 1, left + end, top + size + 1, left + end, top + size, color);
            pen.quad(left - 1, top + at, left - 1, top + end, left, top + end, left, top + at, color);
            pen.quad(left + size, top + at, left + size, top + end, left + size + 1, top + end, left + size + 1, top + at, color);
        }
    }

    private void head(Canvas canvas, Mark mark, float x, float y, double above, boolean falling) {
        int color = falling ? GONE : mark.color;
        MapArt.headFrame(pen, x, y, color, mark.invisible);
        pen.flush();
        float half = MapArt.HEAD / 2;
        for (int u = 8; u <= 40; u += 32) shape.picture(x - half, y - half, x + half, y + half, u / 64F, 8 / 64F, (u + 8) / 64F, 16 / 64F, -1);
        canvas.draw(shape, Mc.skin(mark.player));
        shape.clear();
        MapArt.heightArrow(pen, x, y, above, color);
    }

    /** The map's outline on the screen with the places on the ring below its corners. */
    private void place(TerrainCache cache, MapProjection view, float x, float y, float radius, boolean round, Vec3 at, double sin, double cos, double blocks) {
        ground.clear();
        if (!round) {
            for (int i = 0; i < 4; i++) corner(cache, view, x, y, i < 2 ? -radius : radius, i == 0 || i == 3 ? -radius : radius, at, sin, cos, blocks);
            return;
        }
        for (int i = MinimapCircle.SEGMENTS; i > 0; i -= 2) {
            corner(cache, view, x, y, 0, 0, at, sin, cos, blocks);
            for (int j = i; j >= i - 2; j--) corner(cache, view, x, y, MinimapCircle.x(j) * radius, MinimapCircle.y(j) * radius, at, sin, cos, blocks);
        }
    }

    private void corner(TerrainCache cache, MapProjection view, float x, float y, float mapX, float mapY, Vec3 at, double sin, double cos, double blocks) {
        ground.corner(x + mapX, y + mapY, cache.textureX(view, mapX, mapY, at.x, sin, cos, blocks), cache.textureY(view, mapX, mapY, at.z, sin, cos, blocks), -1);
    }

    /** Without the shader: the ground from straight above, pixel by pixel. */
    private void paint(Canvas canvas, TerrainCache cache, float x, float y, float radius, boolean round, Vec3 at, double sin, double cos, double blocks) {
        if (plain == null) plain = new Pixels("map_plain", PLAIN, PLAIN);
        int[] colors = cache.surfaceSheet().data();
        int mask = TerrainCache.SIZE - 1;
        float per = 2 * radius / PLAIN;
        float startX = cache.textureX(MapProjection.FLAT, 0, 0, at.x, sin, cos, blocks), startY = cache.textureY(MapProjection.FLAT, 0, 0, at.z, sin, cos, blocks);
        float step = (float) (blocks / cache.blocksPerSample) * per, stepSin = (float) sin * step, stepCos = (float) cos * step;
        for (int py = 0; py < PLAIN; py++) {
            for (int px = 0; px < PLAIN; px++) {
                float mx = px + 0.5F - PLAIN / 2F, my = py + 0.5F - PLAIN / 2F;
                boolean out = round && mx * mx + my * my > PLAIN * PLAIN / 4F;
                int tx = (int) Math.floor(startX - stepCos * mx + stepSin * my) & mask, ty = (int) Math.floor(startY - stepSin * mx - stepCos * my) & mask;
                plain.set(px, py, out ? 0 : 0xF0000000 | colors[ty * TerrainCache.SIZE + tx] & 0xFFFFFF);
            }
        }
        plain.upload();
        shape.picture(x - radius, y - radius, x + radius, y + radius, 0, 0, 1, 1, -1);
        canvas.draw(shape, plain.id);
        shape.clear();
    }
}
