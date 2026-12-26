package com.atw.modern.feature;

import com.atw.modern.Config;
import com.atw.modern.game.Batch;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.game.View;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;

/** A small mark on the part of the nearest enemy's hitbox that is closest to the eye. */
public final class OptimalZone {
    private static final double RANGE = 8, VIEW = 45, SMOOTH = 0.35, INSET = 0.05;
    private static int targetId = -1;
    private static Vec3 smooth;

    /** All lines of a frame, so that they are one draw. */
    private static final Batch LINES = new Batch();

    private OptimalZone() {}

    static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    static Vec3 closest(AbstractClientPlayer p, Vec3 eye, float partial) {
        Vec3 feet = Mc.at(p, partial);
        double half = p.getBbWidth() / 2 - INSET;
        return new Vec3(clamp(eye.x, feet.x - half, feet.x + half), clamp(eye.y, feet.y + INSET, feet.y + p.getBbHeight() - INSET),
                clamp(eye.z, feet.z - half, feet.z + half));
    }

    static AbstractClientPlayer target(View view, float partial) {
        AbstractClientPlayer best = null;
        double least = VIEW;
        for (AbstractClientPlayer p : Mc.others()) {
            if (!p.isAlive() || p.isInvisible() || !Outline.real(p) || p.distanceToSqr(Mc.mc().player) > RANGE * RANGE) continue;
            double angle = view.degreesFromCentre(closest(p, view.eye(), partial));
            if (angle > least || !Mc.sees(view.eye(), Mc.at(p, partial).add(0, p.getBbHeight() / 2, 0))) continue;
            least = angle;
            best = p;
        }
        return best;
    }

    public static void draw(Canvas canvas, View view, float partial) {
        AbstractClientPlayer p = Config.get().optimalZone ? target(view, partial) : null;
        if (p == null) {
            targetId = -1;
            return;
        }
        Vec3 want = closest(p, view.eye(), partial);
        smooth = targetId == p.getId() && smooth != null ? smooth.add(want.subtract(smooth).scale(SMOOTH)) : want;
        targetId = p.getId();
        LINES.clear();
        double[] at = view.at(smooth);
        if (at == null) return;
        double r = clamp(view.size(at[2]) * 0.09, 2, 14);
        boolean inside = Math.hypot(at[0] - Canvas.width() / 2.0, at[1] - Canvas.height() / 2.0) < r;
        int fill = inside ? 0xA050FF70 : 0x5050FF70, edge = 0xFF1FE04A;
        LINES.line(at[0] - r, at[1], at[0] + r, at[1], r * 2, fill);
        for (int s = -1; s <= 1; s += 2) {
            LINES.line(at[0] - r, at[1] + s * r, at[0] + r, at[1] + s * r, 1, edge);
            LINES.line(at[0] + s * r, at[1] - r, at[0] + s * r, at[1] + r, 1, edge);
        }
        canvas.draw(LINES, null);
    }
}
