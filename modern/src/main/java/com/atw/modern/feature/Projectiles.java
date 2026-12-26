package com.atw.modern.feature;

import com.atw.modern.Config;
import com.atw.modern.game.Batch;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.game.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Where a drawn bow or a held ender pearl would land. */
public final class Projectiles {
    private static final int STEPS = 200;

    /** All lines of a frame, so that they are one draw. */
    private static final Batch LINES = new Batch();

    private Projectiles() {}

    static final class Path {
        final List<Vec3> points = new ArrayList<>();
        boolean block;
        AbstractClientPlayer player;
    }

    public static Path path(float partial) {
        LocalPlayer me = Mc.mc().player;
        ItemStack held = me.getMainHandItem();
        double speed, gravity;
        if (held.getItem() == Items.BOW) {
            if (!me.isUsingItem()) return null;
            double pull = me.getTicksUsingItem() / 20.0;
            pull = Math.min(1, (pull * pull + pull * 2) / 3);
            if (pull < 0.1) return null;
            speed = pull * 3;
            gravity = 0.05;
        } else if (held.getItem() == Items.ENDER_PEARL) {
            speed = 1.5;
            gravity = 0.03;
        } else {
            return null;
        }
        double yaw = Math.toRadians(Mc.bodyYaw(me)), pitch = Math.toRadians(Mc.bodyPitch(me));
        Vec3 at = Mc.at(me, partial).add(-Math.cos(yaw) * 0.16, me.getEyeHeight() - 0.1, -Math.sin(yaw) * 0.16);
        Vec3 move = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)).scale(speed);
        Path path = new Path();
        path.points.add(at);
        List<AbstractClientPlayer> others = Mc.others();
        for (int i = 0; i < STEPS; i++) {
            Vec3 next = at.add(move);
            HitResult block = Mc.ray(at, next);
            boolean hit = block.getType() != HitResult.Type.MISS;
            Vec3 end = hit ? block.getLocation() : next;
            for (AbstractClientPlayer p : others) {
                if (!p.isAlive() || !Outline.real(p)) continue;
                Vec3 feet = Mc.at(p, partial);
                double half = p.getBbWidth() / 2 + 0.3;
                AABB box = new AABB(feet.x - half, feet.y - 0.3, feet.z - half, feet.x + half, feet.y + p.getBbHeight() + 0.3, feet.z + half);
                Optional<Vec3> touch = box.contains(at) ? Optional.of(at) : box.clip(at, end);
                if (touch.isPresent()) {
                    end = touch.get();
                    path.player = p;
                }
            }
            path.points.add(end);
            if (path.player != null || hit) {
                path.block = path.player == null;
                return path;
            }
            at = next;
            if (at.y < Mc.bottom() - 32) return path;
            move = new Vec3(move.x * 0.99, move.y * 0.99 - gravity, move.z * 0.99);
        }
        return path;
    }

    public static void draw(Canvas canvas, View view, float partial) {
        if (!Config.get().projectiles) return;
        Path path = path(partial);
        if (path == null || path.points.size() < 2) return;
        LINES.clear();
        double[] last = null;
        int n = path.points.size();
        for (int i = 0; i < n; i++) {
            double[] p = view.at(path.points.get(i));
            // The first step starts beside the eye, where it would cross the whole screen.
            if (p != null && last != null && i > 1) {
                double far = Math.min(1, p[2] / 60);
                LINES.line(last[0], last[1], p[0], p[1], 1.3, 0xE0000000 | gradient(far));
            }
            last = p;
        }
        if (last == null || !path.block && path.player == null) {
            canvas.draw(LINES, null);
            return;
        }
        int color = path.player != null ? 0xFFFF4040 : 0xFFFFFFFF;
        double r = Math.max(2, Math.min(9, view.size(last[2]) * 0.25));
        LINES.line(last[0] - r, last[1], last[0] + r, last[1], 1.4, color);
        LINES.line(last[0], last[1] - r, last[0], last[1] + r, 1.4, color);
        canvas.draw(LINES, null);
    }

    /** Cool near the player, through yellow, to warm far away. */
    private static int gradient(double t) {
        return t < 0.5 ? mix(0x46D7FF, 0xFFE14A, t * 2) : mix(0xFFE14A, 0xFF5A36, t * 2 - 1);
    }

    static int mix(int a, int b, double t) {
        int r = (int) ((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
        int g = (int) ((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
        return r << 16 | g << 8 | (int) ((a & 255) * (1 - t) + (b & 255) * t);
    }
}
