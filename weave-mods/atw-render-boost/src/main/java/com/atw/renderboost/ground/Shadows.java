package com.atw.renderboost.ground;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

/**
 * The round shadows below entities in one draw. Minecraft makes one for each entity and changes texture, blending and depth before and after it. They leave
 * no depth behind and only make darker, so they may all come after the entities: what stands before a shadow covers it either way.
 */
public final class Shadows {
    public static boolean on = !"false".equals(System.getProperty("atw.ground.shadows"));
    /** For tests. */
    public static long gathered, draws;
    private static final ResourceLocation PICTURE = new ResourceLocation("textures/misc/shadow.png");
    private static final WorldVertexBufferUploader SEND = new WorldVertexBufferUploader();
    private static final BlockPos.MutableBlockPos AT = new BlockPos.MutableBlockPos(), BELOW = new BlockPos.MutableBlockPos();
    private static WorldRenderer corners;
    private static boolean open, any;
    private static Render<?> last;

    private Shadows() {}

    /** The world's entities begin. Entities in menus are drawn outside of this, and their shadows as before. */
    public static void open() {
        open = on && !OptiFine.shaders();
        any = false;
        FrameMaps.open();
        StillTiles.open();
    }

    /** At the head of Render.renderShadow, with the size of this kind's shadow. True: it will be drawn at the end. */
    public static boolean take(Render<?> render, Entity entity, double x, double y, double z, float strength, float part, float size) {
        if (!open) return false;
        World world = render.getRenderManager().worldObj;
        if (world == null) return false;
        if (entity instanceof EntityLiving) {
            EntityLiving living = (EntityLiving) entity;
            size *= living.getRenderSizeModifier();
            if (living.isChild()) size *= 0.5F;
        }
        if (corners == null) corners = new WorldRenderer(1 << 16);
        if (!any) { corners.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR); any = true; }
        last = render;
        double px = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * part, py = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * part, pz = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * part;
        int x0 = MathHelper.floor_double(px - size), x1 = MathHelper.floor_double(px + size), y0 = MathHelper.floor_double(py - size), y1 = MathHelper.floor_double(py),
                z0 = MathHelper.floor_double(pz - size), z1 = MathHelper.floor_double(pz + size);
        double offX = x - px, offY = y - py, offZ = z - pz;
        for (int bz = z0; bz <= z1; bz++) for (int by = y0; by <= y1; by++) for (int bx = x0; bx <= x1; bx++) {
            Block block = world.getBlockState(BELOW.set(bx, by - 1, bz)).getBlock();
            // Minecraft looks for the light first and leaves out other shapes after it. The answer is the same.
            if (!block.isFullCube() || block.getRenderType() == -1 || world.getLightFromNeighbors(AT.set(bx, by, bz)) <= 3) continue;
            double dark = (strength - (y - (by + offY)) / 2) * 0.5 * world.getLightBrightness(AT);
            if (!(dark >= 0)) continue;
            if (dark > 1) dark = 1;
            double west = bx + block.getBlockBoundsMinX() + offX, east = bx + block.getBlockBoundsMaxX() + offX, high = by + block.getBlockBoundsMinY() + offY + 0.015625,
                    north = bz + block.getBlockBoundsMinZ() + offZ, south = bz + block.getBlockBoundsMaxZ() + offZ;
            float u0 = (float) ((x - west) / 2 / size + 0.5), u1 = (float) ((x - east) / 2 / size + 0.5), v0 = (float) ((z - north) / 2 / size + 0.5), v1 = (float) ((z - south) / 2 / size + 0.5);
            corner(west, high, north, u0, v0, (float) dark);
            corner(west, high, south, u0, v1, (float) dark);
            corner(east, high, south, u1, v1, (float) dark);
            corner(east, high, north, u1, v0, (float) dark);
        }
        gathered++;
        return true;
    }

    private static void corner(double x, double y, double z, float u, float v, float dark) { corners.pos(x, y, z).tex(u, v).color(1.0F, 1.0F, 1.0F, dark).endVertex(); }

    /** After the last entity, before signs and chests. */
    public static void close() {
        FrameMaps.close();
        open = false;
        if (!any) return;
        any = false;
        corners.finishDrawing();
        if (corners.getVertexCount() == 0) { corners.reset(); return; }
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);
        last.bindTexture(PICTURE);
        last = null;
        GlStateManager.depthMask(false);
        SEND.draw(corners);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        draws++;
    }

    /** One line for the lab. */
    public static String report() { String line = "gathered=" + gathered + " draws=" + draws; gathered = draws = 0; return line; }
}
