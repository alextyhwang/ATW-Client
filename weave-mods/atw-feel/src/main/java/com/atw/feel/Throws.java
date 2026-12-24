package com.atw.feel;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityEnderPearl;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityEgg;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.entity.projectile.EntitySnowball;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S0EPacketSpawnObject;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/**
 * Pearls, snowballs, eggs, rods and arrows leave the hand at once instead of one ping later. What flies first is a picture: it is in no list of the world,
 * nothing can touch or aim at it, and it ends where the server's own takes over.
 */
public final class Throws {
    private static final int ARROW = 60, SNOWBALL = 61, EGG = 62, PEARL = 65, HOOK = 90, SLIDE = 8;

    private static final class Flying {
        Entity picture, real; int type, age, met; long at; boolean over;
        double x, y, z, dx, dy, dz, gravity, drag;
    }
    private static final List<Flying> all = new ArrayList<>();
    /** For the tests. */
    public static int thrown, met, alone;

    private Throws() {}

    static void clear() { all.clear(); }

    /** Before a right click is sent: what would fly if the server agrees. */
    public static void use(ItemStack stack) {
        Minecraft mc = Minecraft.getMinecraft();
        if (stack == null || mc.isSingleplayer() || !Feel.on("throws")) return;
        try {
            Item item = stack.getItem();
            EntityPlayerSP me = mc.thePlayer;
            World world = mc.theWorld;
            if (item == Items.ender_pearl && !me.capabilities.isCreativeMode) add(new EntityEnderPearl(world), PEARL, 1.5, .03, .99);
            else if (item == Items.snowball) add(new EntitySnowball(world), SNOWBALL, 1.5, .03, .99);
            else if (item == Items.egg) add(new EntityEgg(world), EGG, 1.5, .03, .99);
            else if (item == Items.fishing_rod && me.fishEntity == null) {
                // The hook of the last click is still a picture only: this click pulls it in.
                if (all.removeIf(one -> one.type == HOOK)) return;
                EntityFishHook hook = new EntityFishHook(world);
                hook.angler = me;
                add(hook, HOOK, 1.5, .04, .92);
            }
        } catch (Throwable error) { Feel.failed("throws", error); }
    }

    /** Before the bow is let go. */
    public static void release() {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP me = mc.thePlayer;
        if (me == null || mc.isSingleplayer() || !Feel.on("throws")) return;
        ItemStack bow = me.getItemInUse();
        if (bow == null || bow.getItem() != Items.bow) return;
        try {
            if (!me.capabilities.isCreativeMode && EnchantmentHelper.getEnchantmentLevel(Enchantment.infinity.effectId, bow) == 0 && !me.inventory.hasItem(Items.arrow)) return;
            float drawn = me.getItemInUseDuration() / 20F;
            drawn = Math.min(1, (drawn * drawn + drawn * 2) / 3);
            if (drawn < .1) return;
            add(new EntityArrow(mc.theWorld), ARROW, drawn * 3, .05, .99);
        } catch (Throwable error) { Feel.failed("throws", error); }
    }

    private static void add(Entity picture, int type, double speed, double gravity, double drag) {
        EntityPlayerSP me = Minecraft.getMinecraft().thePlayer;
        // Unanswered pictures mean that something here refuses them: a cooldown, a safe zone, a plugin of its own.
        if (alone >= 3 && met == 0 || all.size() >= 8) return;
        Flying one = new Flying();
        one.picture = picture; one.type = type; one.gravity = gravity; one.drag = drag; one.at = System.nanoTime();
        one.x = me.posX - MathHelper.cos(me.rotationYaw / 180F * (float) Math.PI) * .16F;
        one.y = me.posY + me.getEyeHeight() - .1;
        one.z = me.posZ - MathHelper.sin(me.rotationYaw / 180F * (float) Math.PI) * .16F;
        Vec3 look = Press.look(me.rotationYaw, me.rotationPitch);
        one.dx = look.xCoord * speed; one.dy = look.yCoord * speed; one.dz = look.zCoord * speed;
        picture.setPosition(one.x, one.y, one.z);
        place(one, 0, true);
        all.add(one);
        thrown++;
    }

    /** Moves the picture to where it is by now, or a part of the way to the server's own. */
    private static void place(Flying one, double part, boolean fresh) {
        Entity it = one.picture;
        double x = one.x, y = one.y, z = one.z;
        if (part > 0) { x += (one.real.posX - x) * part; y += (one.real.posY - y) * part; z += (one.real.posZ - z) * part; }
        it.prevPosX = it.lastTickPosX = fresh ? x : it.posX;
        it.prevPosY = it.lastTickPosY = fresh ? y : it.posY;
        it.prevPosZ = it.lastTickPosZ = fresh ? z : it.posZ;
        it.setPosition(x, y, z);
        float flat = MathHelper.sqrt_double(one.dx * one.dx + one.dz * one.dz);
        it.rotationYaw = it.prevRotationYaw = (float) (MathHelper.atan2(one.dx, one.dz) * 180 / Math.PI);
        it.rotationPitch = it.prevRotationPitch = (float) (MathHelper.atan2(one.dy, flat) * 180 / Math.PI);
    }

    /** After the server's own projectile has come into the world. */
    public static void spawned(S0EPacketSpawnObject packet) {
        if (all.isEmpty()) return;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.theWorld == null || mc.thePlayer == null) return;
            Entity real = mc.theWorld.getEntityByID(packet.getEntityID());
            if (real == null) return;
            for (Flying one : all) {
                if (one.real != null || one.type != packet.getType()) continue;
                boolean mine = packet.getType() == HOOK ? ((EntityFishHook) real).angler == mc.thePlayer : packet.getType() == ARROW ? packet.func_149009_m() == mc.thePlayer.getEntityId()
                        : mc.thePlayer.getDistanceSqToEntity(real) < 36;
                if (!mine) continue;
                met++;
                Ping.answer((System.nanoTime() - one.at) / 1e6);
                one.real = real;
                return;
            }
        } catch (Throwable error) { Feel.failed("throws", error); }
    }

    /** The server's own is not drawn while its picture flies ahead of it. */
    public static boolean hidden(Entity entity) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).real == entity) return true;
        return false;
    }

    static void tick(long now) {
        double wait = (Ping.ms() < 0 ? 600 : Ping.ms() + 250) * 1e6;
        for (int i = all.size() - 1; i >= 0; i--) {
            Flying one = all.get(i);
            one.age++;
            if (one.real == null && now - one.at > wait) { alone++; all.remove(i); continue; }
            if (one.over) {
                // The picture has landed. An arrow stays where the server has it; a pearl would only land a second time.
                if (one.real != null && (one.type == ARROW || one.type == HOOK || one.real.isDead || one.age > 60)) all.remove(i);
                continue;
            }
            if (one.real != null && one.real.isDead) { all.remove(i); continue; }
            Vec3 from = new Vec3(one.x, one.y, one.z), to = from.addVector(one.dx, one.dy, one.dz);
            MovingObjectPosition wall = Minecraft.getMinecraft().theWorld.rayTraceBlocks(from, to, false, true, false);
            if (wall != null) { one.over = true; continue; }
            one.x = to.xCoord; one.y = to.yCoord; one.z = to.zCoord;
            if (one.type == HOOK) { one.dy -= one.gravity; one.dx *= one.drag; one.dy *= one.drag; one.dz *= one.drag; }
            else { one.dx *= one.drag; one.dy = one.dy * one.drag - one.gravity; one.dz *= one.drag; }
            // A hook can catch somebody, and only the server knows whom: it slides over to the server's own.
            if (one.type == HOOK && one.real != null && ++one.met >= SLIDE) { all.remove(i); continue; }
            place(one, one.type == HOOK ? one.met / (double) SLIDE : 0, false);
        }
    }

    static void draw(float part) {
        if (all.isEmpty()) return;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            net.minecraft.client.renderer.entity.RenderManager with = mc.getRenderManager();
            for (Flying one : all) {
                if (one.over) continue;
                Entity it = one.picture;
                double x = it.prevPosX + (it.posX - it.prevPosX) * part - with.viewerPosX, y = it.prevPosY + (it.posY - it.prevPosY) * part - with.viewerPosY,
                        z = it.prevPosZ + (it.posZ - it.prevPosZ) * part - with.viewerPosZ;
                if (one.age < 1) continue;
                mc.entityRenderer.enableLightmap();
                net.minecraft.client.renderer.RenderHelper.enableStandardItemLighting();
                int light = it.getBrightnessForRender(part);
                net.minecraft.client.renderer.OpenGlHelper.setLightmapTextureCoords(net.minecraft.client.renderer.OpenGlHelper.lightmapTexUnit, light % 65536, light / 65536);
                net.minecraft.client.renderer.GlStateManager.color(1, 1, 1, 1);
                with.renderEntityWithPosYaw(it, x, y, z, it.rotationYaw, part);
                net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
                mc.entityRenderer.disableLightmap();
            }
        } catch (Throwable error) { Feel.failed("throws", error); }
    }
}
