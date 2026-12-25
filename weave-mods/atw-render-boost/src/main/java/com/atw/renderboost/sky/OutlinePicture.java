package com.atw.renderboost.sky;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import net.minecraft.client.renderer.RenderGlobal;

/**
 * The outlines of glowing entities are drawn into a picture of their own, which is then laid over the whole screen in every frame, also when nothing glows.
 * Lunar notes whether something was drawn into it, and empties it in the first frame without. Then there is nothing to lay over.
 */
public final class OutlinePicture {
    /** Read in every frame. */
    public static boolean on = !"false".equals(System.getProperty("atw.outline.empty"));
    /** For tests. */
    public static int copied, left;
    private static final MethodHandle DRAWN = drawn();

    private OutlinePicture() {}

    /** Lunar's own note. Without it the picture is laid over as ever. */
    private static MethodHandle drawn() {
        try {
            Field field = RenderGlobal.class.getDeclaredField("lunar$entityOutlinesRendered");
            field.setAccessible(true);
            return MethodHandles.lookup().unreflectGetter(field).asType(MethodType.methodType(boolean.class, RenderGlobal.class));
        } catch (ReflectiveOperationException | RuntimeException other) {
            System.out.println("[ATW Render Boost] The picture of outlines is laid over in every frame: Lunar does not say whether it is empty");
            return null;
        }
    }

    public static boolean empty(RenderGlobal world) {
        if (on && DRAWN != null) try {
            if (!(boolean) DRAWN.invokeExact(world)) { left++; return true; }
        } catch (Throwable other) { /* as ever */ }
        copied++;
        return false;
    }
}
