package com.atw.optimalzone.render;

import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.PositionTextureVertex;
import net.minecraft.client.model.TexturedQuad;
import net.minecraft.util.Vec3;
import org.junit.jupiter.api.Test;

import java.nio.FloatBuffer;
import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

class StencilBatchTest {
    @Test void bothStencilInstancesCoverEachFaceInBothWindings() {
        var indices = GpuStencil.indices();
        for (int q = 0; q < 12 * 24; q += 4) {
            for (int i = 0; i < 2; i++) {
                int a = indices.get(), b = indices.get(), c = indices.get();
                assertEquals(q + i, a);
                assertEquals(q + i + 1, b);
                assertEquals(q + 3, c);
                int reversed = indices.position() + 3;
                assertEquals(a, indices.get(reversed));
                assertEquals(c, indices.get(reversed + 1));
                assertEquals(b, indices.get(reversed + 2));
            }
            indices.position(indices.position() + 6);
        }
        assertFalse(indices.hasRemaining());
    }

    @Test void preparesBothArmWidthsAndRejectsModifiedShapesBeforeAnyDraw() {
        StencilBatch batch = new StencilBatch();
        for (boolean slim : new boolean[]{true, false}) {
            ModelPlayer model = new ModelPlayer(0, slim);
            assertEquals(6, StencilBatch.layers(model));
            assertTrue(batch.prepare(model, false, 1 / 16f));
            model.bipedHeadwear.showModel = false;
            assertEquals(5, StencilBatch.layers(model));
            model.bipedBodyWear.isHidden = true;
            assertEquals(-1, StencilBatch.layers(model));
            model.bipedBodyWear.isHidden = false;
            model.bipedHeadwear.showModel = true;
            model.bipedLeftArm.addChild(new ModelRenderer(model));
            assertFalse(batch.prepare(model, false, 1 / 16f));
            model.bipedLeftArm.childModels.clear();
            model.bipedLeftArm.addBox(0, 0, 0, 1, 1, 1);
            assertFalse(batch.prepare(model, false, 1 / 16f));
            model.setInvisible(false);
            assertEquals(0, StencilBatch.layers(model));
            assertFalse(batch.prepare(model, false, 1 / 16f));
        }
    }

    @Test void packedFacesMatchTheVanillaScaleRotateThenTranslateOrder() {
        ModelPlayer model = new ModelPlayer(0, true);
        FloatBuffer buffer = FloatBuffer.allocate(6 * 4 * 3);
        float rx = .31f, ry = -.87f, rz = .11f;
        for (ModelRenderer part : new ModelRenderer[]{model.bipedHeadwear, model.bipedLeftArmwear, model.bipedRightLeg}) {
            TexturedQuad[] faces = part.cubeList.get(0).quadList;
            buffer.clear();
            PartPose pose = new PartPose();
            pose.set(.25f, -.18f, 1.3f, rx, ry, rz);
            assertTrue(StencilBatch.appendFaces(buffer, faces, 1 / 16f, pose));
            assertEquals(buffer.capacity(), buffer.position());
            buffer.flip();
            for (TexturedQuad face : faces) {
                for (PositionTextureVertex vertex : face.vertexPositions) {
                    Vec3 p = vertex.vector3D;
                    double x = p.xCoord / 16, y = p.yCoord / 16, z = p.zCoord / 16;
                    double y1 = y * Math.cos(rx) - z * Math.sin(rx);
                    double z1 = y * Math.sin(rx) + z * Math.cos(rx);
                    double x2 = x * Math.cos(ry) + z1 * Math.sin(ry);
                    double z2 = z1 * Math.cos(ry) - x * Math.sin(ry);
                    assertEquals(.25 + x2 * Math.cos(rz) - y1 * Math.sin(rz), buffer.get(), 1e-6);
                    assertEquals(-.18 + x2 * Math.sin(rz) + y1 * Math.cos(rz), buffer.get(), 1e-6);
                    assertEquals(1.3 + z2, buffer.get(), 1e-6);
                }
            }
        }
    }

    @Test void sneakingTranslatesEachGroupOnceInsideTheParentScale() throws ReflectiveOperationException {
        StencilBatch batch = new StencilBatch();
        Field field = StencilBatch.class.getDeclaredField("vertices");
        field.setAccessible(true);
        ModelPlayer m = new ModelPlayer(0, true);
        ModelRenderer[] parts = {m.bipedHead, m.bipedBody, m.bipedRightArm, m.bipedLeftArm,
                m.bipedRightLeg, m.bipedLeftLeg, m.bipedHeadwear, m.bipedLeftLegwear,
                m.bipedRightLegwear, m.bipedLeftArmwear, m.bipedRightArmwear, m.bipedBodyWear};
        for (int i = 0; i < parts.length; i++) {
            parts[i].offsetY = i * .013f;
            parts[i].rotateAngleX = i * .04f;
        }
        for (boolean sneak : new boolean[]{false, true}) {
            assertTrue(batch.prepare(m, sneak, 1 / 16f));
            FloatBuffer buf = ((FloatBuffer) field.get(batch)).duplicate();
            assertEquals(12 * 24 * 3, buf.remaining());
            for (ModelRenderer part : parts) {
                for (TexturedQuad face : part.cubeList.get(0).quadList) {
                    for (PositionTextureVertex vertex : face.vertexPositions) {
                        Vec3 v = vertex.vector3D;
                        double rotated = v.yCoord * Math.cos(part.rotateAngleX) - v.zCoord * Math.sin(part.rotateAngleX);
                        double y = (sneak ? .2 : 0) + part.offsetY + (part.rotationPointY + rotated) / 16;
                        buf.get();
                        float packedY = buf.get();
                        buf.get();
                        assertEquals(y, packedY, 1e-6);
                        assertEquals(-1.5078125 + 1.07 * y, -1.5078125f + 1.07f * packedY, 1e-6);
                    }
                }
            }
        }
    }
}
