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
import com.atw.modern.link.LunarMap;
import com.atw.optimalzone.map.AutoZoom;
import com.atw.optimalzone.map.Ground;
import com.atw.optimalzone.map.Inside;
import com.atw.optimalzone.map.MapArt;
import com.atw.optimalzone.map.MapChange;
import com.atw.optimalzone.map.MapMark;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
//#if MC >= 12111
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
//#else
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
//#endif
import net.minecraft.world.phys.Vec3;

/** The corner map and the big map. How they look is the 1.8.9 client's own code (com.atw.optimalzone.map); this ties it to the game. */
public final class Minimap {
    private static final int SMALL = 0, BIG = 1, PLAIN = 224;
    /** Lunar writes one line at the upper edge ("Flying", "Sprinting"), this high in interface pixels. A small map of its own stays below it. */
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
    /** Lunar's waypoints here, read a few times a second, and the animals and monsters of the player's own world. */
    private final List<MapMark> waypoints = new ArrayList<>();
    private final List<Mob> creatures = new ArrayList<>();
    private int waypointsAge;
    /** What Lunar's settings said last tick. */
    private boolean round, turns = true, border = true, compass, farWaypoints;
    private int borderColor, compassColor;
    /** Below the small map. */
    private final List<String> lines = new ArrayList<>();
    /** How far the big map was dragged away from the player, while the pointer is free. */
    public double panX, panZ;
    boolean pointing;
    private int chosenSmall = 0, chosenBig = 4;

    /** A player on the map, looked up once per tick. */
    private record Mark(AbstractClientPlayer player, int color, boolean invisible) {}

    /** Collects shapes until something else is drawn. The game leaves out shapes that run the wrong way round. */
    private final class Pen implements MapPen {
        private Canvas canvas;
        /** The texture with all heads, or null: then plain shapes have none and each head is a draw of its own. */
        private Object heads;
        /** A white place in it. */
        private float u, v;
        private final java.util.Map<Long, Batch.Part> stamps = new java.util.HashMap<>();

        @Override
        public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb) {
            boolean turned = (x3 - x1) * (y4 - y2) - (y3 - y1) * (x4 - x2) > 0;
            shape.corner(x1, y1, u, v, argb);
            shape.corner(turned ? x4 : x2, turned ? y4 : y2, u, v, argb);
            shape.corner(x3, y3, u, v, argb);
            shape.corner(turned ? x2 : x4, turned ? y2 : y4, u, v, argb);
        }

        /** What never changes is worked out once and only moved. */
        @Override
        public void stamp(long key, float x, float y, Stamp shapes) {
            Batch.Part kept = stamps.get(key);
            if (kept == null) {
                // Each color a player tries out leaves one behind.
                if (stamps.size() >= 256) stamps.clear();
                int from = shape.size();
                shapes.draw(this, 0, 0);
                stamps.put(key, kept = shape.cut(from));
            }
            shape.add(kept, x, y);
        }

        private void begin(Canvas on) {
            canvas = on;
            //#if MC < 12105
            Object now = com.atw.modern.game.Heads.begin();
            if (now != heads) stamps.clear();
            heads = now;
            u = heads == null ? 0 : com.atw.modern.game.Heads.WHITE_U;
            v = heads == null ? 0 : com.atw.modern.game.Heads.WHITE_V;
            //#endif
        }

        private void flush() {
            canvas.draw(shape, heads);
            shape.clear();
        }
    }

    public void leave() {
        big = false;
        pieces.forget();
        if (world == null) return;
        world = null;
        for (TerrainCache cache : caches) if (cache != null) cache.reset();
        inside.reset();
        land.in(null);
        auto.reset();
        marks.clear();
        fireballs.clear();
        waypoints.clear();
        creatures.clear();
        waypointsAge = 0;
        panX = panZ = 0;
    }

    /** Whether there is a map now: Lunar's switch once the two are one, which a server can have too. */
    public static boolean on() { return LunarMap.linked() ? LunarMap.on() : Config.get().minimap; }

    public void turn(boolean on) {
        Config.get().minimap = on;
        LunarMap.turn(on);
        Config.get().save();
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
        if (big) Config.get().mapBigZoom = level;
        else Config.get().mapZoom = level;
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
        if (world == Mc.mc().level) pieces.rest();
        else pieces.forget();
        if (!on()) return;
        if (chosenSmall != c.mapZoom) zoom.setLevel(false, chosenSmall = Math.max(0, Math.min(4, c.mapZoom)));
        if (chosenBig != c.mapBigZoom) zoom.setLevel(true, chosenBig = Math.max(0, Math.min(4, c.mapBigZoom)));
        if (world != Mc.mc().level) {
            boolean open = big;
            leave();
            big = open;
            world = Mc.mc().level;
        }
        if (Mc.screen() == null) {
            // Lunar's page for a waypoint, opened from the pointer's screen, is done.
            if (pointing && big) point();
            else panX = panZ = 0;
            pointing = false;
        }
        LocalPlayer me = Mc.mc().player;
        groundX = me.getX() + panX;
        groundY = me.getY();
        groundZ = me.getZ() + panZ;
        lunar(me);
        look(me);
        pieces.begin(groundLater);
    }

    /** Off: in the tick itself. Can change while the game runs. */
    public static boolean groundLater = Boolean.parseBoolean(System.getProperty("atw.groundLater", com.atw.modern.Atw.AFTER_TICK));
    /** The look at the ground for the last tick, at the beginning of the next frames, where nothing is being drawn yet: what is in view first, then the big map while it is only prepared. */
    private final com.atw.optimalzone.map.AfterTick pieces = new com.atw.optimalzone.map.AfterTick(0, this::lookAtGround, this::prepareBig);
    private double groundX, groundY, groundZ;
    private int groundIndoors;
    private boolean bigToo;

    public void frame() { pieces.frame(); }

    private void lookAtGround() {
        bigToo = false;
        if (world == null || world != Mc.mc().level) return;
        Config c = Config.get();
        double x = groundX, y = groundY, z = groundZ;
        land.in(Mc.mc().level);
        int which = big ? BIG : SMALL;
        TerrainCache cache = cache(which);
        angled = c.map3d && Diorama.ready();
        cache.setDiorama(angled);
        double wide = size(big) / 2 * (big ? inside.bigScale(zoom.expandedScale()) : zoom.normalScale(auto.wanted()));
        int sight = (!angled ? MapProjection.FLAT : big ? MapProjection.EXPANDED : MapProjection.CORNER).sight(1, wide);
        long start = System.nanoTime();
        if (c.mapRooms) inside.tick(world, land, x, y, z, angled);
        else inside.reset();
        int indoors = c.mapRooms ? inside.opening(y) : angled ? TerrainCache.indoors(land, x, y, z) : Ground.NONE;
        if (inside.active()) {
            // The surface stays ready for the way out.
            cache.tick(world, land, x, y, z, indoors, TerrainCache.PREWARM_NANOS, TerrainCache.PREWARM_SAMPLES);
            inside.show(cache, sight);
            return;
        }
        cache.tick(world, land, x, y, z, indoors, TerrainCache.BUDGET_NANOS, TerrainCache.MOST_SAMPLES);
        if (c.mapRooms) inside.show(cache, sight);
        // Made here, or the first change would have to.
        if (inside.cache() != null && insideShader == null) insideShader = new Diorama("inside");
        // Once the small map is whole, the big one gets ready in the time that is left, so it opens whole. In Bed Wars it doesn't wait.
        bigToo = !big && (BaseAlert.base != null || cache.isWarm()) && System.nanoTime() - start <= TerrainCache.PREWARM_HEADROOM_NANOS;
        groundIndoors = indoors;
    }

    private void prepareBig() {
        if (!bigToo || world == null || world != Mc.mc().level) return;
        cache(BIG).setDiorama(angled);
        cache(BIG).tick(world, land, groundX, groundY, groundZ, groundIndoors, TerrainCache.PREWARM_NANOS, TerrainCache.PREWARM_SAMPLES);
    }

    private final com.atw.optimalzone.map.MapPosition position = new com.atw.optimalzone.map.MapPosition();
    private boolean hidden, coordinates;

    /** What Lunar says about its minimap now, a server's word included. Four times a second are enough, except while a menu may be changing it. */
    private void lunar(LocalPlayer me) {
        Config c = Config.get();
        if (coordinates && position.at(me.getX(), me.getY(), me.getZ()) && !lines.isEmpty()) lines.set(0, position.toString());
        boolean before = hidden;
        // Servers can hide where a player is. Lunar leaves these out then, and so does ours.
        hidden = Mc.mc().showOnlyReducedInfo();
        if (waypointsAge-- > 0 && Mc.screen() == null && hidden == before) return;
        waypointsAge = 4;
        boolean linked = LunarMap.linked();
        round = linked ? LunarMap.is("mapShape", "CIRCLE") : c.mapRound;
        turns = linked ? LunarMap.flag("rotateWithPlayer", true) : c.mapTurns;
        border = !linked || LunarMap.flag("border", true);
        borderColor = linked ? LunarMap.color("borderColor") : 0;
        compass = linked && !hidden && LunarMap.flag("compass", true);
        compassColor = linked ? LunarMap.color("compassColor") : 0;
        farWaypoints = LunarMap.flag("showDistantWaypoints", true);
        lines.clear();
        coordinates = linked && !hidden && LunarMap.flag("showCoordinates", true);
        if (coordinates) {
            position.at(me.getX(), me.getY(), me.getZ());
            lines.add(position.toString());
        }
        if (linked && LunarMap.flag("showClock", false) && LunarMap.clock() != null) lines.add(LunarMap.clock());
        if (linked && !hidden && LunarMap.flag("showBiome", false)) lines.add(Mc.biome());
        LunarMap.width = MapArt.SMALL;
        LunarMap.height = MapArt.SMALL + (lines.isEmpty() ? 0 : MapArt.below(compass) + LINE * lines.size());
        LunarMap.read(waypoints);
        creatures.clear();
        // Lunar shows them only here, so ours does too.
        if (!linked || !Mc.mc().hasSingleplayerServer() || LunarMap.is("entityMarkerType", "NONE")) return;
        double reach = reach();
        for (Entity e : Mc.mc().level.entitiesForRendering()) {
            if (!(e instanceof Mob) || !e.isAlive() || e.isInvisibleTo(me) || Math.abs(e.getY() - me.getY()) >= 20) continue;
            double dx = e.getX() - me.getX() - panX, dz = e.getZ() - me.getZ() - panZ;
            if (dx * dx + dz * dz <= reach * reach) creatures.add((Mob) e);
        }
    }

    private static final float LINE = 9.5F;

    /** Who is near, for the markers and for the zoom. */
    private void look(LocalPlayer me) {
        marks.clear();
        fireballs.clear();
        double reach = reach();
        boolean count = auto.due();
        int entered = 0, around = 0, mine = BaseAlert.base == null ? -1 : Mc.teamColor(me);
        for (AbstractClientPlayer p : Mc.others()) {
            if (!p.isAlive() || !Outline.real(p)) continue;
            double dx = p.getX() - me.getX() - panX, dz = p.getZ() - me.getZ() - panZ, away = Math.sqrt(dx * dx + dz * dz);
            int team = away <= Math.max(reach, AutoZoom.EXIT) ? Mc.teamColor(p) : -1;
            if (away <= reach) marks.add(new Mark(p, team < 0 ? UNKNOWN : 0xFF000000 | MapArt.bright(team), p.isInvisible()));
            if (!count || away > AutoZoom.EXIT || mine >= 0 && mine == team) continue;
            around++;
            if (away <= AutoZoom.ENTER) entered++;
        }
        if (count) auto.update(entered, around);
        for (Entity e : Mc.mc().level.entitiesForRendering()) {
            if (!(e instanceof AbstractHurtingProjectile) || !e.isAlive()) continue;
            double dx = e.getX() - me.getX() - panX, dz = e.getZ() - me.getZ() - panZ;
            if (dx * dx + dz * dz <= reach * reach) fireballs.add((AbstractHurtingProjectile) e);
        }
    }

    private double reach() {
        return big ? MapArt.markerReach(size(true) * 0.5F - MapArt.PADDING, true) * inside.bigScale(zoom.expandedScale()) : MapArt.markerReach(MapArt.SMALL * 0.5F - MapArt.PADDING, round) * auto.shown();
    }

    /** Real pixels of one map pixel when nobody has chosen a size: what the interface of 1.8.9 would have. */
    public float usualPixels() { return (float) (unit() * Canvas.scale()); }

    /** Map pixels per interface pixel. The map keeps its size on the screen when the interface is set larger than 1.8.9 would have it. */
    private static double unit() {
        double scale = Canvas.scale();
        return Math.min(scale, Math.max(1, Math.ceil(Mc.mc().getWindow().getHeight() / 480.0))) / scale;
    }

    private static float size(boolean big) {
        double unit = unit();
        return big ? MapArt.bigSize((int) (Canvas.width() / unit), (int) (Canvas.height() / unit)) : MapArt.SMALL;
    }

    /** Whether the big map was drawn in this frame, so that the crosshair stays away. */
    public boolean covers;

    /** Under the game's own HUD. The pointer's screen (MapScreen) draws the big map itself. */
    public void draw(Canvas canvas, float partial) {
        this.partial = partial;
        if (Mc.screen() instanceof MapScreen) return;
        draw(canvas, partial, big && !arranging);
    }

    /** Of the frame, which the HUD hears of before a screen on top of it. */
    float partial;

    void draw(Canvas canvas, float partial, boolean big) {
        Config c = Config.get();
        boolean linked = LunarMap.linked(), shows = LunarMap.shows();
        // Wherever Lunar leaves out its HUD, and while its switch is off, the map is not there either. This way nobody has to ask in every frame.
        if (linked ? !shows : !on()) return;
        if (world != Mc.mc().level || Mc.screen() != null && !(Mc.screen() instanceof MapScreen) && !Mc.screen().getClass().getSimpleName().equals("ChatScreen") && !Selftest.running() && !arranging) return;
        TerrainCache surface = caches[big ? BIG : SMALL];
        if (surface == null) return;
        covers = big;
        MapChange change = inside.change();
        change.step(System.nanoTime());
        double unit = big || !linked ? unit() : LunarMap.pixels() / Canvas.scale(), width = Canvas.width() / unit, height = Canvas.height() / unit;
        float size = size(big), radius = size * 0.5F - MapArt.PADDING;
        boolean round = big || this.round;
        float x = (float) width / 2, y = (float) height / 2;
        if (!big && linked) {
            x = LunarMap.left() / LunarMap.pixels() + size / 2;
            y = LunarMap.top() / LunarMap.pixels() + size / 2;
        } else if (!big) {
            if (dragging) drag(c, (float) width, (float) height, size, unit);
            // Lunar keeps its own readouts in the upper left.
            x = c.place().left((float) width, size) + size / 2;
            y = c.place().top((float) height, size, above(unit)) + size / 2;
        }
        double blocks = auto.step(zoom.normalScale(auto.wanted()), System.nanoTime());
        if (big) blocks = inside.bigScale(zoom.expandedScale());
        LocalPlayer me = Mc.mc().player;
        Vec3 at = Mc.at(me, partial);
        if (big && (panX != 0 || panZ != 0)) at = at.add(panX, 0, panZ);
        // North up looks south to north, as someone who faces north would.
        double yaw = Math.toRadians(turns ? Mc.yaw() : 180), sin = Math.sin(yaw), cos = Math.cos(yaw);

        pen.begin(canvas);
        shape.clear();
        canvas.push();
        // Over the crosshair, which sits where the big map has the player's arrow.
        if (big) canvas.above();
        canvas.scale(unit, unit);
        MapArt.back(pen, x, y, radius, round);
        pen.flush();
        float x0 = x, y0 = y;
        MapProjection view = MapProjection.FLAT;
        if (!Diorama.ready()) {
            // Pixel by pixel there is only one of them.
            TerrainCache cache = inside.active() ? inside.cache() : surface;
            if (cache.canDraw()) paint(canvas, cache, x, y, radius, round, at, sin, cos, blocks);
        } else {
            if (c.map3d) view = big ? MapProjection.EXPANDED : MapProjection.CORNER;
            for (int layer = 0; layer < (change.running() ? 2 : 1); layer++) {
                boolean room = change.roomBelow() == (layer == 0);
                TerrainCache cache = room ? inside.cache() : surface;
                if (cache == null || !cache.canDraw()) continue;
                ground.clear();
                if (change.running()) {
                    MapProjection seen = view;
                    Vec3 here = at;
                    double wide = blocks;
                    change.ground(layer == 1, radius, round, (mapX, mapY, alpha) -> corner(cache, seen, x0, y0, mapX, mapY, here, sin, cos, wide, alpha));
                    if (ground.empty()) continue;
                } else place(cache, view, x, y, radius, round, at, sin, cos, blocks);
                (room ? insideShader : shaders[big ? BIG : SMALL]).draw(canvas, ground, cache, view, at.x, at.y, at.z, partial, sin, cos);
            }
        }
        float scale = (float) (view.scale / blocks);
        if (big) {
            bigView = view;
            bigSin = sin;
            bigCos = cos;
            bigPixels = scale;
            bigUnit = unit;
        }
        if (big && BaseAlert.base != null) {
            double dx = BaseAlert.base.x - at.x, dz = BaseAlert.base.z - at.z;
            float zoneX = x + (float) (-dx * cos - dz * sin) * scale, zoneY = y + (float) view.screenY(dx * sin - dz * cos, BaseAlert.base.y - at.y) * scale;
            MapArt.zone(pen, x, y, radius, zoneX, zoneY, (float) BaseAlert.OUTER * scale, (float) view.depth, MapArt.OUTER_ZONE);
            MapArt.zone(pen, x, y, radius, zoneX, zoneY, (float) BaseAlert.INNER * scale, (float) view.depth, MapArt.INNER_ZONE);
        }
        if (border) MapArt.frame(pen, x, y, radius, round, borderColor);
        for (Mob creature : creatures) {
            if (!creature.isAlive()) continue;
            Vec3 there = Mc.at(creature, partial);
            double dx = there.x - at.x, dz = there.z - at.z;
            float mapX = (float) (-dx * cos - dz * sin) * scale, mapY = (float) view.screenY(dx * sin - dz * cos, there.y - at.y) * scale;
            if (round ? mapX * mapX + mapY * mapY < (radius - 3) * (radius - 3) : Math.max(Math.abs(mapX), Math.abs(mapY)) < radius - 3) MapArt.creature(pen, x + mapX, y + mapY, creature instanceof Enemy);
        }
        for (MapMark mark : waypoints) MapArt.waypoint(pen, mark, x, y, radius, round, view, mark.x - at.x, mark.y - at.y, mark.z - at.z, sin, cos, scale, farWaypoints);
        if (compass) MapArt.compass(pen, x, y, radius + 1, round, sin, cos, view.depth, compassColor == 0 ? 0xFFFFFFFF : 0xFF000000 | compassColor);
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
        double turn = Math.toRadians(Mc.yaw()) - yaw;
        if (big && (panX != 0 || panZ != 0)) {
            float mapX = (float) (panX * cos + panZ * sin) * scale, mapY = (float) view.screenY(-panX * sin + panZ * cos, 0) * scale, fit = Math.min(1, (radius - 11) / (float) Math.sqrt(mapX * mapX + mapY * mapY));
            MapArt.self(pen, x + mapX * fit, y + mapY * fit, turn);
        } else MapArt.self(pen, x, y, turn);
        if (arranging && !linked) outline(x - size / 2, y - size / 2, size, dragging || over(Mc.pointerX(), Mc.pointerY()));
        pen.flush();
        if (!big && linked) canvas.together(() -> {
            for (int i = 0; i < lines.size(); i++) words(canvas, lines.get(i), x0, y0 + size / 2 + MapArt.below(compass) + LINE * i, size);
        });
        canvas.pop();
    }

    private static void words(Canvas canvas, String text, float middle, float top, float room) {
        float width = Canvas.keptWidth(text, 0xFFFFFFFF, true), scale = Math.min(1, room / Math.max(1, width));
        canvas.push();
        canvas.translate(middle - width * scale / 2, top);
        canvas.scale(scale, scale);
        canvas.kept(text, 0, 0, 0xFFFFFFFF, true);
        canvas.pop();
    }

    // ---- For the pointer on the big map. x and y are interface pixels from the middle of the screen.

    private MapProjection bigView = MapProjection.FLAT;
    private double bigSin, bigCos = -1, bigPixels = 1, bigUnit = 1;

    boolean onBig(double x, double y) {
        double radius = (size(true) / 2 - MapArt.PADDING) * bigUnit;
        return x * x + y * y < radius * radius;
    }

    /** The blocks from the map's middle to the place under the pointer. up is how much higher that is than the player's feet. */
    double[] under(double x, double y, double up) {
        double across = x / bigUnit / bigPixels, ground = (y / bigUnit / bigPixels + bigView.lift * up) / bigView.depth;
        return new double[] {-across * bigCos + ground * bigSin, -across * bigSin - ground * bigCos};
    }

    MapMark waypointUnder(double x, double y) {
        float atX = (float) ((Canvas.width() / 2.0 + x) / bigUnit), atY = (float) ((Canvas.height() / 2.0 + y) / bigUnit);
        for (int i = waypoints.size() - 1; i >= 0; i--) if (waypoints.get(i).under(atX, atY)) return waypoints.get(i);
        return null;
    }

    /** In interface pixels. */
    double bigBottom() { return Canvas.height() / 2.0 + size(true) / 2 * bigUnit; }

    /** Inside a cave or a house the map ends where the player could walk. */
    boolean indoors() { return inside.active(); }

    public MapChange change() { return inside.change(); }

    void forgetWaypoints() { waypointsAge = 0; }

    /** Opens the pointer on the big map. */
    public void point() {
        if (big && on() && world == Mc.mc().level) Mc.open(new MapScreen(this));
    }

    // ---- Moving it where Lunar's minimap is not the one we know, while Lunar's HUD editor is open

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
        if (!down || LunarMap.linked() || !arranging || !on() || world == null) return false;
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
        float half = MapArt.HEAD / 2;
        //#if MC < 12105
        int place = pen.heads == null ? -1 : com.atw.modern.game.Heads.place(Mc.skin(mark.player));
        if (place >= 0) {
            float top = com.atw.modern.game.Heads.v(place, false), bottom = com.atw.modern.game.Heads.v(place, true);
            for (int i = 0; i < 2; i++) shape.picture(x - half, y - half, x + half, y + half, com.atw.modern.game.Heads.u(place, i == 1, false), top, com.atw.modern.game.Heads.u(place, i == 1, true), bottom, -1);
            MapArt.heightArrow(pen, x, y, above, color);
            return;
        }
        //#endif
        pen.flush();
        for (int u = 8; u <= 40; u += 32) shape.picture(x - half, y - half, x + half, y + half, u / 64F, 8 / 64F, (u + 8) / 64F, 16 / 64F, -1);
        canvas.draw(shape, Mc.skin(mark.player));
        shape.clear();
        MapArt.heightArrow(pen, x, y, above, color);
    }

    /** The map's outline on the screen with the places on the ring below its corners. */
    private void place(TerrainCache cache, MapProjection view, float x, float y, float radius, boolean round, Vec3 at, double sin, double cos, double blocks) {
        ground.clear();
        if (!round) {
            for (int i = 0; i < 4; i++) corner(cache, view, x, y, i < 2 ? -radius : radius, i == 0 || i == 3 ? -radius : radius, at, sin, cos, blocks, 1);
            return;
        }
        for (int i = MinimapCircle.SEGMENTS; i > 0; i -= 2) {
            corner(cache, view, x, y, 0, 0, at, sin, cos, blocks, 1);
            for (int j = i; j >= i - 2; j--) corner(cache, view, x, y, MinimapCircle.x(j) * radius, MinimapCircle.y(j) * radius, at, sin, cos, blocks, 1);
        }
    }

    private void corner(TerrainCache cache, MapProjection view, float x, float y, float mapX, float mapY, Vec3 at, double sin, double cos, double blocks, float alpha) {
        ground.corner(x + mapX, y + mapY, cache.textureX(view, mapX, mapY, at.x, sin, cos, blocks), cache.textureY(view, mapX, mapY, at.z, sin, cos, blocks), Math.round(alpha * 255) << 24 | 0xFFFFFF);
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
