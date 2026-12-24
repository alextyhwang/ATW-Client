package com.atw.feel;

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
        boolean now = button >= 0 && button < 16 && Mouse.isCreated() && Mouse.isButtonDown(button);
        if (now && !down) pressed = shown != null ? shown : before;
        down = now;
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
