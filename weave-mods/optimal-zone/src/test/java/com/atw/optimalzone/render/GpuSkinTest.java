package com.atw.optimalzone.render;

import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.PositionTextureVertex;
import net.minecraft.client.model.TexturedQuad;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.FloatBuffer;

import static org.junit.jupiter.api.Assertions.*;

class GpuSkinTest {
    @Test void onlyTheDirectSuperCallCanClaimAndReportACompletedJoin() {
        SkinBatch.Join join = new SkinBatch.Join();
        assertFalse(join.claim());
        join.begin();
        assertTrue(join.claim());
        assertFalse(join.claim());
        join.begin();
        assertFalse(join.claim());
        assertFalse(join.end());
        join.complete();
        assertTrue(join.end());
        assertFalse(join.claim());
        join.begin();
        assertFalse(join.end()); // Biped was not instrumented.
        join.begin();
        assertTrue(join.claim());
        assertFalse(join.end()); // Failed join or exceptional exit.
        assertFalse(join.claim());
    }

    @Test void observationIsBoundToOnePlayerAndModelAndSuspendedDuringNestedPasses() {
        SkinBatch.Observation scope = new SkinBatch.Observation();
        Object model = new Object(), player = new Object();
        assertFalse(scope.matches(model, player));
        scope.begin(model, player);
        assertTrue(scope.matches(model, player));
        assertFalse(scope.matches(model, new Object()));
        assertFalse(scope.matches(new Object(), player));
        scope.begin(model, player);
        assertFalse(scope.matches(model, player));
        scope.end();
        assertTrue(scope.matches(model, player));
        scope.end();
        assertFalse(scope.matches(model, player));
    }

    @Test void keepsBothWidthsAndGroupsIndependentAndRejectsChangedGeometry() throws Exception {
        GpuSkin gpu = new GpuSkin(false);
        Field selected = GpuSkin.class.getDeclaredField("mesh");
        selected.setAccessible(true);
        for (boolean slim : new boolean[]{false, true}) {
            ModelPlayer m = new ModelPlayer(0, slim);
            for (int group = 0; group < 3; group++) {
                boolean wear = group == 1, joined = group == 2;
                ModelRenderer[] parts = wear
                        ? new ModelRenderer[]{m.bipedLeftLegwear, m.bipedRightLegwear, m.bipedLeftArmwear,
                                m.bipedRightArmwear, m.bipedBodyWear}
                        : new ModelRenderer[]{m.bipedHead, m.bipedBody, m.bipedRightArm, m.bipedLeftArm,
                                m.bipedRightLeg, m.bipedLeftLeg, m.bipedHeadwear};
                if (joined) parts = new ModelRenderer[]{m.bipedHead, m.bipedBody, m.bipedRightArm, m.bipedLeftArm,
                        m.bipedRightLeg, m.bipedLeftLeg, m.bipedHeadwear, m.bipedLeftLegwear, m.bipedRightLegwear,
                        m.bipedLeftArmwear, m.bipedRightArmwear, m.bipedBodyWear};
                assertTrue(gpu.select(m, wear, joined));
                GpuSkin.Mesh mesh = (GpuSkin.Mesh) selected.get(gpu);
                assertNull(mesh.model);
                assertEquals(parts.length * 24, mesh.count);
                for (ModelRenderer part : parts) {
                    assertTrue(gpu.append(part, StencilBatch.faces(part, false), 1 / 16f));
                }
                FloatBuffer data = mesh.vertices.duplicate().flip();
                assertEquals(parts.length * 24 * 8, data.remaining());
                for (ModelRenderer part : parts) {
                    for (TexturedQuad face : StencilBatch.faces(part, false)) {
                        for (PositionTextureVertex v : face.vertexPositions) {
                            assertEquals((float)v.vector3D.xCoord / 16, data.get());
                            assertEquals((float)v.vector3D.yCoord / 16, data.get());
                            assertEquals((float)v.vector3D.zCoord / 16, data.get());
                            assertEquals(v.texturePositionX, data.get());
                            assertEquals(v.texturePositionY, data.get());
                            float x = data.get(), y = data.get(), z = data.get();
                            assertEquals(1f, x*x + y*y + z*z, 1e-6f);
                        }
                    }
                }
                mesh.model = m; // Simulate a successful upload without an OpenGL context.
                assertTrue(gpu.select(m, wear, joined));
                parts[0].rotateAngleY = .2f;
                TexturedQuad[] faces = StencilBatch.faces(parts[0], false);
                assertTrue(gpu.append(parts[0], faces, 1 / 16f));
                assertEquals(0, mesh.vertices.position());
                PositionTextureVertex v = faces[0].vertexPositions[0];
                faces[0].vertexPositions[0] = v.setTexturePosition(v.texturePositionX + .1f, v.texturePositionY);
                assertTrue(gpu.select(m, wear, joined));
                assertFalse(gpu.append(parts[0], faces, 1 / 16f));
                faces[0].vertexPositions[0] = v;
                assertTrue(gpu.select(m, wear, joined));
                assertFalse(gpu.append(parts[1], StencilBatch.faces(parts[1], false), 1 / 16f));
            }
        }
        assertFalse(gpu.select(new ModelPlayer(0, false), false, false));
    }
}
