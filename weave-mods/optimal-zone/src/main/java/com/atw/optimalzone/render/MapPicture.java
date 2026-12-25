package com.atw.optimalzone.render;

import com.atw.optimalzone.map.DioramaShader;
import com.atw.optimalzone.map.MinimapCircle;
import com.atw.optimalzone.map.TerrainCache;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * The map's 3D ground, kept as a picture. For each pixel its shader walks over some fifty places, which cost the Mac's chip as much as motion blur over the whole screen. So it runs only
 * when the ground looks different, and right before the world, where a pass of its own splits no other. All other frames lay the picture over the map, moved along with the player.
 */
final class MapPicture {
    /** Can change while the game runs. */
    static boolean on = Boolean.parseBoolean(System.getProperty("atw.map.picture", "true"));
    /** Pixels around the map that are drawn too, so that a turn or a step does not show an edge. */
    static final int MARGIN = 8;
    /** Nanoseconds: how long a picture is good that is only moved, how long one in which high things are off by more than OFF pixels, and after which time the place on the screen is asked again. */
    private static final long GOOD = 16_000_000, OFF_GOOD = 8_000_000, ASK = 50_000_000;
    private static final double OFF = 0.75;
    private static final int BOUND = 0x8CA6;

    /** How often one was drawn, for the test mod. */
    static int made;

    private final FloatBuffer model = BufferUtils.createFloatBuffer(16), lens = BufferUtils.createFloatBuffer(16);
    private final IntBuffer window = BufferUtils.createIntBuffer(16);
    private final float[] numbers = new float[12];
    private final double[] at = new double[2];
    private int frame, texture, width, height;
    private boolean broken;

    // Where the map was painted last: a map pixel's place on the screen is scale * place + move, from the top left.
    private double scaleX, scaleY, moveX, moveY;
    private float centerX, centerY, radius;
    private boolean round, asked, straight;
    private long looked;

    // What the picture shows.
    private MapPose kept;
    private TerrainCache shown;
    private int left, top, changes;
    private double sunk, opening;
    private long drawn;

    void forget() { kept = null; asked = false; }

    /** Lays the picture over the map. False when there is none that fits: then the shader draws as always. */
    boolean lay(MapBatch pen, TerrainCache cache, MapPose now, boolean round, float centerX, float centerY, float radius) {
        if (!on || broken) return false;
        boolean same = place(round, centerX, centerY, radius);
        asked = straight;
        if (!same || kept == null || shown != cache || kept.view() != now.view() || !inside(now)) return false;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        // Three points say where all others are.
        now.on(kept, 0, 0, at);
        double x = at[0], y = at[1];
        now.on(kept, radius, 0, at);
        double xx = (at[0] - x) / radius, yx = (at[1] - y) / radius;
        now.on(kept, 0, radius, at);
        double xy = (at[0] - x) / radius, yy = (at[1] - y) / radius;
        if (round) corner(pen, 0, 0, x, y);
        for (int i = 0; i <= (round ? MinimapCircle.SEGMENTS : 3); i++) {
            float mapX = round ? MinimapCircle.x(i) * radius : i == 0 || i == 3 ? -radius : radius, mapY = round ? MinimapCircle.y(i) * radius : i < 2 ? radius : -radius;
            corner(pen, mapX, mapY, x + xx * mapX + xy * mapY, y + yx * mapX + yy * mapY);
        }
        pen.draw(GL11.GL_TRIANGLE_FAN);
        return true;
    }

    private void corner(MapBatch pen, float mapX, float mapY, double x, double y) {
        pen.corner(centerX + mapX, centerY + mapY, (float) (((centerX + x) * scaleX + moveX - left) / width), (float) (1 - ((centerY + y) * scaleY + moveY - top) / height), -1);
    }

    /** Whether the picture reaches everywhere on the map as seen from now. */
    private boolean inside(MapPose now) {
        double far = round ? radius * Math.sqrt(0.5) : radius;
        for (int i = 0; i < (round ? 8 : 4); i++) {
            double x = i < 4 ? (i & 1) == 0 ? -far : far : i == 4 ? -radius : i == 5 ? radius : 0, y = i < 4 ? (i & 2) == 0 ? -far : far : i == 6 ? -radius : i == 7 ? radius : 0;
            now.on(kept, x, y, at);
            if (Math.abs(at[0]) > radius + (MARGIN - 1) / scaleX || Math.abs(at[1]) > radius + (MARGIN - 1) / scaleY) return false;
        }
        return true;
    }

    /** Notes where the map is on the screen. False when that is new. */
    private boolean place(boolean round, float centerX, float centerY, float radius) {
        long now = System.nanoTime();
        boolean same = straight && round == this.round && centerX == this.centerX && centerY == this.centerY && radius == this.radius;
        if (same && now - looked < ASK) return true;
        looked = now;
        this.round = round;
        this.centerX = centerX;
        this.centerY = centerY;
        this.radius = radius;
        model.clear();
        lens.clear();
        window.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, model);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, lens);
        GL11.glGetInteger(GL11.GL_VIEWPORT, window);
        double halfX = window.get(2) / 2.0, halfY = window.get(3) / 2.0;
        double sx = model.get(0) * lens.get(0) * halfX, sy = -model.get(5) * lens.get(5) * halfY;
        double mx = (model.get(12) * lens.get(0) + lens.get(12) + 1) * halfX, my = (1 - model.get(13) * lens.get(5) - lens.get(13)) * halfY;
        straight = sx > 0 && sy > 0 && model.get(1) == 0 && model.get(4) == 0 && lens.get(1) == 0 && lens.get(4) == 0 && model.get(15) == 1 && lens.get(15) == 1;
        if (same && sx == scaleX && sy == scaleY && mx == moveX && my == moveY) return true;
        scaleX = sx;
        scaleY = sy;
        moveX = mx;
        moveY = my;
        kept = null;
        return false;
    }

    /** Whether the map was painted since the last time this was asked. */
    boolean asked() {
        boolean before = asked && on;
        asked = false;
        return before;
    }

    /** Before the world: draws the picture anew if it would look different by now. changes counts what was sent to the ground's textures. */
    void renew(MapBatch pen, DioramaShader shader, TerrainCache wanted, int surface, int under, MapPose now, float partial, int changes) {
        long time = System.nanoTime();
        wanted.look(now.view(), now.x(), now.feet(), now.z(), partial, now.sin(), now.cos(), numbers);
        double sunk = now.feet() - numbers[2];
        if (kept != null && shown == wanted && kept.view() == now.view() && changes == this.changes && Math.abs(sunk - this.sunk) < 0.001 && numbers[11] == opening && inside(now)) {
            if (now.equals(kept)) return;
            double high = Math.max(Math.abs(numbers[4]), Math.abs(numbers[5])) / Math.max(1e-6, numbers[3]);
            if (time - drawn < (now.off(kept, high) * scaleY > OFF ? OFF_GOOD : GOOD)) return;
        }
        int bound = GL11.glGetInteger(BOUND);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TRANSFORM_BIT | GL11.GL_VIEWPORT_BIT);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        try {
            OpenGlHelper.setActiveTexture(OpenGlHelper.defaultTexUnit);
            left = (int) Math.floor((centerX - radius) * scaleX + moveX) - MARGIN;
            top = (int) Math.floor((centerY - radius) * scaleY + moveY) - MARGIN;
            if (!room((int) Math.ceil((centerX + radius) * scaleX + moveX) + MARGIN - left, (int) Math.ceil((centerY + radius) * scaleY + moveY) + MARGIN - top)) return;
            OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, frame);
            GL11.glViewport(0, 0, width, height);
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glLoadIdentity();
            GL11.glOrtho(left, left + width, top + height, top, -1, 1);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glLoadIdentity();
            for (int off : new int[]{GL11.GL_BLEND, GL11.GL_ALPHA_TEST, GL11.GL_DEPTH_TEST, GL11.GL_CULL_FACE, GL11.GL_SCISSOR_TEST, GL11.GL_STENCIL_TEST, GL11.GL_FOG, GL11.GL_LIGHTING}) GL11.glDisable(off);
            GL11.glColorMask(true, true, true, true);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, surface);
            if (!shader.begin(wanted, under, now.view(), now.x(), now.feet(), now.z(), partial, now.sin(), now.cos())) return;
            try {
                pen.clear();
                for (int i = 0; i < 4; i++) {
                    int x = i == 0 || i == 3 ? left : left + width, y = i < 2 ? top + height : top;
                    float mapX = (float) ((x - moveX) / scaleX - centerX), mapY = (float) ((y - moveY) / scaleY - centerY);
                    pen.corner(x, y, wanted.textureX(now.view(), mapX, mapY, now.x(), now.sin(), now.cos(), now.blocks()) / TerrainCache.SIZE,
                            wanted.textureY(now.view(), mapX, mapY, now.z(), now.sin(), now.cos(), now.blocks()) / TerrainCache.SIZE, -1);
                }
                pen.draw(GL11.GL_QUADS);
            } finally { shader.end(); }
            made++;
            kept = now;
            shown = wanted;
            this.changes = changes;
            this.sunk = sunk;
            opening = numbers[11];
            drawn = time;
        } finally {
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPopMatrix();
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            GL11.glPopMatrix();
            GL11.glPopAttrib();
            OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, bound);
        }
    }

    private boolean room(int w, int h) {
        if (w == width && h == height) return true;
        kept = null;
        if (frame == 0) {
            frame = OpenGlHelper.glGenFramebuffers();
            texture = GL11.glGenTextures();
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, frame);
        OpenGlHelper.glFramebufferTexture2D(OpenGlHelper.GL_FRAMEBUFFER, OpenGlHelper.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
        width = w;
        height = h;
        broken = OpenGlHelper.glCheckFramebufferStatus(OpenGlHelper.GL_FRAMEBUFFER) != OpenGlHelper.GL_FRAMEBUFFER_COMPLETE;
        return !broken;
    }
}
