package com.atw.optimalzone.crowd;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;

/**
 * How high the ground looks where somebody stands. Shapes behind walls end there: a sole lies a little in the ground, a grown edge ten centimeters deep, and both would show
 * through it as a light slab. Mostly it is the height of the feet. Soul sand and snow look higher than one stands on them, and between two ticks feet go through a step.
 */
public final class Underfoot {
    /** Above the ground, so that both never lie in one plane. */
    private static final double OVER = 0.01;
    private static final double HALF = 0.3, STEP = 0.6, FLAT = 0.13;
    private static final BlockPos.MutableBlockPos place = new BlockPos.MutableBlockPos();
    private static final List<AxisAlignedBB> found = new ArrayList<>();

    private Underfoot() {}

    /** The top of whatever the feet at this place of the world are in, or minus infinity when they are in nothing. */
    static double top(double x, double y, double z) {
        World world = Minecraft.getMinecraft().theWorld;
        int at = (int) Math.floor(y);
        if (world == null || at < 0 || at > 255) return Double.NEGATIVE_INFINITY;
        double top = Double.NEGATIVE_INFINITY;
        AxisAlignedBB feet = new AxisAlignedBB(x - HALF, y, z - HALF, x + HALF, y + STEP, z + HALF);
        for (int bx = (int) Math.floor(x - HALF); bx <= (int) Math.floor(x + HALF); bx++) for (int bz = (int) Math.floor(z - HALF); bz <= (int) Math.floor(z + HALF); bz++) {
            IBlockState state = world.getBlockState(place.set(bx, at, bz));
            Block block = state.getBlock();
            if (block.getMaterial() == net.minecraft.block.material.Material.air) continue;
            BlockPos here = new BlockPos(bx, at, bz);
            found.clear();
            block.addCollisionBoxesToList(world, here, state, feet, found, null);
            for (AxisAlignedBB box : found) if (box.maxY - y <= STEP) top = Math.max(top, box.maxY);
            // What one sinks into: its picture is higher than what holds the feet.
            // All blocks of a kind share one size, so it is set for this one first.
            block.setBlockBoundsBasedOnState(world, here);
            AxisAlignedBB seen = block.getSelectedBoundingBox(world, here);
            if (seen != null && seen.maxY - y <= FLAT && seen.intersectsWith(feet)) top = Math.max(top, seen.maxY);
        }
        return top;
    }

    /** The same height as the places of a frame count it: from the feet of whoever looks. y is where the feet are, and top what {@link #top} said. */
    static float from(double y, double viewer, double top) { return (float) (Math.max(y, top - viewer) + OVER); }

    /** For whoever is drawn alone. */
    public static float of(double x, double y, double z) {
        net.minecraft.client.renderer.entity.RenderManager view = Minecraft.getMinecraft().getRenderManager();
        double top = top(view.viewerPosX + x, view.viewerPosY + y, view.viewerPosZ + z);
        return from(y, view.viewerPosY, top);
    }
}
