package net.vulkanmod;

import com.mojang.blaze3d.platform.GlStateManager;
import java.util.Arrays;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.vulkanmod.vulkan.texture.GLTextureCache;
import net.minecraft.scoreboard.Team;

/** World-aligned repeating texture. Only the four UVs move when the camera turns. */
public final class TerrainMap {
    private static final int SIDE = 128, MASK = SIDE - 1, VOID = 0xff192331;
    private static final int[] pixels = new int[SIDE * SIDE];
    private static final int[] strip = new int[SIDE * 8];
    private static final int[] borders = new int[32];
    private static final BlockPos.Mutable pos = new BlockPos.Mutable();
    private static final PlayerEntity[] nearby = new PlayerEntity[32];
    private static NativeImageBackedTexture texture;
    private static ClientWorld world;
    private static int row, centerX, centerZ, players;
    private static int dirty;
    private static boolean hidden;

    public static void toggle() {
        hidden = !hidden;
    }

    public static void tick(MinecraftClient mc) {
        Arrays.fill(nearby, 0, players, null);
        players = 0;
        if (mc.world != world) {
            world = mc.world;
            Arrays.fill(pixels, VOID);
            dirty = 0xffff;
        }
        if (hidden || world == null || mc.player == null || mc.getNetworkHandler() == null) return;
        int cx = (int)Math.floor(mc.player.x), cz = (int)Math.floor(mc.player.z);
        if (Math.abs(cx - centerX) > 12 || Math.abs(cz - centerZ) > 12) {
            Arrays.fill(pixels, VOID);
            dirty = 0xffff;
        }
        centerX = cx;
        centerZ = cz;
        // Eight absolute rows per tick. Ring addressing survives negative coordinates and motion.
        var provider = world.getChunkProvider();
        for (int r = 0; r < 8; r++) {
            int z = cz - SIDE / 2 + ((row++ - cz + SIDE / 2) & MASK);
            for (int x = cx - SIDE / 2; x < cx + SIDE / 2; ) {
                int end = Math.min(cx + SIDE / 2, (x | 15) + 1);
                var chunk = provider.chunkExists(x >> 4, z >> 4) ? provider.getChunk(x >> 4, z >> 4) : null;
                int[] heights = chunk == null || chunk.isEmpty() ? null : chunk.getLevelHeightmap();
                for (; x < end; x++) {
                    int index = (z & MASK) * SIDE + (x & MASK);
                    int local = (z & 15) * 16 + (x & 15);
                    int y = heights == null ? 0 : heights[local];
                    int color = VOID;
                    if (y > 0) {
                        var state = world.getBlockState(pos.setPosition(x, y - 1, z));
                        int slope = local < 16 ? 0 : Integer.compare(y, heights[local - 16]);
                        color = state.getBlock().getMaterialColor(state).getRenderColor(1 + slope);
                    }
                    if (pixels[index] != color) {
                        pixels[index] = color;
                        dirty |= 1 << ((z & MASK) / 8);
                    }
                }
            }
        }
        for (PlayerEntity actor : world.playerEntities) {
            double dx = actor.x - mc.player.x, dz = actor.z - mc.player.z;
            if (actor != mc.player && actor.isAlive() && dx * dx + dz * dz <= 625
                && mc.getNetworkHandler().getPlayerListEntry(actor.getUuid()) != null) {
                int color = -1;
                if (actor.getScoreboardTeam() instanceof Team team && team.getFormatting() != null) {
                    int code = team.getFormatting().getColorIndex();
                    if (code >= 0 && code < 16) color = mc.textRenderer.getColor("0123456789abcdef".charAt(code));
                }
                borders[players] = 0xff000000 | color;
                nearby[players++] = actor;
                if (players == nearby.length) break;
            }
        }
    }

    public static void draw(MinecraftClient mc, int width, int height, float delta) {
        if (hidden || world == null || world != mc.world || mc.player == null || mc.getNetworkHandler() == null) return;
        if (texture == null) texture = new NativeImageBackedTexture(SIDE, SIDE);
        int id = texture.getGlId();
        if (Integer.bitCount(dirty) > 3 || !GLTextureCache.hasImage(id)) {
            GLTextureCache.uploadFromPixels(id, pixels, SIDE, SIDE);
            dirty = 0;
        }
        while (dirty != 0) {
            int start = Integer.numberOfTrailingZeros(dirty) * 8;
            System.arraycopy(pixels, start * SIDE, strip, 0, strip.length);
            GLTextureCache.updateRows(id, strip, start, 8, SIDE);
            dirty &= dirty - 1;
        }
        var p = mc.player;
        double x = p.prevTickX + (p.x - p.prevTickX) * delta;
        double z = p.prevTickZ + (p.z - p.prevTickZ) * delta;
        double angle = Math.toRadians(p.prevYaw + (p.yaw - p.prevYaw) * delta);
        double c = Math.cos(angle), s = Math.sin(angle);
        int half = Math.min(64, Math.min(width / 6, height / 6));
        int mid = 8 + half;
        DrawableHelper.fill(6, 6, mid + half + 2, mid + half + 2, 0xe010151e);
        GlStateManager.enableTexture();
        GlStateManager.color4f(1, 1, 1, 1);
        GlStateManager.bindTexture(id);
        var tess = Tessellator.getInstance();
        var b = tess.getBuffer();
        b.begin(7, VertexFormats.POSITION_TEXTURE);
        for (int i = 0; i < 4; i++) {
            int u = i == 0 || i == 3 ? -1 : 1, v = i < 2 ? 1 : -1;
            b.vertex(mid + half * u, mid + half * v, 0)
                .texture((x + 38 * (-c * u + s * v)) / SIDE, (z + 38 * (-s * u - c * v)) / SIDE).next();
        }
        tess.draw();
        for (int i = 0; i < players; i++) {
            var actor = nearby[i];
            var entry = mc.getNetworkHandler().getPlayerListEntry(actor.getUuid());
            if (entry == null) continue;
            double dx = actor.prevTickX + (actor.x - actor.prevTickX) * delta - x;
            double dz = actor.prevTickZ + (actor.z - actor.prevTickZ) * delta - z;
            if (dx * dx + dz * dz > 625) continue;
            int px = mid + (int)Math.round((-c * dx - s * dz) * half / 38);
            int py = mid + (int)Math.round((s * dx - c * dz) * half / 38);
            DrawableHelper.fill(px - 5, py - 5, px + 5, py + 5, borders[i]);
            GlStateManager.color4f(1, 1, 1, 1);
            mc.getTextureManager().bindTexture(entry.getSkinTexture());
            DrawableHelper.drawTexture(px - 4, py - 4, 8, 8, 8, 8, 64, 64);
        }
        DrawableHelper.fill(mid - 3, mid, mid + 4, mid + 3, 0xff101820);
        DrawableHelper.fill(mid - 2, mid, mid + 3, mid + 2, -1);
        DrawableHelper.fill(mid - 1, mid - 3, mid + 2, mid + 1, -1);
        GlStateManager.color4f(1, 1, 1, 1);
    }
}
