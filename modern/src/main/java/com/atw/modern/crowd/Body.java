//#only MC >= 260200 || MC == 12111
package com.atw.modern.crowd;

import com.atw.fast.crowd.Pose;
import com.atw.modern.Atw;
import com.atw.modern.mixin.PartAccess;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/** One of the game's models, taken apart once: which part hangs on which. Each frame it only asks how the parts stand, after everybody has turned and hidden what they want. */
final class Body {
    private static final int MOST = 64;
    /** Who may have changed how the game draws a part: these only read it, are asked below, or do the same in another way. */
    private static final List<String> KNOWN = List.of("com.atw.", "com.moonsworth.", "net.caffeinemc.", "net.fabricmc.", "net.irisshaders.", "traben.entity_texture_features.", "betterblockentities.", "net.raphimc.");
    private static final MethodHandle MESH = hook("getInjectedMesh"), PLACE = hook("punchy$getExplicitTransform");
    private static final boolean STRANGE = strange(ModelPart.class) || strange(ModelPart.Cube.class);

    private final ModelPart[] parts;
    private final int[] parent, children, shapes;
    private final List<?>[] cubes;
    private final boolean[] open;
    private final float[] boxes, start = new float[Pose.SIZE];
    final float[] m;
    final boolean[] seen;

    /** A mod that gives parts a shape of its own. */
    private static MethodHandle hook(String name) {
        try { return MethodHandles.lookup().unreflect(ModelPart.class.getMethod(name)).asType(MethodType.methodType(Object.class, ModelPart.class)); }
        catch (ReflectiveOperationException | RuntimeException none) { return null; }
    }

    private static boolean strange(Class<?> of) {
        for (Method method : of.getDeclaredMethods()) {
            MixinMerged by = method.getAnnotation(MixinMerged.class);
            if (by == null || KNOWN.stream().anyMatch(by.mixin()::startsWith)) continue;
            Atw.log("Copies: bodies stay with the game, their parts are changed by " + by.mixin());
            return true;
        }
        return false;
    }

    private Body(ArrayList<ModelPart> all, ArrayList<Integer> hangs) {
        int n = all.size();
        parts = all.toArray(new ModelPart[0]);
        parent = hangs.stream().mapToInt(i -> i).toArray();
        children = new int[n];
        shapes = new int[n];
        cubes = new List<?>[n];
        open = new boolean[n];
        seen = new boolean[n];
        m = new float[n * Pose.SIZE];
        boxes = new float[n * 6];
        for (int i = 0; i < n; i++) {
            children[i] = access(parts[i]).atw$children().size();
            cubes[i] = access(parts[i]).atw$cubes();
            shapes[i] = cubes[i].size();
            Arrays.fill(boxes, i * 6, i * 6 + 3, 9e9F);
            Arrays.fill(boxes, i * 6 + 3, i * 6 + 6, -9e9F);
        }
    }

    private static PartAccess access(ModelPart part) { return (PartAccess) (Object) part; }

    /** Null for a model that somebody built in another way than the game. */
    static Body of(ModelPart root) {
        ArrayList<ModelPart> all = new ArrayList<>();
        ArrayList<Integer> hangs = new ArrayList<>();
        return !STRANGE && add(root, -1, all, hangs) ? new Body(all, hangs) : null;
    }

    /** In the order the game draws them: it shows where somebody is half see-through. */
    private static boolean add(ModelPart part, int on, ArrayList<ModelPart> all, ArrayList<Integer> hangs) {
        if (part.getClass() != ModelPart.class || all.size() == MOST) return false;
        for (ModelPart.Cube cube : access(part).atw$cubes()) if (cube.getClass() != ModelPart.Cube.class) return false;
        int me = all.size();
        all.add(part);
        hangs.add(on);
        for (ModelPart child : access(part).atw$children().values()) if (!add(child, me, all, hangs)) return false;
        return true;
    }

    int parts() { return parts.length; }

    /** Whether the parts are still those we took apart, and draw themselves as always. */
    boolean same() {
        for (int i = 0; i < parts.length; i++) {
            PartAccess part = access(parts[i]);
            if (part.atw$children().size() != children[i] || part.atw$cubes() != cubes[i] || cubes[i].size() != shapes[i]) return false;
            try { if (MESH != null && (Object) MESH.invokeExact(parts[i]) != null || PLACE != null && (Object) PLACE.invokeExact(parts[i]) != null) return false; }
            catch (Throwable unknown) { return false; }
        }
        return true;
    }

    /** All corners, standing straight. A corner's red says which part it belongs to, its green how many there are ({@link com.atw.fast.crowd.CopyShader#bones}). */
    void corners(VertexConsumer out) {
        for (int i = 0; i < parts.length; i++) for (ModelPart.Cube cube : access(parts[i]).atw$cubes()) for (ModelPart.Polygon face : cube.polygons) for (ModelPart.Vertex corner : face.vertices()) {
            float x = corner.worldX(), y = corner.worldY(), z = corner.worldZ();
            out.addVertex(x, y, z, 0xFF000000 | i << 16 | parts.length << 8, corner.u(), corner.v(), 0, 0, face.normal().x(), face.normal().y(), face.normal().z());
            int box = i * 6;
            boxes[box] = Math.min(boxes[box], x); boxes[box + 1] = Math.min(boxes[box + 1], y); boxes[box + 2] = Math.min(boxes[box + 2], z);
            boxes[box + 3] = Math.max(boxes[box + 3], x); boxes[box + 4] = Math.max(boxes[box + 4], y); boxes[box + 5] = Math.max(boxes[box + 5], z);
        }
    }

    /** Works out where each part stands now, in {@link #m} and {@link #seen}. False when nobody sees any of them. */
    boolean stand(Matrix4fc at) {
        float[] s = start;
        s[0] = at.m00(); s[1] = at.m10(); s[2] = at.m20(); s[3] = at.m30();
        s[4] = at.m01(); s[5] = at.m11(); s[6] = at.m21(); s[7] = at.m31();
        s[8] = at.m02(); s[9] = at.m12(); s[10] = at.m22(); s[11] = at.m32();
        boolean any = false;
        for (int i = 0; i < parts.length; i++) {
            ModelPart part = parts[i];
            int on = parent[i];
            open[i] = part.visible && (on < 0 || open[on]);
            seen[i] = open[i] && !part.skipDraw && !cubes[i].isEmpty();
            if (!open[i]) continue;
            any |= seen[i];
            Pose.part(on < 0 ? s : m, on < 0 ? 0 : on * Pose.SIZE, m, i * Pose.SIZE, part.x / 16, part.y / 16, part.z / 16, part.xRot, part.yRot, part.zRot);
            if (part.xScale != 1 || part.yScale != 1 || part.zScale != 1) Pose.scale(m, i * Pose.SIZE, part.xScale, part.yScale, part.zScale);
        }
        return any;
    }

    /** The box around all parts that are seen, straight to the eye. */
    void around(float[] box) {
        Arrays.fill(box, 0, 3, 9e9F);
        Arrays.fill(box, 3, 6, -9e9F);
        for (int i = 0; i < parts.length; i++) if (seen[i]) Pose.widen(m, i * Pose.SIZE, boxes, i * 6, box);
    }
}
