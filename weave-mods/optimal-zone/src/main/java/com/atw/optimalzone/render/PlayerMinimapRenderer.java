package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.OverlayConfig;
import com.atw.optimalzone.OverlayPlayerClassifier;
import com.atw.optimalzone.lunar.LunarMap;
import com.atw.optimalzone.map.AutoZoom;
import com.atw.optimalzone.map.MapArt;
import com.atw.optimalzone.map.MapMark;
import com.atw.optimalzone.map.MapPen;
import com.atw.optimalzone.map.MapPosition;
import com.atw.optimalzone.map.MapProjection;
import com.atw.optimalzone.map.MapZoom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.EntityAnimal;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFireball;
import net.minecraft.util.ResourceLocation;
import net.weavemc.api.event.RenderGameOverlayEvent;
import net.weavemc.api.event.KeyboardEvent;
import net.weavemc.api.event.TickEvent;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class PlayerMinimapRenderer {
    private static final double VOIDING_PLAYER_Y_THRESHOLD = 0.0D;
    private static final OverlayColorResolver.Color VOID_COLOR = OverlayColorResolver.voidingPlayer();
    private static final int PLAYER_FILTER_OK = 0;
    private static final int PLAYER_FILTER_NULL = 1;
    private static final int PLAYER_FILTER_SELF = 2;
    private static final int PLAYER_FILTER_DEAD = 3;
    private static final int PLAYER_FILTER_NOT_ALIVE = 4;
    private static final int PLAYER_FILTER_NPC = 5;
    private static final int HUD_STATE_MASK = GL11.GL_ENABLE_BIT
            | GL11.GL_COLOR_BUFFER_BIT
            | GL11.GL_DEPTH_BUFFER_BIT
            | GL11.GL_TEXTURE_BIT
            | GL11.GL_CURRENT_BIT | GL11.GL_TRANSFORM_BIT | GL11.GL_VIEWPORT_BIT;

    private final OptimalZoneMod mod;
    private final BedwarsBaseAlertManager bedwarsBaseAlerts;
    private final HeadAtlas atlas = new HeadAtlas();
    private boolean batchingHeads;
    private final MinimapTerrainManager terrainManager = new MinimapTerrainManager();
    private final ProfileUuidSet previousLoadedPlayerIds = new ProfileUuidSet();
    private final ProfileUuidSet currentLoadedPlayerIds = new ProfileUuidSet();
    private final ProfileUuidSet previousMarkerPlayerIds = new ProfileUuidSet();
    private final ProfileUuidSet currentMarkerPlayerIds = new ProfileUuidSet();
    private MarkerSnapshot[] markerSnapshots = new MarkerSnapshot[16];
    private FireballSnapshot[] fireballSnapshots = new FireballSnapshot[8];
    /** What the settings page said last, so that the keys' choices last until it says something else. */
    private int chosenSmall = 0, chosenBig = 4;
    /** Lunar's waypoints of this world, read a few times a second, and the animals and monsters of the player's own one. */
    private final List<MapMark> waypoints = new ArrayList<>();
    private final List<EntityLiving> creatures = new ArrayList<>();
    private int waypointsAge;
    /** Lunar's settings for the frames until the next tick. */
    private boolean round, turns = true, border = true, compass, coordinates, farWaypoints;
    private int borderColor, compassColor;
    private float widgetHeight;
    /** How far the big map was dragged away from the player, while the pointer is free. */
    double panX, panZ;
    boolean pointing;
    private int markerSnapshotCount;
    private int fireballSnapshotCount;
    private Object tickWorld;
    private ScaledResolution expandedResolution;
    private int displayWidth;
    private int displayHeight;
    private int guiScale;
    private boolean unicode;
    private final AutoZoom autoZoom = new AutoZoom();
    private final GlPen pen = new GlPen();
    private boolean expandedMapOpen;
    private final MapZoom zoom = new MapZoom();
    private long lastProfileRenderStartNanos;
    private long profileFrameIntervalTotalNanos;
    private long profileFrameIntervalMaxNanos;
    private long profileRenderTotalNanos;
    private long profileRenderMaxNanos;
    private long profileTerrainDrawTotalNanos;
    private long profileTerrainDrawMaxNanos;
    private long profileMarkerTotalNanos;
    private long profileMarkerMaxNanos;
    private long profileTickTotalNanos;
    private long profileTickMaxNanos;
    private long profileAdaptiveZoomTotalNanos;
    private long profileAdaptiveZoomMaxNanos;
    private long profileTerrainTickCallTotalNanos;
    private long profileTerrainTickCallMaxNanos;
    private long profilePlayersScanned;
    private long profilePlayersEligible;
    private long profileMarkersDrawn;
    private long profileSkinHeads;
    private long profileFallbackHeads;
    private long profileLoadedPlayerSamples;
    private long profileLoadedPlayersTotal;
    private long profileLoadedPlayersMax;
    private long profileLoadedPlayerAppears;
    private long profileLoadedPlayerLeaves;
    private long profileLoadedPlayerNullUuids;
    private long profileMarkerRangeEntries;
    private long profileMarkerRangeExits;
    private long profilePlayersFilteredSelf;
    private long profilePlayersFilteredDead;
    private long profilePlayersFilteredNotAlive;
    private long profilePlayersFilteredNpc;
    private long profilePlayersOutOfRange;
    private long profileInvisibleMarkers;
    private long profileFireballEntitiesScanned;
    private long profileFireballsEligible;
    private long profileFireballsOutOfRange;
    private long profileFireballMarkersDrawn;
    private long profileGcCountBaseline;
    private long profileGcTimeBaseline;
    private long profileUsedMemoryBaseline;
    private long profileTotalMemoryBaseline;
    private int profileFrameIntervalCount;
    private int profileRenderFrameCount;
    private int profileTickCount;
    private long currentTerrainDrawNanos;
    private long currentMarkerNanos;
    private int currentPlayersScanned;
    private int currentPlayersEligible;
    private int currentMarkersDrawn;
    private int currentSkinHeads;
    private int currentFallbackHeads;
    private int currentPlayersFilteredSelf;
    private int currentPlayersFilteredDead;
    private int currentPlayersFilteredNotAlive;
    private int currentPlayersFilteredNpc;
    private int currentPlayersOutOfRange;
    private int currentInvisibleMarkers;
    private int currentFireballEntitiesScanned;
    private int currentFireballsEligible;
    private int currentFireballsOutOfRange;
    private int currentFireballMarkersDrawn;

    public PlayerMinimapRenderer(OptimalZoneMod mod, BedwarsBaseAlertManager bedwarsBaseAlerts) {
        this.mod = mod;
        this.bedwarsBaseAlerts = bedwarsBaseAlerts;
    }

    public boolean isExpandedMapOpen() {
        return expandedMapOpen;
    }

    public void toggleExpandedMap() {
        expandedMapOpen = !expandedMapOpen;
        panX = panZ = 0;
    }

    public void setZooms(int small, int big) {
        if (small != chosenSmall) zoom.setLevel(false, chosenSmall = small);
        if (big != chosenBig) zoom.setLevel(true, chosenBig = big);
    }

    /** Whether animals and monsters are shown where Lunar's minimap shows them: in the player's own worlds. */
    public boolean creatures() {
        return LunarMap.get("entityMarkerType") instanceof Enum<?> kind && !kind.name().equals("NONE");
    }

    public boolean toggleTerrain() {
        return terrainManager.toggleTerrain();
    }

    public boolean isTerrainEnabled() {
        return terrainManager.isTerrainEnabled();
    }

    public String mapStyle() {
        return terrainManager.mapStyle();
    }

    public void setDiorama(boolean enabled) {
        terrainManager.setDiorama(enabled);
    }

    public void setRooms(boolean enabled) {
        terrainManager.setRooms(enabled);
    }

    public String performanceSummary() {
        return terrainManager.performanceSummary();
    }

    public String[] performanceSummaryLines() {
        return new String[]{renderPerformanceSummary(), playerPerformanceSummary(), projectilePerformanceSummary(), jvmPerformanceSummary(), terrainManager.performanceSummary()};
    }

    public void resetPerformance() {
        lastProfileRenderStartNanos = 0L;
        profileFrameIntervalTotalNanos = 0L;
        profileFrameIntervalMaxNanos = 0L;
        profileRenderTotalNanos = 0L;
        profileRenderMaxNanos = 0L;
        profileTerrainDrawTotalNanos = 0L;
        profileTerrainDrawMaxNanos = 0L;
        profileMarkerTotalNanos = 0L;
        profileMarkerMaxNanos = 0L;
        profileTickTotalNanos = 0L;
        profileTickMaxNanos = 0L;
        profileAdaptiveZoomTotalNanos = 0L;
        profileAdaptiveZoomMaxNanos = 0L;
        profileTerrainTickCallTotalNanos = 0L;
        profileTerrainTickCallMaxNanos = 0L;
        profilePlayersScanned = 0L;
        profilePlayersEligible = 0L;
        profileMarkersDrawn = 0L;
        profileSkinHeads = 0L;
        profileFallbackHeads = 0L;
        profileLoadedPlayerSamples = 0L;
        profileLoadedPlayersTotal = 0L;
        profileLoadedPlayersMax = 0L;
        profileLoadedPlayerAppears = 0L;
        profileLoadedPlayerLeaves = 0L;
        profileLoadedPlayerNullUuids = 0L;
        profileMarkerRangeEntries = 0L;
        profileMarkerRangeExits = 0L;
        profilePlayersFilteredSelf = 0L;
        profilePlayersFilteredDead = 0L;
        profilePlayersFilteredNotAlive = 0L;
        profilePlayersFilteredNpc = 0L;
        profilePlayersOutOfRange = 0L;
        profileInvisibleMarkers = 0L;
        profileFireballEntitiesScanned = 0L;
        profileFireballsEligible = 0L;
        profileFireballsOutOfRange = 0L;
        profileFireballMarkersDrawn = 0L;
        profileFrameIntervalCount = 0;
        profileRenderFrameCount = 0;
        profileTickCount = 0;
        profileGcCountBaseline = totalGarbageCollectionCount();
        profileGcTimeBaseline = totalGarbageCollectionMillis();
        profileUsedMemoryBaseline = usedMemoryBytes();
        profileTotalMemoryBaseline = Runtime.getRuntime().totalMemory();
        resetCurrentRenderProfile();
        seedPlayerTracking();
        terrainManager.resetPerformance();
    }

    public void onKey(KeyboardEvent event) {
        if (!event.getKeyState() || Keyboard.isRepeatEvent()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.currentScreen != null || !mc.inGameHasFocus
                || mc.thePlayer == null || mc.theWorld == null) return;
        int key = event.getKeyCode();
        OverlayConfig keys = mod.config();
        if (key == Keyboard.KEY_NONE) return;
        if (key == keys.bigMapKey) mod.toggleBigMap();
        else if (key == keys.zoomInKey || key == Keyboard.KEY_ADD && keys.zoomInKey == Keyboard.KEY_EQUALS) mod.zoomMap("in");
        else if (key == keys.zoomOutKey || key == Keyboard.KEY_SUBTRACT && keys.zoomOutKey == Keyboard.KEY_MINUS) mod.zoomMap("out");
        else if (key == keys.zoomResetKey) mod.zoomMap("auto");
        else if (key == keys.pointerKey) pointing = expandedMapOpen && mod.shouldRenderMinimap(); // On the next tick, or the same press would reach the screen and close it.
    }

    public String zoom(String action) {
        return zoom.change(action, expandedMapOpen, autoZoom.wanted());
    }

    /** Counted from close to far. On the small map 0 is automatic. */
    public int zoomLevel(boolean big) {
        return zoom.level(big);
    }

    public void setZoomLevel(boolean big, int level) {
        zoom.setLevel(big, level);
    }

    /** Off: in the tick itself. Can change while the game runs. */
    static boolean groundLater = Boolean.parseBoolean(System.getProperty("atwoverlay.groundLater", "false"));
    private double groundX, groundY, groundZ;
    private int groundWaits;
    private long groundNanos;

    /**
     * The map's look at the ground for the last tick, once. A tick's own frame has the most to do, so this happens in the next one, right before the map is drawn. Where that
     * frame does not come before the next tick, or shows no map, the next tick does it first.
     */
    private void lookAtGround() {
        if (groundWaits == 0) return;
        groundWaits = 0;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.theWorld != tickWorld) return;
        long start = System.nanoTime();
        terrainManager.tick(mc.theWorld, groundX, groundY, groundZ, expandedMapOpen, !expandedMapOpen && bedwarsBaseAlerts.hasBase());
        groundNanos = System.nanoTime() - start;
    }

    public void onTick(TickEvent.Post event) {
        OverlayColorResolver.beginTick();
        long tickStartNanos = System.nanoTime();
        Minecraft mc = Minecraft.getMinecraft();
        lookAtGround();

        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            if (tickWorld != null) {
                terrainManager.reset();
            }
            tickWorld = null;
            waypoints.clear();
            creatures.clear();
            autoZoom.reset();
            clearPlayerTracking();
            return;
        }

        if (tickWorld != mc.theWorld) {
            tickWorld = mc.theWorld;
            waypointsAge = 0;
            waypoints.clear();
            creatures.clear();
            panX = panZ = 0;
            atlas.worldChanged(mc.getResourceManager());
            terrainManager.reset();
            autoZoom.reset();
            seedPlayerTracking(mc);
        }

        recordLoadedPlayerSnapshot(mc);
        if (mc.currentScreen == null) {
            // Also when Lunar's window for a waypoint, opened from there, is done.
            if (pointing && expandedMapOpen) mc.displayGuiScreen(new MapScreen(this, mod.config()));
            else panX = panZ = 0;
            pointing = false;
        }
        if (mod.shouldRenderMinimap()) {
            long adaptiveStartNanos = System.nanoTime();
            updateAdaptiveZoom(mc);
            long adaptiveEndNanos = System.nanoTime();
            updateMarkerSnapshots(mc);
            readLunar(mc);
            groundX = mc.thePlayer.posX + panX;
            groundY = mc.thePlayer.posY;
            groundZ = mc.thePlayer.posZ + panZ;
            groundWaits = 2;
            if (!groundLater) lookAtGround();
            recordTickProfile(System.nanoTime() - tickStartNanos + groundNanos, adaptiveEndNanos - adaptiveStartNanos, groundNanos);
            groundNanos = 0;
        } else {
            groundWaits = 0;
            markerSnapshotCount = 0;
            fireballSnapshotCount = 0;
            waypointsAge = 0;
            previousMarkerPlayerIds.clear();
            currentMarkerPlayerIds.clear();
        }
    }

    /** What Lunar says about its minimap now, a server's word included. Four times a second are enough, except while a menu may be changing it. */
    private void readLunar(Minecraft mc) {
        if (!LunarMap.linked()) return;
        if (coordinates) readPosition(mc);
        if (waypointsAge-- > 0 && mc.currentScreen == null) return;
        waypointsAge = 4;
        round = LunarMap.round();
        turns = LunarMap.flag("rotateWithPlayer", true);
        border = LunarMap.flag("border", true);
        borderColor = LunarMap.color("borderColor");
        compass = LunarMap.flag("compass", true);
        compassColor = LunarMap.color("compassColor");
        coordinates = LunarMap.flag("showCoordinates", true);
        farWaypoints = LunarMap.flag("showDistantWaypoints", true);
        LunarMap.read(waypoints);
        creatures.clear();
        // Lunar shows them only here, so ours does too.
        if (mc.getCurrentServerData() != null || !creatures()) return;
        double reach = currentMarkerRadiusSquared(mc);
        for (Entity each : mc.theWorld.loadedEntityList) {
            if (!(each instanceof EntityLiving living) || each.isDead || each.isInvisibleToPlayer(mc.thePlayer) || Math.abs(each.posY - mc.thePlayer.posY) >= 20) continue;
            double dx = each.posX - mc.thePlayer.posX - panX, dz = each.posZ - mc.thePlayer.posZ - panZ;
            if (dx * dx + dz * dz <= reach) creatures.add(living);
        }
    }

    /** Where Lunar's minimap is not the one we know, the map has its old place in the corner. */
    public void render(RenderGameOverlayEvent.Post event) {
        if (LunarMap.linked()) return;
        ScaledResolution size = expandedResolution(Minecraft.getMinecraft());
        show(mod.config().place.left(size.getScaledWidth(), MapArt.SMALL), mod.config().place.top(size.getScaledHeight(), MapArt.SMALL, MapArt.MARGIN), event.getPartialTicks(), expandedMapOpen, false);
    }

    /** As the content of Lunar's minimap mod, at the place and in the size Lunar has set up. preview is the HUD editor. */
    public void paint(float left, float top, boolean preview) {
        float height = MapArt.SMALL + (coordinates ? MapArt.below(compass) + TEXT_HEIGHT : 0);
        if (height != widgetHeight) LunarMap.size(MapArt.SMALL, widgetHeight = height);
        Minecraft mc = Minecraft.getMinecraft();
        // Menus leave no room for it, and the pointer's own screen draws the big map itself.
        if (!preview && mc.currentScreen != null && !(mc.currentScreen instanceof GuiChat)) return;
        if (show(left, top, 0, expandedMapOpen && !preview, false) || !preview) return;
        // The editor over the main menu: an empty map to move.
        GL11.glPushAttrib(HUD_STATE_MASK);
        try {
            setupHudState();
            float half = MapArt.SMALL / 2F, radius = half - MapArt.PADDING;
            MapArt.back(pen, left + half, top + half, radius, LunarMap.round());
            MapArt.frame(pen, left + half, top + half, radius, LunarMap.round());
            pen.flush();
        } finally { GL11.glPopAttrib(); }
    }

    /** For the screen with the pointer. */
    void drawBig(float partialTicks) { show(0, 0, partialTicks, true, true); }

    /** Draws one of the two maps. False when there is nothing to draw yet. */
    private boolean show(float left, float top, float eventPartialTicks, boolean big, boolean pointer) {
        long renderStartNanos = System.nanoTime();
        recordFrameInterval(renderStartNanos);
        Minecraft mc = Minecraft.getMinecraft();
        // A world may change before its first snapshot tick. Never draw the previous world's map.
        if (!mod.shouldRenderMinimap() || mc.theWorld != tickWorld) return false;
        if (groundWaits > 0 && --groundWaits == 0) {
            groundWaits = 1;
            lookAtGround();
        }
        float partialTicks = framePartialTicks(mc, eventPartialTicks);
        float yaw = turns ? cameraYaw(mc, partialTicks) : 180;
        resetCurrentRenderProfile();

        terrainManager.gpuTimer.begin();
        GL11.glPushAttrib(HUD_STATE_MASK);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            if (big) {
                // In the middle of the screen, whatever Lunar's place and size for the small one.
                ScaledResolution size = expandedResolution(mc);
                GL11.glMatrixMode(GL11.GL_PROJECTION);
                GL11.glLoadIdentity();
                GL11.glOrtho(0, size.getScaledWidth_double(), size.getScaledHeight_double(), 0, -1, 1);
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
                GL11.glLoadIdentity();
                float side = bigSize(mc);
                left = (size.getScaledWidth() - side) * 0.5F;
                top = (size.getScaledHeight() - side) * 0.5F;
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
            setupHudState();
            drawMinimap(mc, partialTicks, yaw, autoZoom.step(zoom.normalScale(autoZoom.wanted()), renderStartNanos), left, top, big);
            if (!big && coordinates && words != 0 && !wordsPlain && LunarMap.linked()) {
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, wordsTexture);
                GL11.glTranslatef(left + (MapArt.SMALL - wordsWidth * wordsScale) / 2, top + MapArt.SMALL + MapArt.below(compass), 0);
                GL11.glScalef(wordsScale, wordsScale, 1);
                GL11.glCallList(words);
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
            terrainManager.gpuTimer.end();
        }
        if (!big && coordinates && wordsPlain && LunarMap.linked()) plainWords(mc, left, top);
        long renderNanos = System.nanoTime() - renderStartNanos;
        terrainManager.recordHudRender(renderNanos);
        recordRenderProfile(renderNanos);
        return true;
    }

    private static final float TEXT_HEIGHT = 9;

    private int words, wordsWidth, wordsTexture;
    private float wordsScale;
    private boolean wordsPlain;
    private final MapPosition position = new MapPosition();

    /**
     * The coordinates in Minecraft's letters. Its font draws them one at a time, so ours takes the same pictures and records all of them
     * whenever the text changes. Digits lie in a fixed grid of 16 by 16 there, in every resource pack.
     */
    private void readPosition(Minecraft mc) {
        FontRenderer font = mc.fontRendererObj;
        if (!position.at(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ) && words != 0 && wordsPlain == font.getUnicodeFlag()) return;
        // The other letters, which some languages need, are in many pictures. Then Minecraft draws the text.
        wordsPlain = font.getUnicodeFlag();
        String text = position.toString();
        wordsWidth = Math.max(1, font.getStringWidth(text));
        wordsScale = Math.min(1, MapArt.SMALL / (float) wordsWidth);
        if (words == 0) words = GL11.glGenLists(1);
        if (wordsPlain) return;
        // One letter far outside the screen tells which picture the font uses.
        font.drawString("0", -100000, 0, 0xFFFFFFFF);
        wordsTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glNewList(words, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_QUADS);
        for (int shadow = 1; shadow >= 0; shadow--) {
            byte light = (byte) (shadow == 1 ? 0x3F : 0xFF);
            GL11.glColor4ub(light, light, light, (byte) 0xFF);
            float x = shadow, y = shadow;
            for (int i = 0; i < text.length(); i++) {
                char letter = text.charAt(i);
                if (letter != ' ') {
                    float u = letter % 16 / 16F, v = letter / 16 / 16F, size = 7.99F, part = size / 128;
                    GL11.glTexCoord2f(u, v + part);
                    GL11.glVertex2f(x, y + size);
                    GL11.glTexCoord2f(u + part, v + part);
                    GL11.glVertex2f(x + size, y + size);
                    GL11.glTexCoord2f(u + part, v);
                    GL11.glVertex2f(x + size, y);
                    GL11.glTexCoord2f(u, v);
                    GL11.glVertex2f(x, y);
                }
                x += font.getCharWidth(letter);
            }
        }
        GL11.glEnd();
        GL11.glEndList();
    }

    /** Minecraft's own way, through its own state so that it knows what is bound. */
    private void plainWords(Minecraft mc, float left, float top) {
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.pushMatrix();
        GlStateManager.translate(left + (MapArt.SMALL - wordsWidth * wordsScale) / 2, top + MapArt.SMALL + MapArt.below(compass), 0);
        GlStateManager.scale(wordsScale, wordsScale, 1);
        mc.fontRendererObj.drawStringWithShadow(position.toString(), 0, 0, 0xFFFFFFFF);
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
    }

    private float bigSize(Minecraft mc) {
        ScaledResolution size = expandedResolution(mc);
        return MapArt.bigSize(size.getScaledWidth(), size.getScaledHeight());
    }

    // ---- For the pointer on the big map. x and y are interface pixels from the middle of the screen.

    private MapProjection bigView = MapProjection.FLAT;
    private double bigSin, bigCos = -1, bigPixels = 1;

    boolean onBig(float x, float y) {
        float radius = bigSize(Minecraft.getMinecraft()) / 2 - MapArt.PADDING;
        return x * x + y * y < radius * radius;
    }

    /** The blocks from the map's middle to the place under the pointer. up is how much higher that is than the player's feet. */
    double[] under(float x, float y, double up) {
        double across = x / bigPixels, ground = (y / bigPixels + bigView.lift * up) / bigView.depth;
        return new double[] {-across * bigCos + ground * bigSin, -across * bigSin - ground * bigCos};
    }

    MapMark waypointUnder(float x, float y) {
        ScaledResolution size = expandedResolution(Minecraft.getMinecraft());
        for (int i = waypoints.size() - 1; i >= 0; i--) if (waypoints.get(i).under(size.getScaledWidth() / 2F + x, size.getScaledHeight() / 2F + y)) return waypoints.get(i);
        return null;
    }

    /** Inside a cave or a house the map ends where the player could walk. */
    boolean indoors() { return terrainManager.indoors(); }

    void forgetWaypoints() { waypointsAge = 0; }

    private void drawMinimap(Minecraft mc, float partialTicks, float yaw, double normalBlocksPerPixel, float left, float top, boolean expanded) {
        float mapSize = expanded ? bigSize(mc) : MapArt.SMALL;
        boolean round = expanded || this.round;
        float centerX = left + mapSize * 0.5F;
        float centerY = top + mapSize * 0.5F;
        float mapRadius = mapSize * 0.5F - MapArt.PADDING;
        double blocksPerPixel = expanded ? terrainManager.bigScale(zoom.expandedScale()) : normalBlocksPerPixel;

        EntityPlayerSP localPlayer = mc.thePlayer;
        double localX = OptimalZoneMod.interpolate(localPlayer.lastTickPosX, localPlayer.posX, partialTicks);
        double localY = OptimalZoneMod.interpolate(localPlayer.lastTickPosY, localPlayer.posY, partialTicks);
        double localZ = OptimalZoneMod.interpolate(localPlayer.lastTickPosZ, localPlayer.posZ, partialTicks);
        double feet = localY;
        if (expanded) {
            localX += panX;
            localZ += panZ;
        }
        double yawRadians = Math.toRadians(yaw);
        double yawSin = Math.sin(yawRadians);
        double yawCos = Math.cos(yawRadians);

        MapArt.back(pen, centerX, centerY, mapRadius, round);
        pen.flush();
        long terrainDrawStartNanos = System.nanoTime();
        MapProjection view = terrainManager.draw(
                expanded,
                round,
                centerX,
                centerY,
                mapRadius,
                localX,
                localY,
                localZ,
                partialTicks,
                yawSin,
                yawCos,
                blocksPerPixel
        );
        currentTerrainDrawNanos += System.nanoTime() - terrainDrawStartNanos;
        float pixelsPerBlock = (float) (view.scale / blocksPerPixel);
        if (expanded) {
            bigView = view;
            bigSin = yawSin;
            bigCos = yawCos;
            bigPixels = pixelsPerBlock;
            drawBaseZones(centerX, centerY, mapRadius, localX, localY, localZ, yawSin, yawCos, pixelsPerBlock, view);
        }
        if (border) MapArt.frame(pen, centerX, centerY, mapRadius, round, borderColor);
        for (EntityLiving creature : creatures) {
            if (creature.isDead) continue;
            double deltaX = OptimalZoneMod.interpolate(creature.lastTickPosX, creature.posX, partialTicks) - localX;
            double deltaZ = OptimalZoneMod.interpolate(creature.lastTickPosZ, creature.posZ, partialTicks) - localZ;
            float mapX = (float) ((-deltaX * yawCos - deltaZ * yawSin) * pixelsPerBlock);
            float mapY = (float) (view.screenY(deltaX * yawSin - deltaZ * yawCos, creature.posY - localY) * pixelsPerBlock);
            if (round ? mapX * mapX + mapY * mapY < (mapRadius - 3) * (mapRadius - 3) : Math.max(Math.abs(mapX), Math.abs(mapY)) < mapRadius - 3)
                MapArt.creature(pen, centerX + mapX, centerY + mapY, creature instanceof IMob);
        }
        for (int i = 0; i < waypoints.size(); i++) {
            MapMark mark = waypoints.get(i);
            MapArt.waypoint(pen, mark, centerX, centerY, mapRadius, round, view, mark.x - localX, mark.y - feet, mark.z - localZ, yawSin, yawCos, pixelsPerBlock, farWaypoints);
        }
        if (compass) MapArt.compass(pen, centerX, centerY, mapRadius + 1, round, yawSin, yawCos, view.depth, compassColor == 0 ? 0xFFFFFFFF : 0xFF000000 | compassColor);
        pen.flush();

        long markerStartNanos = System.nanoTime();
        batchingHeads = atlas.prepare(markerSnapshotCount);
        for (int i = 0; batchingHeads && i < markerSnapshotCount; i++) {
            batchingHeads = atlas.ensure(i, markerSnapshots[i].skinTextureId);
        }
        if (batchingHeads) {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBegin(GL11.GL_QUADS);
            HeadAtlas.solid();
            pen.open = true;
        }
        try {
            for (int index = 0; index < markerSnapshotCount; index++) {
                MarkerSnapshot marker = markerSnapshots[index];
                double playerX = OptimalZoneMod.interpolate(marker.lastX, marker.x, partialTicks);
                double playerY = OptimalZoneMod.interpolate(marker.lastY, marker.y, partialTicks);
                double playerZ = OptimalZoneMod.interpolate(marker.lastZ, marker.z, partialTicks);
                double deltaX = playerX - localX;
                double deltaZ = playerZ - localZ;
                float mapX = (float) ((-deltaX * yawCos - deltaZ * yawSin) * pixelsPerBlock);
                float mapY = (float) (view.screenY(deltaX * yawSin - deltaZ * yawCos, playerY - localY) * pixelsPerBlock);
                float fit = view.markerFit(mapX, mapY, mapRadius, round);
                currentMarkersDrawn++;
                drawPlayerHead(index, marker, centerX + mapX * fit, centerY + mapY * fit, playerY - localY, playerY < VOIDING_PLAYER_Y_THRESHOLD);
            }
        } finally {
            pen.flush();
            if (batchingHeads) {
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                batchingHeads = false;
            }
        }
        for (int index = 0; index < fireballSnapshotCount; index++) {
            FireballSnapshot fireball = fireballSnapshots[index];
            double fireballX = OptimalZoneMod.interpolate(fireball.lastX, fireball.x, partialTicks);
            double fireballY = OptimalZoneMod.interpolate(fireball.lastY, fireball.y, partialTicks);
            double fireballZ = OptimalZoneMod.interpolate(fireball.lastZ, fireball.z, partialTicks);
            double deltaX = fireballX - localX;
            double deltaZ = fireballZ - localZ;
            float mapX = (float) ((-deltaX * yawCos - deltaZ * yawSin) * pixelsPerBlock);
            double height = fireballY - localY;
            double ground = deltaX * yawSin - deltaZ * yawCos;
            float mapY = (float) (view.screenY(ground, height) * pixelsPerBlock);
            float fit = view.markerFit(mapX, mapY, mapRadius, round);
            currentFireballMarkersDrawn++;
            double velocityX = -fireball.motionX * yawCos - fireball.motionZ * yawSin;
            double velocityY = view.screenY(fireball.motionX * yawSin - fireball.motionZ * yawCos, height + fireball.motionY)
                    - view.screenY(0, height);
            MapArt.fireball(pen, centerX + mapX * fit, centerY + mapY * fit, velocityX, velocityY);
        }
        currentMarkerNanos += System.nanoTime() - markerStartNanos;

        double turn = turns ? 0 : Math.toRadians(cameraYaw(mc, partialTicks)) - yawRadians;
        if (expanded && (panX != 0 || panZ != 0)) {
            float mapX = (float) ((panX * yawCos + panZ * yawSin) * pixelsPerBlock), mapY = (float) (view.screenY(-panX * yawSin + panZ * yawCos, 0) * pixelsPerBlock);
            float away = (float) Math.sqrt(mapX * mapX + mapY * mapY), fit = Math.min(1, (mapRadius - 11) / away);
            MapArt.self(pen, centerX + mapX * fit, centerY + mapY * fit, turn);
        } else MapArt.self(pen, centerX, centerY, turn);
        pen.flush();
    }

    private ScaledResolution expandedResolution(Minecraft mc) {
        if (expandedResolution == null || displayWidth != mc.displayWidth || displayHeight != mc.displayHeight
                || guiScale != mc.gameSettings.guiScale || unicode != mc.isUnicode()) {
            expandedResolution = new ScaledResolution(mc);
            displayWidth = mc.displayWidth;
            displayHeight = mc.displayHeight;
            guiScale = mc.gameSettings.guiScale;
            unicode = mc.isUnicode();
        }
        return expandedResolution;
    }

    static float framePartialTicks(Minecraft mc, float eventPartialTicks) {
        // The timer supplies updateCameraAndRender's argument, including while paused.
        float partialTicks = mc.timer == null ? eventPartialTicks : mc.timer.renderPartialTicks;
        return Math.max(0.0F, Math.min(1.0F, partialTicks));
    }

    static float cameraYaw(Minecraft mc, float partialTicks) {
        Entity camera = mc.getRenderViewEntity();
        if (camera == null) {
            camera = mc.thePlayer;
        }
        // Match EntityRenderer.orientCamera. Entity.setAngles shifts BOTH endpoints
        // by this frame's mouse delta. These are live fields, not saved tick samples.
        float previous = camera.prevRotationYaw;
        float current = camera.rotationYaw;
        if (camera instanceof EntityAnimal animal) {
            previous = animal.prevRotationYawHead;
            current = animal.rotationYawHead;
        }
        float yaw = previous + (current - previous) * partialTicks;
        return mc.gameSettings.thirdPersonView == 2 ? yaw + 180.0F : yaw;
    }

    private void updateAdaptiveZoom(Minecraft mc) {
        if (!autoZoom.due()) return;
        NearbyPlayerCounts counts = nearbyPlayerCounts(mc, AutoZoom.ENTER * AutoZoom.ENTER, AutoZoom.EXIT * AutoZoom.EXIT, BedwarsTeamResolver.isGameInProgress(mc));
        autoZoom.update(counts.enterRadius, counts.exitRadius);
    }

    private NearbyPlayerCounts nearbyPlayerCounts(
            Minecraft mc,
            double enterRadiusSquared,
            double exitRadiusSquared,
            boolean bedwarsGame
    ) {
        double localX = mc.thePlayer.posX;
        double localZ = mc.thePlayer.posZ;
        int localBedwarsTeam = bedwarsGame ? BedwarsTeamResolver.teamKey(mc, mc.thePlayer) : 0;
        int enterCount = 0;
        int exitCount = 0;
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (!shouldRenderPlayer(player)) {
                continue;
            }
            if (localBedwarsTeam != 0 && localBedwarsTeam == BedwarsTeamResolver.teamKey(mc, player)) {
                continue;
            }

            double deltaX = player.posX - localX;
            double deltaZ = player.posZ - localZ;
            double distanceSquared = deltaX * deltaX + deltaZ * deltaZ;
            if (distanceSquared <= exitRadiusSquared) {
                exitCount++;
                if (distanceSquared <= enterRadiusSquared) {
                    enterCount++;
                }
                if (enterCount >= AutoZoom.CROWD) {
                    break;
                }
            }
        }
        return new NearbyPlayerCounts(enterCount, exitCount);
    }

    private static final class NearbyPlayerCounts {
        private final int enterRadius;
        private final int exitRadius;

        private NearbyPlayerCounts(int enterRadius, int exitRadius) {
            this.enterRadius = enterRadius;
            this.exitRadius = exitRadius;
        }
    }

    private boolean shouldRenderPlayer(EntityPlayer player) {
        return playerRenderFilter(player) == PLAYER_FILTER_OK;
    }

    private void updateMarkerSnapshots(Minecraft mc) {
        resetCurrentMarkerSnapshotProfile();
        markerSnapshotCount = 0;
        fireballSnapshotCount = 0;

        EntityPlayerSP localPlayer = mc.thePlayer;
        double localX = localPlayer.posX + panX;
        double localZ = localPlayer.posZ + panZ;
        double playerRadiusSquared = currentMarkerRadiusSquared(mc);
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            currentPlayersScanned++;
            int filter = playerRenderFilter(player);
            if (filter != PLAYER_FILTER_OK) {
                recordCurrentPlayerFilter(filter);
                continue;
            }
            currentPlayersEligible++;

            double deltaX = player.posX - localX;
            double deltaZ = player.posZ - localZ;
            if (deltaX * deltaX + deltaZ * deltaZ > playerRadiusSquared) {
                currentPlayersOutOfRange++;
                continue;
            }

            UUID playerId = player.getUniqueID();
            if (playerId != null) {
                currentMarkerPlayerIds.add(playerId);
            }

            boolean invisible = isInvisibleToLocalPlayer(localPlayer, player);
            if (invisible) {
                currentInvisibleMarkers++;
            }

            MarkerSnapshot marker = markerSnapshot(markerSnapshotCount++);
            marker.update(
                    player,
                    OverlayColorResolver.colorFor(player),
                    cachedSkinTextureId(mc, player),
                    invisible
            );
        }
        updateFireballSnapshots(mc, localX, localZ, playerRadiusSquared);
        recordMarkerRangeChurn();
        recordMarkerSnapshotProfile();
    }

    private void updateFireballSnapshots(Minecraft mc, double localX, double localZ, double markerRadiusSquared) {
        for (Object object : mc.theWorld.loadedEntityList) {
            currentFireballEntitiesScanned++;
            if (!(object instanceof EntityFireball)) {
                continue;
            }

            EntityFireball fireball = (EntityFireball) object;
            if (fireball.isDead || !fireball.isEntityAlive()) {
                continue;
            }
            currentFireballsEligible++;

            double deltaX = fireball.posX - localX;
            double deltaZ = fireball.posZ - localZ;
            if (deltaX * deltaX + deltaZ * deltaZ > markerRadiusSquared) {
                currentFireballsOutOfRange++;
                continue;
            }

            FireballSnapshot snapshot = fireballSnapshot(fireballSnapshotCount++);
            snapshot.update(fireball);
        }
    }

    private int playerRenderFilter(EntityPlayer player) {
        if (player == null) {
            return PLAYER_FILTER_NULL;
        }
        if (OptimalZoneMod.isSelf(player)) {
            return PLAYER_FILTER_SELF;
        }
        if (player.isDead) {
            return PLAYER_FILTER_DEAD;
        }
        if (!player.isEntityAlive()) {
            return PLAYER_FILTER_NOT_ALIVE;
        }
        if (!OverlayPlayerClassifier.shouldTreatAsRealPlayer(player)) {
            return PLAYER_FILTER_NPC;
        }
        return PLAYER_FILTER_OK;
    }

    private void recordCurrentPlayerFilter(int filter) {
        if (filter == PLAYER_FILTER_SELF) {
            currentPlayersFilteredSelf++;
        } else if (filter == PLAYER_FILTER_DEAD) {
            currentPlayersFilteredDead++;
        } else if (filter == PLAYER_FILTER_NOT_ALIVE) {
            currentPlayersFilteredNotAlive++;
        } else if (filter == PLAYER_FILTER_NPC) {
            currentPlayersFilteredNpc++;
        }
    }

    private void setupHudState() {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_CULL_FACE);
        OpenGlHelper.glBlendFunc(770, 771, 1, 0);
    }

    private void drawBaseZones(float centerX, float centerY, float mapRadius, double localX, double localY, double localZ, double yawSin, double yawCos, float pixelsPerBlock, MapProjection view) {
        BedwarsBaseAlertManager.BaseLocation base = bedwarsBaseAlerts.baseLocation();
        if (base == null) {
            return;
        }

        double deltaX = base.x - localX;
        double deltaZ = base.z - localZ;
        float baseMapX = centerX + (float) ((-deltaX * yawCos - deltaZ * yawSin) * pixelsPerBlock);
        float baseMapY = centerY + (float) (view.screenY(deltaX * yawSin - deltaZ * yawCos, base.y - localY) * pixelsPerBlock);
        MapArt.zone(pen, centerX, centerY, mapRadius, baseMapX, baseMapY, (float) (bedwarsBaseAlerts.outerZoneBlocks() * pixelsPerBlock), (float) view.depth, MapArt.OUTER_ZONE);
        MapArt.zone(pen, centerX, centerY, mapRadius, baseMapX, baseMapY, (float) (bedwarsBaseAlerts.innerZoneBlocks() * pixelsPerBlock), (float) view.depth, MapArt.INNER_ZONE);
        pen.flush();
    }

    private void drawPlayerHead(int slot, MarkerSnapshot marker, float centerX, float centerY, double heightDelta, boolean voiding) {
        int borderColor = (voiding ? VOID_COLOR : marker.color).argb();
        MapArt.headFrame(pen, centerX, centerY, borderColor, marker.invisible);
        float halfHead = MapArt.HEAD * 0.5F;
        if (marker.skinTextureId <= 0) {
            currentFallbackHeads++;
            MapArt.square(pen, centerX, centerY, halfHead, marker.fallbackColor.argb());
            MapArt.heightArrow(pen, centerX, centerY, heightDelta, borderColor);
            return;
        }

        currentSkinHeads++;
        if (!batchingHeads) {
            pen.flush();
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, marker.skinTextureId);
            GL11.glBegin(GL11.GL_QUADS);
        }
        GL11.glColor4f(1, 1, 1, 1);
        float x = centerX - halfHead, y = centerY - halfHead;
        if (batchingHeads) {
            int u = HeadAtlas.x(slot), v = HeadAtlas.y(slot);
            skinQuad(x, y, u, v, HeadAtlas.WIDTH, HeadAtlas.HEIGHT);
            skinQuad(x, y, u + 8, v, HeadAtlas.WIDTH, HeadAtlas.HEIGHT);
            HeadAtlas.solid();
        } else {
            skinQuad(x, y, 8, 8, 64, 64);
            skinQuad(x, y, 40, 8, 64, 64);
            GL11.glEnd();
            GL11.glDisable(GL11.GL_TEXTURE_2D);
        }
        MapArt.heightArrow(pen, centerX, centerY, heightDelta, borderColor);
    }

    private boolean isInvisibleToLocalPlayer(EntityPlayerSP localPlayer, EntityPlayer player) {
        return player.isInvisible() || player.isInvisibleToPlayer(localPlayer);
    }

    private NetworkPlayerInfo playerInfo(Minecraft mc, EntityPlayer player) {
        NetHandlerPlayClient netHandler = mc.getNetHandler();
        if (netHandler == null) {
            return null;
        }

        NetworkPlayerInfo info = netHandler.getPlayerInfo(player.getUniqueID());
        if (info == null) {
            info = netHandler.getPlayerInfo(player.getName());
        }

        return info;
    }

    private int cachedSkinTextureId(Minecraft mc, EntityPlayer player) {
        NetworkPlayerInfo info = playerInfo(mc, player);
        ResourceLocation skin = info == null ? null : info.getLocationSkin();
        if (skin == null) {
            return -1;
        }

        ITextureObject skinTexture = mc.getTextureManager().getTexture(skin);
        return skinTexture == null ? -1 : skinTexture.getGlTextureId();
    }

    /** Collects shapes in one draw until something else is drawn. */
    private static final class GlPen implements MapPen {
        private boolean open;

        @Override public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb) {
            if (!open) {
                GL11.glBegin(GL11.GL_QUADS);
                open = true;
            }
            GL11.glColor4ub((byte) (argb >> 16), (byte) (argb >> 8), (byte) argb, (byte) (argb >>> 24));
            GL11.glVertex2f(x1, y1);
            GL11.glVertex2f(x2, y2);
            GL11.glVertex2f(x3, y3);
            GL11.glVertex2f(x4, y4);
        }

        private void flush() {
            if (open) GL11.glEnd();
            open = false;
        }

        /** Recorded once, a stamp costs a few calls instead of five for each of its shapes. */
        private final Map<Long, Integer> stamps = new HashMap<>();
        private boolean recording;

        @Override public void stamp(long key, float x, float y, Stamp shapes) {
            if (recording) { shapes.draw(this, x, y); return; }
            flush();
            Integer list = stamps.get(key);
            if (list == null) {
                // Each color a player tries out leaves one behind.
                if (stamps.size() >= 256) {
                    for (int old : stamps.values()) GL11.glDeleteLists(old, 1);
                    stamps.clear();
                }
                stamps.put(key, list = GL11.glGenLists(1));
                GL11.glNewList(list, GL11.GL_COMPILE);
                recording = true;
                try {
                    shapes.draw(this, 0, 0);
                    flush();
                } finally {
                    recording = false;
                    GL11.glEndList();
                }
            }
            GL11.glTranslatef(x, y, 0);
            GL11.glCallList(list);
            GL11.glTranslatef(-x, -y, 0);
        }
    }

    private static void skinQuad(float left, float top, int x, int y, float width, float height) {
        float right = left + MapArt.HEAD, bottom = top + MapArt.HEAD;
        float u1 = x / width, v1 = y / height;
        float u2 = (x + 8) / width, v2 = (y + 8) / height;
        GL11.glTexCoord2f(u1, v2);
        GL11.glVertex2f(left, bottom);
        GL11.glTexCoord2f(u2, v2);
        GL11.glVertex2f(right, bottom);
        GL11.glTexCoord2f(u2, v1);
        GL11.glVertex2f(right, top);
        GL11.glTexCoord2f(u1, v1);
        GL11.glVertex2f(left, top);
    }

    private void resetCurrentRenderProfile() {
        currentTerrainDrawNanos = 0L;
        currentMarkerNanos = 0L;
        currentMarkersDrawn = 0;
        currentSkinHeads = 0;
        currentFallbackHeads = 0;
        currentFireballMarkersDrawn = 0;
    }

    private void resetCurrentMarkerSnapshotProfile() {
        currentPlayersScanned = 0;
        currentPlayersEligible = 0;
        currentPlayersFilteredSelf = 0;
        currentPlayersFilteredDead = 0;
        currentPlayersFilteredNotAlive = 0;
        currentPlayersFilteredNpc = 0;
        currentPlayersOutOfRange = 0;
        currentInvisibleMarkers = 0;
        currentFireballEntitiesScanned = 0;
        currentFireballsEligible = 0;
        currentFireballsOutOfRange = 0;
        currentMarkerPlayerIds.clear();
    }

    private void recordFrameInterval(long renderStartNanos) {
        if (lastProfileRenderStartNanos > 0L) {
            long intervalNanos = renderStartNanos - lastProfileRenderStartNanos;
            if (intervalNanos > 0L) {
                profileFrameIntervalCount++;
                profileFrameIntervalTotalNanos += intervalNanos;
                profileFrameIntervalMaxNanos = Math.max(profileFrameIntervalMaxNanos, intervalNanos);
            }
        }
        lastProfileRenderStartNanos = renderStartNanos;
    }

    private void recordRenderProfile(long renderNanos) {
        profileRenderFrameCount++;
        profileRenderTotalNanos += renderNanos;
        profileRenderMaxNanos = Math.max(profileRenderMaxNanos, renderNanos);
        profileTerrainDrawTotalNanos += currentTerrainDrawNanos;
        profileTerrainDrawMaxNanos = Math.max(profileTerrainDrawMaxNanos, currentTerrainDrawNanos);
        profileMarkerTotalNanos += currentMarkerNanos;
        profileMarkerMaxNanos = Math.max(profileMarkerMaxNanos, currentMarkerNanos);
        profileMarkersDrawn += currentMarkersDrawn;
        profileSkinHeads += currentSkinHeads;
        profileFallbackHeads += currentFallbackHeads;
        profileFireballMarkersDrawn += currentFireballMarkersDrawn;
    }

    private void recordMarkerSnapshotProfile() {
        profilePlayersScanned += currentPlayersScanned;
        profilePlayersEligible += currentPlayersEligible;
        profilePlayersFilteredSelf += currentPlayersFilteredSelf;
        profilePlayersFilteredDead += currentPlayersFilteredDead;
        profilePlayersFilteredNotAlive += currentPlayersFilteredNotAlive;
        profilePlayersFilteredNpc += currentPlayersFilteredNpc;
        profilePlayersOutOfRange += currentPlayersOutOfRange;
        profileInvisibleMarkers += currentInvisibleMarkers;
        profileFireballEntitiesScanned += currentFireballEntitiesScanned;
        profileFireballsEligible += currentFireballsEligible;
        profileFireballsOutOfRange += currentFireballsOutOfRange;
    }

    private void recordTickProfile(long tickNanos, long adaptiveZoomNanos, long terrainTickCallNanos) {
        profileTickCount++;
        profileTickTotalNanos += tickNanos;
        profileTickMaxNanos = Math.max(profileTickMaxNanos, tickNanos);
        profileAdaptiveZoomTotalNanos += adaptiveZoomNanos;
        profileAdaptiveZoomMaxNanos = Math.max(profileAdaptiveZoomMaxNanos, adaptiveZoomNanos);
        profileTerrainTickCallTotalNanos += terrainTickCallNanos;
        profileTerrainTickCallMaxNanos = Math.max(profileTerrainTickCallMaxNanos, terrainTickCallNanos);
    }

    private void recordLoadedPlayerSnapshot(Minecraft mc) {
        currentLoadedPlayerIds.clear();
        int loadedPlayers = 0;
        int nullUuids = 0;
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (player == null) {
                continue;
            }
            loadedPlayers++;
            UUID playerId = player.getUniqueID();
            if (playerId == null) {
                nullUuids++;
                continue;
            }
            if (!OptimalZoneMod.isSelf(player)) {
                currentLoadedPlayerIds.add(playerId);
            }
        }

        profileLoadedPlayerSamples++;
        profileLoadedPlayersTotal += loadedPlayers;
        profileLoadedPlayersMax = Math.max(profileLoadedPlayersMax, loadedPlayers);
        profileLoadedPlayerNullUuids += nullUuids;
        profileLoadedPlayerAppears += currentLoadedPlayerIds.countMissingFrom(previousLoadedPlayerIds);
        profileLoadedPlayerLeaves += previousLoadedPlayerIds.countMissingFrom(currentLoadedPlayerIds);
        previousLoadedPlayerIds.copyFrom(currentLoadedPlayerIds);
    }

    private void recordMarkerRangeChurn() {
        profileMarkerRangeEntries += currentMarkerPlayerIds.countMissingFrom(previousMarkerPlayerIds);
        profileMarkerRangeExits += previousMarkerPlayerIds.countMissingFrom(currentMarkerPlayerIds);
        previousMarkerPlayerIds.copyFrom(currentMarkerPlayerIds);
    }

    private void seedPlayerTracking() {
        seedPlayerTracking(Minecraft.getMinecraft());
    }

    private void seedPlayerTracking(Minecraft mc) {
        clearPlayerTracking();
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            return;
        }

        double localX = mc.thePlayer.posX;
        double localZ = mc.thePlayer.posZ;
        double markerRadiusSquared = currentMarkerRadiusSquared(mc);
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            if (player == null || OptimalZoneMod.isSelf(player)) {
                continue;
            }

            UUID playerId = player.getUniqueID();
            if (playerId != null) {
                previousLoadedPlayerIds.add(playerId);
            }

            if (playerId != null && shouldRenderPlayer(player)) {
                double deltaX = player.posX - localX;
                double deltaZ = player.posZ - localZ;
                if (deltaX * deltaX + deltaZ * deltaZ <= markerRadiusSquared) {
                    previousMarkerPlayerIds.add(playerId);
                }
            }
        }
    }

    private double currentMarkerRadiusSquared(Minecraft mc) {
        boolean expanded = expandedMapOpen;
        ScaledResolution size = expanded ? expandedResolution(mc) : null;
        float mapSize = expanded ? MapArt.bigSize(size.getScaledWidth(), size.getScaledHeight()) : MapArt.SMALL;
        double blocksPerPixel = expanded ? terrainManager.bigScale(zoom.expandedScale()) : autoZoom.shown();
        double markerRadiusPixels = MapArt.markerReach(mapSize * 0.5F - MapArt.PADDING, expanded || round);
        double markerRadiusBlocks = markerRadiusPixels * blocksPerPixel;
        return markerRadiusBlocks * markerRadiusBlocks;
    }

    private void clearPlayerTracking() {
        previousLoadedPlayerIds.clear();
        currentLoadedPlayerIds.clear();
        previousMarkerPlayerIds.clear();
        currentMarkerPlayerIds.clear();
        markerSnapshotCount = 0;
        fireballSnapshotCount = 0;
    }

    private MarkerSnapshot markerSnapshot(int index) {
        if (index >= markerSnapshots.length) {
            markerSnapshots = Arrays.copyOf(markerSnapshots, markerSnapshots.length * 2);
        }
        MarkerSnapshot marker = markerSnapshots[index];
        if (marker == null) {
            marker = new MarkerSnapshot();
            markerSnapshots[index] = marker;
        }
        return marker;
    }

    private FireballSnapshot fireballSnapshot(int index) {
        if (index >= fireballSnapshots.length) {
            fireballSnapshots = Arrays.copyOf(fireballSnapshots, fireballSnapshots.length * 2);
        }
        FireballSnapshot snapshot = fireballSnapshots[index];
        if (snapshot == null) {
            snapshot = new FireballSnapshot();
            fireballSnapshots[index] = snapshot;
        }
        return snapshot;
    }

    private static final class MarkerSnapshot {
        private double lastX;
        private double lastY;
        private double lastZ;
        private double x;
        private double y;
        private double z;
        private OverlayColorResolver.Color color = OverlayColorResolver.fallback();
        private OverlayColorResolver.Color fallbackColor;
        private int skinTextureId = -1;
        private boolean invisible;

        private void update(EntityPlayer player, OverlayColorResolver.Color color, int skinTextureId, boolean invisible) {
            lastX = player.lastTickPosX;
            lastY = player.lastTickPosY;
            lastZ = player.lastTickPosZ;
            x = player.posX;
            y = player.posY;
            z = player.posZ;
            this.color = color;
            this.skinTextureId = skinTextureId;
            this.fallbackColor = skinTextureId <= 0 ? color.darker(0.72F) : null;
            this.invisible = invisible;
        }
    }

    private static final class FireballSnapshot {
        private double lastY;
        private double y;
        private double motionY;
        private double lastX;
        private double lastZ;
        private double x;
        private double z;
        private double motionX;
        private double motionZ;

        private void update(EntityFireball fireball) {
            lastY = fireball.lastTickPosY;
            y = fireball.posY;
            motionY = fireball.motionY;
            lastX = fireball.lastTickPosX;
            lastZ = fireball.lastTickPosZ;
            x = fireball.posX;
            z = fireball.posZ;
            motionX = fireball.motionX;
            motionZ = fireball.motionZ;
        }
    }

    private String renderPerformanceSummary() {
        return String.format(
                Locale.ROOT,
                "[Minimap Render] renderFrames=%d frameGaps=%d frameGapAvg=%.3fms frameGapMax=%.3fms renderAvg=%.3fms renderMax=%.3fms terrainDrawAvg=%.3fms terrainDrawMax=%.3fms markersAvg=%.3fms markersMax=%.3fms ticks=%d tickAvg=%.3fms tickMax=%.3fms adaptiveAvg=%.3fms adaptiveMax=%.3fms terrainTickCallAvg=%.3fms terrainTickCallMax=%.3fms",
                profileRenderFrameCount,
                profileFrameIntervalCount,
                averageMillis(profileFrameIntervalTotalNanos, profileFrameIntervalCount),
                nanosToMillis(profileFrameIntervalMaxNanos),
                averageMillis(profileRenderTotalNanos, profileRenderFrameCount),
                nanosToMillis(profileRenderMaxNanos),
                averageMillis(profileTerrainDrawTotalNanos, profileRenderFrameCount),
                nanosToMillis(profileTerrainDrawMaxNanos),
                averageMillis(profileMarkerTotalNanos, profileRenderFrameCount),
                nanosToMillis(profileMarkerMaxNanos),
                profileTickCount,
                averageMillis(profileTickTotalNanos, profileTickCount),
                nanosToMillis(profileTickMaxNanos),
                averageMillis(profileAdaptiveZoomTotalNanos, profileTickCount),
                nanosToMillis(profileAdaptiveZoomMaxNanos),
                averageMillis(profileTerrainTickCallTotalNanos, profileTickCount),
                nanosToMillis(profileTerrainTickCallMaxNanos)
        );
    }

    private String playerPerformanceSummary() {
        return String.format(
                Locale.ROOT,
                "[Minimap Players] loadedSamples=%d loadedAvg=%.1f loadedMax=%d appeared=%d left=%d nullUuid=%d scanAvg=%.1f scanTotal=%d eligibleAvg=%.1f eligibleTotal=%d markerAvg=%.1f markerTotal=%d self=%d dead=%d notAlive=%d npc=%d outRange=%d markerEnter=%d markerExit=%d invisibleMarkers=%d skinHeads=%d fallbackHeads=%d",
                profileLoadedPlayerSamples,
                average(profileLoadedPlayersTotal, profileLoadedPlayerSamples),
                profileLoadedPlayersMax,
                profileLoadedPlayerAppears,
                profileLoadedPlayerLeaves,
                profileLoadedPlayerNullUuids,
                average(profilePlayersScanned, profileTickCount),
                profilePlayersScanned,
                average(profilePlayersEligible, profileTickCount),
                profilePlayersEligible,
                average(profileMarkersDrawn, profileRenderFrameCount),
                profileMarkersDrawn,
                profilePlayersFilteredSelf,
                profilePlayersFilteredDead,
                profilePlayersFilteredNotAlive,
                profilePlayersFilteredNpc,
                profilePlayersOutOfRange,
                profileMarkerRangeEntries,
                profileMarkerRangeExits,
                profileInvisibleMarkers,
                profileSkinHeads,
                profileFallbackHeads
        );
    }

    private String projectilePerformanceSummary() {
        return String.format(
                Locale.ROOT,
                "[Minimap Projectiles] fireballScanAvg=%.1f fireballScanTotal=%d fireballEligibleAvg=%.1f fireballEligibleTotal=%d fireballMarkerAvg=%.1f fireballMarkerTotal=%d fireballOutRange=%d",
                average(profileFireballEntitiesScanned, profileTickCount),
                profileFireballEntitiesScanned,
                average(profileFireballsEligible, profileTickCount),
                profileFireballsEligible,
                average(profileFireballMarkersDrawn, profileRenderFrameCount),
                profileFireballMarkersDrawn,
                profileFireballsOutOfRange
        );
    }

    private String jvmPerformanceSummary() {
        long usedMemory = usedMemoryBytes();
        long totalMemory = Runtime.getRuntime().totalMemory();
        return String.format(
                Locale.ROOT,
                "[Minimap JVM] gcCount=%d gcTime=%dms usedMem=%.1fMB usedDelta=%.1fMB totalMem=%.1fMB totalDelta=%.1fMB",
                totalGarbageCollectionCount() - profileGcCountBaseline,
                totalGarbageCollectionMillis() - profileGcTimeBaseline,
                bytesToMegabytes(usedMemory),
                bytesToMegabytes(usedMemory - profileUsedMemoryBaseline),
                bytesToMegabytes(totalMemory),
                bytesToMegabytes(totalMemory - profileTotalMemoryBaseline)
        );
    }

    private static double average(long total, long count) {
        return count == 0L ? 0.0D : (double) total / (double) count;
    }

    private static long totalGarbageCollectionCount() {
        long total = 0L;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
            long count = bean.getCollectionCount();
            if (count > 0L) {
                total += count;
            }
        }
        return total;
    }

    private static long totalGarbageCollectionMillis() {
        long total = 0L;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
            long time = bean.getCollectionTime();
            if (time > 0L) {
                total += time;
            }
        }
        return total;
    }

    private static long usedMemoryBytes() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static double bytesToMegabytes(long bytes) {
        return bytes / 1048576.0D;
    }

    private static double averageMillis(long totalNanos, int count) {
        return count == 0 ? 0.0D : nanosToMillis(totalNanos) / count;
    }

    private static double nanosToMillis(long nanos) {
        return nanos / 1000000.0D;
    }

}
