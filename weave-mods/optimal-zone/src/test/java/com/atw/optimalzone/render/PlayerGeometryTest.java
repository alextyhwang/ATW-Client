package com.atw.optimalzone.render;

import net.minecraft.client.model.*;
import net.minecraft.util.Vec3;
import org.junit.jupiter.api.Test;

import java.nio.FloatBuffer;
import static org.junit.jupiter.api.Assertions.*;

class PlayerGeometryTest {
    @Test void gpuMeshReusesOnlyUnchangedGeometryAndUpdatesPose() throws Exception {
        GpuStencil gpu = new GpuStencil();
        var rowField = GpuStencil.class.getDeclaredField("rows");
        rowField.setAccessible(true);
        var vertexField = GpuStencil.class.getDeclaredField("vertices");
        vertexField.setAccessible(true);
        for (boolean slim : new boolean[]{false, true}) {
            ModelPlayer m = new ModelPlayer(0, slim);
            GpuStencil.Mesh mesh = new GpuStencil.Mesh();
            assertTrue(gpu.prepare(m, 0, 1/16F, mesh));
            FloatBuffer vertices = (FloatBuffer)vertexField.get(gpu);
            FloatBuffer rows = (FloatBuffer)rowField.get(gpu);
            assertEquals(12 * 24 * 4, vertices.remaining());
            assertEquals(576, rows.remaining() * Float.BYTES);
            for (int i = 0; i < 288; i++) {
                assertEquals((float)mesh.positions[i].xCoord / 16, vertices.get(i*4));
                assertEquals((i / 24) * 3F, vertices.get(i*4+3));
            }
            mesh.model = m;
            m.bipedHead.rotationPointY = 2;
            assertTrue(gpu.prepare(m, .2F, 1/16F, mesh));
            assertEquals(.325F, rows.get(7), 1e-6);
            assertEquals(0, vertices.remaining());
            assertFalse(gpu.prepare(new ModelPlayer(0, slim), 0, 1/16F, mesh));
            m.bipedHead.cubeList.get(0).quadList[0].vertexPositions[0].vector3D = new Vec3(1,2,3);
            assertFalse(gpu.prepare(m, 0, 1/16F, mesh));
        }
    }

    @Test void widthCacheRequiresEqualInputFontAndTick() {
        LabelWidths cache = new LabelWidths();
        Object font = new Object();
        assertEquals(-1, cache.get("Aa", font, 1));
        cache.put("Aa", 19.5F);
        assertEquals(19.5F, cache.get(new String("Aa"), font, 1));
        assertEquals(-1, cache.get("BB", font, 1)); // same hash
        assertEquals(-1, cache.get("Aa", new Object(), 1));
        cache.put("Aa", 12);
        assertEquals(-1, cache.get("Aa", font, 2));
        cache.put("Aa", Float.NaN);
        assertEquals(-1, cache.get("Aa", font, 2));
    }

    @Test void gpuRowsAndSkinStreamMatchReferenceForInflatedAndMirroredParts() {
        for (boolean slim : new boolean[]{true, false}) {
            ModelPlayer m = new ModelPlayer(0, slim);
            for (ModelRenderer part : new ModelRenderer[]{m.bipedHeadwear, m.bipedLeftArm, m.bipedRightArmwear,
                    m.bipedLeftLegwear, m.bipedBody}) {
                PartPose pose = new PartPose();
                pose.set(.17F, -.23F, .42F, -.56F, .78F, -.18F);
                FloatBuffer rows = FloatBuffer.allocate(12);
                pose.write(rows);
                for (TexturedQuad face : part.cubeList.get(0).quadList) {
                    FloatBuffer ref = FloatBuffer.allocate(12), skin = FloatBuffer.allocate(32);
                    assertTrue(StencilBatch.appendFaces(ref, new TexturedQuad[]{face}, .0625F, pose));
                    SkinBatch.emit(skin, pose, face, .0625F);
                    ref.flip();
                    skin.flip();
                    PositionTextureVertex[] v = face.vertexPositions;
                    Vec3 n = v[1].vector3D.subtractReverse(v[2].vector3D)
                            .crossProduct(v[1].vector3D.subtractReverse(v[0].vector3D)).normalize();
                    for (PositionTextureVertex vertex : v) {
                        Vec3 p = vertex.vector3D;
                        for (int r = 0; r < 12; r += 4) {
                            float expected = ref.get();
                            assertEquals(expected, skin.get(), 1e-6);
                            assertEquals(expected, rows.get(r+3) + (rows.get(r)*p.xCoord
                                    + rows.get(r+1)*p.yCoord + rows.get(r+2)*p.zCoord)/16, 1e-6);
                        }
                        assertEquals(vertex.texturePositionX, skin.get());
                        assertEquals(vertex.texturePositionY, skin.get());
                        for (int r = 0; r < 12; r += 4)
                            assertEquals(rows.get(r)*n.xCoord + rows.get(r+1)*n.yCoord
                                    + rows.get(r+2)*n.zCoord, skin.get(), 1e-6);
                    }
                }
            }
        }
    }
}
