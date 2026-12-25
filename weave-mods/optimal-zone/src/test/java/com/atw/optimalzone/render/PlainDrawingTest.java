package com.atw.optimalzone.render;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.FloatBuffer;
import java.util.Random;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import org.junit.jupiter.api.Test;

/** What OpenGL 2.1 gets, without a graphics card. */
class PlainDrawingTest {
    /** The arithmetic of GpuSkin's plain shader, written as it stands there, against the pose the processor's paths use. */
    @Test void theShaderTurnsAPartAsModelRendererDoes() {
        Random random = new Random(7);
        ModelRenderer part = new ModelRenderer(new ModelBiped());
        PartPose pose = new PartPose();
        for (int round = 0; round < 500; round++) {
            part.rotateAngleX = random.nextFloat() * 6 - 3;
            part.rotateAngleY = random.nextFloat() * 6 - 3;
            part.rotateAngleZ = random.nextFloat() * 6 - 3;
            part.rotationPointX = random.nextFloat() * 10 - 5;
            part.rotationPointY = random.nextFloat() * 10 - 5;
            part.rotationPointZ = random.nextFloat() * 10 - 5;
            part.offsetX = random.nextFloat();
            part.offsetZ = random.nextFloat();
            FloatBuffer rows = FloatBuffer.allocate(12);
            GpuSkin.writePose(rows, part, 0.0625f, 0.2f);
            float[] r = rows.array(), at = {random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f};
            float tw = r[3], ax = r[4], ay = r[5], az = r[6], aw = r[7], bx = r[8];
            float[] x = {ax * az, tw * az, -ay}, down = {ax * ay, tw * ay, az};
            float[] y = {-tw * bx + down[0] * aw, ax * bx + down[1] * aw, down[2] * aw}, z = {tw * aw + down[0] * bx, -ax * aw + down[1] * bx, down[2] * bx};
            pose.set(part, 0.2f, 0.0625f);
            float[][] rowsOfPose = {{pose.xx, pose.xy, pose.xz, pose.x}, {pose.yx, pose.yy, pose.yz, pose.y}, {pose.zx, pose.zy, pose.zz, pose.z}};
            for (int i = 0; i < 3; i++) {
                float shader = x[i] * at[0] + y[i] * at[1] + z[i] * at[2] + r[i] + r[9 + i];
                float[] row = rowsOfPose[i];
                assertEquals(row[0] * at[0] + row[1] * at[1] + row[2] * at[2] + row[3], shader, 1e-5);
            }
        }
    }

    @Test void everyCornerSaysItsPart() {
        FloatBuffer corners = FloatBuffer.allocate(12 * 24 * 8);
        while (corners.hasRemaining()) corners.put(corners.position());
        corners.flip();
        FloatBuffer out = GpuSkin.withParts(corners);
        assertEquals(12 * 24 * 9, out.remaining());
        for (int corner = 0; corner < 12 * 24; corner++) {
            assertEquals(corner / 24 * 3, out.get(corner * 9 + 3));
            for (int i = 0; i < 8; i++) assertEquals(corner * 8 + i, out.get(corner * 9 + (i < 3 ? i : i + 1)));
        }
    }

    private static float[] eye(double yaw) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        return new float[]{c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0, 0, 0, 0, 1};
    }

    private static float[] lens(double height, double aspect) {
        double f = 1 / Math.tan(height / 2), near = 0.05, far = 400;
        return new float[]{(float) (f / aspect), 0, 0, 0, 0, (float) f, 0, 0, 0, 0, (float) ((far + near) / (near - far)), -1, 0, 0, (float) (2 * far * near / (near - far)), 0};
    }

    /** No corner of what is colored may lie outside of what is cleared, or marks of one player would color the next. */
    @Test void theClearedAreaHoldsTheWholePlayer() {
        Random random = new Random(3);
        int[] screen = {0, 0, 2400, 1560}, area = new int[4];
        int found = 0;
        for (int round = 0; round < 2000; round++) {
            float[] model = eye(random.nextDouble() * 6), lens = lens(1.2, 2400 / 1560.0);
            float x = random.nextFloat() * 40 - 20, y = random.nextFloat() * 10 - 5, z = random.nextFloat() * 40 - 20;
            if (!StencilArea.area(model, lens, screen, x, y, z, area)) continue;
            found++;
            assertTrue(area[2] >= 0 && area[3] >= 0 && area[0] >= 0 && area[1] >= 0 && area[0] + area[2] <= 2400 && area[1] + area[3] <= 1560);
            for (int i = 0; i < 30; i++) {
                float a = x + random.nextFloat() * 2.5f - 1.25f, b = y - 0.4f + random.nextFloat() * 2.8f, c = z + random.nextFloat() * 2.5f - 1.25f;
                float ex = model[0] * a + model[8] * c, ez = model[2] * a + model[10] * c, w = -ez;
                double px = (lens[0] * ex / w + 1) / 2 * 2400, py = (lens[5] * b / w + 1) / 2 * 1560;
                if (px < 0 || py < 0 || px >= 2400 || py >= 1560) continue;
                assertTrue(px >= area[0] && px <= area[0] + area[2] && py >= area[1] && py <= area[1] + area[3], px + " " + py);
            }
        }
        assertTrue(found > 500);
    }

    @Test void aPlayerAroundTheEyeIsClearedEverywhere() {
        assertFalse(StencilArea.area(eye(0), lens(1.2, 1.5), new int[]{0, 0, 100, 100}, 0, -1, 0, new int[4]));
    }

    @Test void onlyAMacThatAskedGetsIt() {
        assertTrue(RenderOptions.mac("Mac OS X", "true"));
        assertTrue(RenderOptions.mac("Mac OS X", "update,players"));
        assertFalse(RenderOptions.mac("Mac OS X", ""));
        assertFalse(RenderOptions.mac("Mac OS X", "update"));
        assertFalse(RenderOptions.mac("Windows 11", "true"));
    }
}
