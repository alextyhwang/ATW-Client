//#only MC == 260401 || MC == 12111
package com.atw.modern.crowd;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/** Entity Texture Features, where it is there: a skin with a second picture that shines at night, which it draws over the body from the same corners. */
final class Emissive {
    private static final MethodHandle TEXTURE = of("traben.entity_texture_features.utils.ETFVertexConsumer", "etf$getETFTexture"),
            SHINES = of("traben.entity_texture_features.features.texture_handlers.ETFTexture", "isEmissive"), GLINTS = of("traben.entity_texture_features.features.texture_handlers.ETFTexture", "isEnchanted");
    private static final Class<?> WRITER = TEXTURE == null ? null : TEXTURE.type().parameterType(0);

    private static MethodHandle of(String type, String name) {
        try { return MethodHandles.publicLookup().unreflect(Class.forName(type).getMethod(name)); }
        catch (ReflectiveOperationException | LinkageError none) { return null; }
    }

    static boolean shines(VertexConsumer out) {
        if (WRITER == null || !WRITER.isInstance(out)) return false;
        try {
            Object texture = TEXTURE.invoke(out);
            return texture != null && ((boolean) SHINES.invoke(texture) || (boolean) GLINTS.invoke(texture));
        } catch (Throwable unknown) { return true; }
    }
}
