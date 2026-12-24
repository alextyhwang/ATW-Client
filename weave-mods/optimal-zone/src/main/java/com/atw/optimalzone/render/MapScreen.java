package com.atw.optimalzone.render;

import com.atw.optimalzone.OverlayConfig;
import com.atw.optimalzone.lunar.LunarMap;
import com.atw.optimalzone.map.MapArt;
import com.atw.optimalzone.map.MapMark;
import com.atw.optimalzone.map.MapWheel;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.BlockPos;
import org.lwjgl.input.Mouse;

/** The big map with a pointer on it: a click makes a waypoint or opens one, a drag moves the map, the wheel zooms. */
final class MapScreen extends GuiScreen {
    private static final String HINT = "Click to add a waypoint";
    private final PlayerMinimapRenderer map;
    private final OverlayConfig keys;
    private boolean held, dragged;
    private float gripX, gripY;

    MapScreen(PlayerMinimapRenderer map, OverlayConfig keys) {
        this.map = map;
        this.keys = keys;
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    /** After Lunar's window for a waypoint, too. */
    @Override public void initGui() {
        held = map.pointing = false;
        map.forgetWaypoints();
    }

    private float x() { return (float) (Mouse.getX() * (double) width / mc.displayWidth) - width / 2F; }

    private float y() { return (float) (height - Mouse.getY() * (double) height / mc.displayHeight) - height / 2F; }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (mc.theWorld == null || !map.isExpandedMapOpen()) { mc.displayGuiScreen(null); return; }
        float x = x(), y = y();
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
        map.drawBig(partialTicks);
        MapMark over = dragged ? null : map.waypointUnder(x, y);
        float side = MapArt.bigSize(width, height);
        String text = over == null ? HINT : (over.name.isEmpty() ? "Waypoint" : over.name) + "  " + Math.round(Math.sqrt(mc.thePlayer.getDistanceSq(over.x, over.y, over.z))) + "m";
        drawCenteredString(fontRendererObj, text, width / 2, Math.min(height - 10, (int) ((height + side) / 2) + 5), over == null ? 0xFFC8C8D0 : 0xFFFFFFFF);
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        gripX = x();
        gripY = y();
        held = button == 0 && map.onBig(gripX, gripY);
        dragged = false;
    }

    @Override protected void mouseReleased(int mouseX, int mouseY, int button) {
        if (!held || button != 0) return;
        held = false;
        if (dragged) { dragged = false; return; }
        MapMark over = map.waypointUnder(gripX, gripY);
        map.pointing = true;
        if (over != null) { LunarMap.edit(over); return; }
        double feet = mc.thePlayer.posY, up = 0;
        double[] at = map.under(gripX, gripY, 0);
        // The angled map shows a place the higher up the higher it is, so its height is found step by step.
        for (int i = 0; i < 6 && !map.indoors(); i++) {
            BlockPos top = mc.theWorld.getTopSolidOrLiquidBlock(new BlockPos(mc.thePlayer.posX + map.panX + at[0], 0, mc.thePlayer.posZ + map.panZ + at[1]));
            up = (up + Math.max(-64, top.getY() - feet)) / (i == 0 ? 1 : 2);
            at = map.under(gripX, gripY, up);
        }
        LunarMap.add(Math.floor(mc.thePlayer.posX + map.panX + at[0]) + 0.5, Math.round(feet + up), Math.floor(mc.thePlayer.posZ + map.panZ + at[1]) + 0.5);
    }

    private final MapWheel wheel = new MapWheel();

    @Override public void handleMouseInput() {
        super.handleMouseInput();
        int step = wheel.step(Mouse.getEventDWheel(), System.nanoTime());
        if (step != 0) map.zoom(step > 0 ? "in" : "out");
    }

    @Override protected void keyTyped(char typed, int key) {
        if (key == 1 || key == keys.pointerKey) mc.displayGuiScreen(null);
        else if (key == keys.bigMapKey) {
            map.toggleExpandedMap();
            mc.displayGuiScreen(null);
        } else if (key == keys.zoomInKey) map.zoom("in");
        else if (key == keys.zoomOutKey) map.zoom("out");
        else if (key == keys.zoomResetKey) {
            map.zoom("auto");
            map.panX = map.panZ = 0;
        }
    }
}
