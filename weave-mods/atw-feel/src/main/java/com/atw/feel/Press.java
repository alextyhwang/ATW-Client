package com.atw.feel;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import org.lwjgl.input.Mouse;

/**
 * A click counts for the player who was under the crosshair when it was made, not for who is there when the next tick looks, up to 50 ms later.
 * Only where Minecraft 1.8.9 itself could have made the hit: it aims with the yaw of the last tick and the pitch of this one (MC-67665).
 */
public final class Press {
    private static final double REACH = 3;
    private static Entity shown, before, pressed;
    private static boolean down;
    private static float sentYaw;
    private static MovingObjectPosition real;
    /** For the tests: clicks saved, and clicks that were on somebody but could not be. */
    public static int saved, lost;

    private Press() {}

    /** Who the frame that is being drawn has under the crosshair. */
    public static void frame() {
        before = shown;
        MovingObjectPosition over = Minecraft.getMinecraft().objectMouseOver;
        shown = over != null && over.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY ? over.entityHit : null;
    }

    /** Right after every reading of the mouse. */
    static void sample() {
        int button = Minecraft.getMinecraft().gameSettings.keyBindAttack.getKeyCode() + 100;
        if (button < 0 || button >= 16 || !Mouse.isCreated()) { down = false; return; }
        boolean now = Mouse.isButtonDown(button);
        if (now && !down || quick(button)) pressed = shown != null ? shown : before;
        down = now;
    }

    private static final int EVENT = 22;
    private static Field waiting;
    private static boolean unknown;
    private static long heard;

    /** A press since the last look that may be over already: LWJGL keeps it for the next tick, but no longer calls the button down. */
    private static boolean quick(int button) {
        if (unknown) return false;
        try {
            if (waiting == null) { waiting = Mouse.class.getDeclaredField("readBuffer"); waiting.setAccessible(true); }
            ByteBuffer events = (ByteBuffer) waiting.get(null);
            boolean found = false;
            long newest = heard;
            // Button, state, x, y, wheel, time.
            for (int at = events.position(); at + EVENT <= events.limit(); at += EVENT) {
                long time = events.getLong(at + 14);
                if (time <= heard) continue;
                newest = Math.max(newest, time);
                found |= events.get(at) == button && events.get(at + 1) != 0;
            }
            heard = newest;
            return found;
        } catch (ReflectiveOperationException | RuntimeException other) {
            unknown = true;
            System.out.println("[ATW Feel] A click shorter than a frame counts as Minecraft has it: " + other);
            return false;
        }
    }

    static void ticked() {
        EntityPlayerSP me = Minecraft.getMinecraft().thePlayer;
        if (me != null) sentYaw = me.rotationYaw;
        pressed = null;
    }

    static void clear() { shown = before = pressed = null; }

    /** Before clickMouse: puts the player of the press under the crosshair if the tick would miss them. */
    public static void click() {
        real = null;
        Entity target = pressed;
        pressed = null;
        if (target == null || !Feel.on("press")) return;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            MovingObjectPosition over = mc.objectMouseOver;
            if (!(target instanceof EntityOtherPlayerMP) || target.isDead || over == null || over.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY
                    || !mc.playerController.gameIsSurvivalOrAdventure() || mc.thePlayer.isUsingItem()) return;
            Vec3 at = reach(mc, target, sentYaw, mc.thePlayer.rotationPitch);
            if (at == null) { lost++; return; }
            real = over;
            mc.objectMouseOver = new MovingObjectPosition(target, at);
            saved++;
        } catch (Throwable error) { Feel.failed("press", error); }
    }

    /** After clickMouse. */
    public static void clicked() {
        if (real == null) return;
        Minecraft.getMinecraft().objectMouseOver = real;
        real = null;
    }

    /** Where this direction meets the target, by the rules of EntityRenderer.getMouseOver, or null. */
    private static Vec3 reach(Minecraft mc, Entity target, float yaw, float pitch) {
        Vec3 eye = mc.thePlayer.getPositionEyes(1), look = look(yaw, pitch);
        Vec3 end = eye.addVector(look.xCoord * REACH, look.yCoord * REACH, look.zCoord * REACH);
        float border = target.getCollisionBorderSize();
        AxisAlignedBB box = target.getEntityBoundingBox().expand(border, border, border);
        MovingObjectPosition hit = box.calculateIntercept(eye, end);
        Vec3 at = box.isVecInside(eye) ? eye : hit == null ? null : hit.hitVec;
        if (at == null || eye.distanceTo(at) > REACH) return null;
        MovingObjectPosition wall = mc.theWorld.rayTraceBlocks(eye, at, false, false, true);
        return wall != null && wall.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK ? null : at;
    }

    static Vec3 look(float yaw, float pitch) {
        float turn = -yaw * 0.017453292F - (float) Math.PI, tilt = -pitch * 0.017453292F, flat = -MathHelper.cos(tilt);
        return new Vec3(MathHelper.sin(turn) * flat, MathHelper.sin(tilt), MathHelper.cos(turn) * flat);
    }
}
