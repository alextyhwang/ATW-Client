package com.atw.modern.feature;

import com.atw.modern.Config;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.link.LunarMap;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.old.Minecraft;
import com.atw.modern.old.Mouse;
import com.atw.optimalzone.map.MapMark;
import net.minecraft.client.player.LocalPlayer;

/** The big map with a pointer on it: a click makes a waypoint or opens one, a drag moves the map, the wheel zooms. As on 1.8.9. */
public final class MapScreen extends AtwScreen {
    private final Minimap map;
    private boolean held, dragged;
    private double gripX, gripY;

    MapScreen(Minimap map) {
        super("Map", null);
        this.map = map;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static double x() { return Mouse.x / Canvas.scale() - Canvas.width() / 2.0; }

    private static double y() { return Mouse.y / Canvas.scale() - Canvas.height() / 2.0; }

    @Override
    protected void paint() {
        if (!map.big) {
            close();
            return;
        }
        double x = x(), y = y();
        if (held && (dragged || Math.abs(x - gripX) + Math.abs(y - gripY) > 3)) {
            double[] from = map.under(gripX, gripY, 0), to = map.under(x, y, 0);
            // A cave's map is only as large as what the player can reach, and it is drawn around them.
            if (!map.indoors()) {
                map.panX += from[0] - to[0];
                map.panZ += from[1] - to[1];
            }
            dragged = true;
            gripX = x;
            gripY = y;
        }
        Canvas canvas = Minecraft.canvas;
        map.draw(canvas, map.partial, true);
        MapMark over = dragged ? null : map.waypointUnder(x, y);
        LocalPlayer me = Mc.mc().player;
        String text = over != null ? (over.name.isEmpty() ? "Waypoint" : over.name) + "  " + Math.round(Math.sqrt(me.distanceToSqr(over.x, over.y, over.z))) + "m" : LunarMap.canAdd() ? "Click to add a waypoint" : "";
        canvas.text(text, (Canvas.width() - Canvas.textWidth(text)) / 2, Math.min(Canvas.height() - 10, (int) map.bigBottom() + 5), over == null ? 0xFFC8C8D0 : 0xFFFFFFFF, true);
    }

    @Override
    protected boolean press(int button) {
        gripX = x();
        gripY = y();
        dragged = false;
        return held = button == 0 && map.onBig(gripX, gripY);
    }

    @Override
    protected void released() {
        if (!held) return;
        held = false;
        if (dragged) {
            dragged = false;
            return;
        }
        MapMark over = map.waypointUnder(gripX, gripY);
        map.pointing = over != null || LunarMap.canAdd();
        if (over != null) {
            LunarMap.edit(over);
            return;
        }
        if (!LunarMap.canAdd()) return;
        LocalPlayer me = Mc.mc().player;
        double up = 0, fromX = me.getX() + map.panX, fromZ = me.getZ() + map.panZ;
        double[] at = map.under(gripX, gripY, 0);
        // The angled map shows a place the higher up the higher it is, so its height is found step by step.
        for (int i = 0; i < 6 && !map.indoors(); i++) {
            int x = (int) Math.floor(fromX + at[0]), z = (int) Math.floor(fromZ + at[1]);
            up = (up + (Mc.loaded(x >> 4, z >> 4) ? Math.max(-64, Mc.surface(x, z) - me.getY()) : 0)) / (i == 0 ? 1 : 2);
            at = map.under(gripX, gripY, up);
        }
        LunarMap.add(Math.floor(fromX + at[0]) + 0.5, Math.round(me.getY() + up), Math.floor(fromZ + at[1]) + 0.5);
        map.forgetWaypoints();
    }

    private final com.atw.optimalzone.map.MapWheel wheel = new com.atw.optimalzone.map.MapWheel();

    @Override
    protected void wheel(int amount) {
        int step = wheel.step(amount, System.nanoTime());
        if (step != 0) map.zoom(step > 0 ? "in" : "out");
    }

    @Override
    protected boolean key(int code) {
        Config c = Config.get();
        if (code == 0) return false;
        if (code == c.keyBigMap) map.big = false;
        else if (code == c.keyZoomIn) map.zoom("in");
        else if (code == c.keyZoomOut) map.zoom("out");
        else if (code == c.keyZoomReset) {
            map.zoom("auto");
            map.panX = map.panZ = 0;
        } else if (code != c.keyMapPointer) return false;
        if (code == c.keyBigMap || code == c.keyMapPointer) close();
        return true;
    }

    @Override
    public void removed() {
        super.removed();
        held = false;
        map.forgetWaypoints();
    }
}
