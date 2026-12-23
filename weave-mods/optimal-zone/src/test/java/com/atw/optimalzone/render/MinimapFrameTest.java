package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.map.MapZoom;
import com.atw.optimalzone.map.MinimapCircle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.init.Bootstrap;
import net.minecraft.util.Timer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.atw.optimalzone.render.PlayerMinimapRenderer.cameraYaw;
import static com.atw.optimalzone.render.PlayerMinimapRenderer.framePartialTicks;
import static com.atw.optimalzone.render.TrajectoryPreparationParityTest.allocate;
import static com.atw.optimalzone.render.TrajectoryPreparationParityTest.put;
import static org.junit.jupiter.api.Assertions.*;

class MinimapFrameTest {
    private Minecraft mc;
    private Entity camera;

    @Test void manualZoomStartsAtTheCurrentTierAndResetRestoresBothMaps() {
        MapZoom zoom = new MapZoom();
        assertEquals(1.5, zoom.normalScale(1.5));
        zoom.change("in", false, 1.0);
        assertEquals(0.75, zoom.normalScale(1.5));
        zoom.change("in", true, 1.5);
        assertEquals(1.5, zoom.expandedScale());
        for (int i = 0; i < 8; i++) zoom.change("in", false, 0.75);
        assertEquals(0.5, zoom.normalScale(1.5));
        for (int i = 0; i < 8; i++) zoom.change("out", false, 0.75);
        assertEquals(1.5, zoom.normalScale(0.75));
        zoom.change("auto", true, 1.0);
        assertEquals(2.0, zoom.expandedScale());
        assertEquals(0.75, zoom.normalScale(0.75));
        assertEquals(1.5, zoom.normalScale(1.5));
    }

    @BeforeAll static void bootstrap() {
        Bootstrap.register();
    }

    @BeforeEach void createCamera() throws Exception {
        mc = allocate(Minecraft.class);
        mc.gameSettings = allocate(GameSettings.class);
        mc.thePlayer = allocate(EntityPlayerSP.class);
        camera = allocate(EntityPlayerSP.class);
        put(mc, Minecraft.class, "renderViewEntity", camera);
    }

    @Test void mouseFlicksAndStopsAreVisibleAtEveryFrameEvenWithinOneTick() {
        // Use the game's actual input method, including its adjustment of prevRotationYaw.
        for (float mouseDelta : new float[]{60, 5, -1200, 2800, -5, 0, 0}) {
            camera.setAngles(mouseDelta, 0);
            for (float partial : new float[]{0, 0.01F, 0.5F, 0.99F, 1}) {
                assertEquals(camera.rotationYaw, cameraYaw(mc, partial), 0.0001F);
            }
        }
    }

    @Test void crossingEitherYawBoundaryFollowsTheLiveCamera() {
        for (int sign : new int[]{1, -1}) {
            camera.prevRotationYaw = camera.rotationYaw = sign * 179;
            assertEquals(sign * 179, cameraYaw(mc, 0.25F));
            camera.setAngles(sign * 20, 0);
            assertEquals(sign * 182, cameraYaw(mc, 0.5F));
            camera.prevRotationYaw = camera.rotationYaw = sign * -178;
            assertEquals(sign * -178, cameraYaw(mc, 0.75F));
        }
    }

    @Test void timerDrivesBothWorldInterpolationAndLiveMouseDelta() throws Exception {
        mc.timer = allocate(Timer.class);
        camera.prevRotationYaw = 50;
        camera.rotationYaw = 90;
        mc.timer.renderPartialTicks = 0.25F;
        camera.setAngles(100, 0);
        float partial = framePartialTicks(mc, 0.9F);
        assertEquals(0.25F, partial);
        assertEquals(75, cameraYaw(mc, partial));
        assertEquals(11, OptimalZoneMod.interpolate(10, 14, partial));
        assertEquals(partial, framePartialTicks(mc, 0.1F), "frozen timer");
        mc.timer.renderPartialTicks = 0;
        assertEquals(0, framePartialTicks(mc, 0.9F));
        mc.timer = null;
        assertEquals(0.8F, framePartialTicks(mc, 0.8F));
        assertEquals(0, framePartialTicks(mc, -1));
        assertEquals(1, framePartialTicks(mc, 2));
    }

    @Test void frontViewReversesHeadingAndNullViewFallsBackToLocalPlayer() throws Exception {
        camera.prevRotationYaw = camera.rotationYaw = 70;
        mc.gameSettings.thirdPersonView = 2;
        assertEquals(250, cameraYaw(mc, 0.6F));
        mc.gameSettings.thirdPersonView = 1;
        put(mc, Minecraft.class, "renderViewEntity", null);
        mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYaw = -15;
        assertEquals(-15, cameraYaw(mc, 0.6F));
    }

    @Test void worldChangeSkipsOldSnapshotsAndHasNoPreviousHeading() throws Exception {
        Minecraft original = Minecraft.getMinecraft();
        try {
            put(null, Minecraft.class, "theMinecraft", mc);
            PlayerMinimapRenderer renderer = new PlayerMinimapRenderer(new OptimalZoneMod(), null);
            mc.theWorld = allocate(WorldClient.class);
            put(renderer, PlayerMinimapRenderer.class, "tickWorld", mc.theWorld);
            camera.setAngles(1000, 0);
            assertEquals(150, cameraYaw(mc, 0.75F));
            mc.theWorld = allocate(WorldClient.class);
            put(mc, Minecraft.class, "renderViewEntity", mc.thePlayer);
            mc.thePlayer.setAngles(-500, 0);
            renderer.render(null); // Must exit before touching the HUD event or GL.
            assertEquals(-75, cameraYaw(mc, 0.75F));
        } finally {
            put(null, Minecraft.class, "theMinecraft", original);
        }
    }

    @Test void precomputedRingClosesExactly() {
        for (int i = 0; i < MinimapCircle.SEGMENTS; i++) {
            double angle = 2 * Math.PI * i / MinimapCircle.SEGMENTS;
            assertEquals(Math.cos(angle), MinimapCircle.x(i), 1e-7);
            assertEquals(Math.sin(angle), MinimapCircle.y(i), 1e-7);
        }
        assertEquals(MinimapCircle.x(0), MinimapCircle.x(MinimapCircle.SEGMENTS));
        assertEquals(MinimapCircle.y(0), MinimapCircle.y(MinimapCircle.SEGMENTS));
    }
}
