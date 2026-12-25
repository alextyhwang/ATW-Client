package com.atw.renderboost.ground;

import com.atw.renderboost.hook.StillHook;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.item.EntityItemFrame;
import net.minecraft.init.Items;
import net.minecraft.item.ItemMap;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.world.storage.MapData;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * The maps in item frames in one draw, from one large texture. Minecraft gives each map a texture and a draw, and makes a whole new entity for what a frame
 * holds, for every picture. Maps with marks on them stay with Minecraft.
 */
public final class FrameMaps {
    public static boolean on = !"false".equals(System.getProperty("atw.ground.maps"));
    /** For tests. */
    public static long gathered, draws, sent;
    private static final int SIDE = 128, ROW = 8, MOST = ROW * ROW;
    /** A quarter of a point in the texture's thousandths: nothing of the neighbor at the very edge. */
    private static final double EDGE = 1.0 / (SIDE * ROW * 64);
    private static final WorldVertexBufferUploader SEND = new WorldVertexBufferUploader();
    /** By name, as Minecraft keeps its own pictures of them. */
    private static final Map<String, Place> PLACES = new HashMap<>();
    private static final Place[] TAKEN = new Place[MOST];
    private static WorldRenderer corners;
    private static IntBuffer pixels;
    private static int texture, picture;
    private static boolean open, any;

    private FrameMaps() {}

    private static final class Place { int[] colors; boolean changed; int at = -1, used; }

    static void open() {
        open = on && StillHook.maps() && !OptiFine.shaders();
        any = false;
        picture++;
    }

    /** Another world: its maps may have the same names. */
    public static void forget() {
        PLACES.clear();
        Arrays.fill(TAKEN, null);
    }

    /** Minecraft has made its picture of a map, still empty, or worked out its colors. */
    public static void changed(MapData map, int[] colors) {
        if (map == null || colors == null || colors.length != SIDE * SIDE) return;
        Place place = PLACES.get(map.mapName);
        if (place == null) PLACES.put(map.mapName, place = new Place());
        place.colors = colors;
        place.changed = true;
    }

    /** In RenderItemFrame, where it would make an entity of the item. True: the map will be drawn at the end. */
    public static boolean take(EntityItemFrame frame, RenderManager from) {
        if (!open) return false;
        ItemStack item = frame.getDisplayedItem();
        if (item == null || !(item.getItem() instanceof ItemMap)) return false;
        MapData map = Items.filled_map.getMapData(item, frame.worldObj);
        if (map == null || !map.mapDecorations.isEmpty()) return false;
        Place place = PLACES.get(map.mapName);
        if (place == null || place.at < 0 && !find(place)) return false;
        place.used = picture;
        // Minecraft leaves one behind as well.
        item.stackSize = 1;
        if (corners == null) corners = new WorldRenderer(1 << 14);
        if (!any) { corners.begin(7, DefaultVertexFormats.BLOCK); any = true; }
        BlockPos wall = frame.getHangingPosition();
        int light = frame.isBurning() ? 15728880 : frame.getBrightnessForRender(0);
        double x = wall.getX() + 0.5 - from.viewerPosX, y = wall.getY() + 0.5 - from.viewerPosY, z = wall.getZ() + 0.5 - from.viewerPosZ;
        double u = (place.at % ROW + EDGE * ROW) / ROW, v = (place.at / ROW + EDGE * ROW) / ROW, wide = 1.0 / ROW - 2 * EDGE;
        int turn = turns(180 + frame.getRotation() % 4 * 90), way = turns(180 - frame.rotationYaw);
        double[] at = new double[3];
        for (int i = 0; i < 4; i++) {
            int right = i == 1 || i == 2 ? 1 : 0, down = i < 2 ? 1 : 0;
            corner(right - 0.5, down - 0.5, turn, way, at);
            corners.pos(x + at[0], y + at[1], z + at[2]).color(255, 255, 255, 255).tex(u + right * wide, v + down * wide).lightmap(light >> 16 & 65535, light & 65535).endVertex();
        }
        gathered++;
        return true;
    }

    /** Quarters of a full turn. Frames only hang straight. */
    static int turns(float angle) { return Math.floorMod(Math.round(angle / 90), 4); }

    /** A place on the map, from its middle, as Minecraft's matrices move it: turned on the wall, laid before the wood, turned to the wall. */
    static void corner(double right, double down, int turn, int way, double[] at) {
        for (int i = 0; i < turn; i++) { double keep = right; right = -down; down = keep; }
        double z = 0.4375 - 1.01F * 0.0078125;
        for (int i = 0; i < way; i++) { double keep = right; right = z; z = -keep; }
        at[0] = right;
        at[1] = down;
        at[2] = z;
    }

    private static boolean find(Place place) {
        int oldest = 0;
        for (int i = 0; i < MOST; i++) {
            if (TAKEN[i] == null) { oldest = i; break; }
            if (TAKEN[i].used < TAKEN[oldest].used) oldest = i;
        }
        // In use in this picture: there are more maps in view than places. The others are drawn as before.
        if (TAKEN[oldest] != null) {
            if (picture - TAKEN[oldest].used < 2) return false;
            TAKEN[oldest].at = -1;
        }
        TAKEN[oldest] = place;
        place.at = oldest;
        place.changed = true;
        return true;
    }

    static void close() {
        open = false;
        if (!any) return;
        any = false;
        corners.finishDrawing();
        if (texture == 0) make();
        GlStateManager.bindTexture(texture);
        for (Place place : TAKEN) if (place != null && place.changed && place.used == picture) send(place);
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(1, 771, 0, 1);
        GlStateManager.disableAlpha();
        SEND.draw(corners);
        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
        GlStateManager.enableLighting();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        draws++;
    }

    private static void send(Place place) {
        place.changed = false;
        pixels.clear();
        pixels.put(place.colors, 0, SIDE * SIDE).flip();
        unpacked();
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, place.at % ROW * SIDE, place.at / ROW * SIDE, SIDE, SIDE, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
        sent++;
    }

    private static void make() {
        pixels = BufferUtils.createIntBuffer(SIDE * SIDE);
        texture = GL11.glGenTextures();
        GlStateManager.bindTexture(texture);
        for (int edge : new int[]{GL11.GL_TEXTURE_WRAP_S, GL11.GL_TEXTURE_WRAP_T}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, edge, GL12.GL_CLAMP_TO_EDGE);
        for (int size : new int[]{GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, size, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        unpacked();
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, SIDE * ROW, SIDE * ROW, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, (ByteBuffer) null);
    }

    /** Others leave their own settings for reading pictures from memory. */
    private static void unpacked() {
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
    }

    /** One line for the lab. */
    public static String report() { String line = "gathered=" + gathered + " draws=" + draws + " sent=" + sent; gathered = draws = sent = 0; return line; }
}
