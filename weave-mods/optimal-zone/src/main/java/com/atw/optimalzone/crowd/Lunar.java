package com.atw.optimalzone.crowd;

import com.atw.optimalzone.lunar.LunarNames;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/** What Lunar adds to other players. Where a name is unknown, everybody counts as somebody with cosmetics, whose layers Lunar draws itself. */
final class Lunar {
    private static boolean asked;
    private static Object looks, dances;
    private static Method look, dance, before, model, body;

    private Lunar() {}

    private static void ask() {
        if (asked) return;
        asked = true;
        try {
            Class<?> client = Class.forName(LunarNames.LOOKS_CLIENT);
            Object lunar = client.getMethod(LunarNames.CLIENT_GET).invoke(null);
            looks = lunar.getClass().getMethod(LunarNames.COSMETICS).invoke(lunar);
            look = looks.getClass().getMethod(LunarNames.COSMETICS_OF, UUID.class);
            dances = lunar.getClass().getMethod(LunarNames.EMOTES).invoke(lunar);
            for (Method m : dances.getClass().getMethods()) if (m.getName().equals(LunarNames.EMOTES_NOW) && m.getReturnType() == boolean.class && m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(AbstractClientPlayer.class)) dance = m;
        } catch (ReflectiveOperationException | LinkageError other) { look = null; System.out.println("[ATW Overlay] Lunar's cosmetics stay with Lunar: " + other); }
        for (Method m : RenderPlayer.class.getDeclaredMethods()) if (m.getName().endsWith("$lunar$preRenderPlayerEvent$v1_8")) before = open(m);
        for (Method m : RendererLivingEntity.class.getDeclaredMethods()) if (m.getName().endsWith("$lunar$doRenderModel") && m.getParameterCount() == 8) model = open(m);
        for (Method m : ModelBiped.class.getDeclaredMethods()) if (m.getName().endsWith("$lunar$onModelBipedRender") && m.getParameterCount() == 8) body = open(m);
    }

    private static Method open(Method m) { m.setAccessible(true); return m; }

    /** Has Lunar anything of its own for this player: a cloak, wings, a hat, an emote? */
    static boolean known(AbstractClientPlayer player) {
        ask();
        try { return look == null || dance == null || !(look.invoke(looks, player.getUniqueID()) instanceof Optional<?> found) || found.isPresent(); }
        catch (ReflectiveOperationException other) { return true; }
    }

    static boolean dances(AbstractClientPlayer player) {
        try { return dance == null || (boolean) dance.invoke(dances, player); }
        catch (ReflectiveOperationException other) { return true; }
    }

    /** A layer of Lunar's that only draws for those it knows. */
    static boolean theirs(Object layer) { return look != null && layer.getClass().getName().startsWith("com.moonsworth.lunar.") && !raised(layer); }

    /** Lunar's 3D Skins: up close the outer layer of a skin is hidden, and this layer draws it as raised blocks. */
    static boolean raised(Object layer) {
        for (Field field : layer.getClass().getDeclaredFields()) try {
            field.setAccessible(true);
            Object inside = field.get(layer);
            if (inside != null && inside.getClass().getName().startsWith(LunarNames.RAISED_SKINS)) return true;
        } catch (ReflectiveOperationException other) { return true; }
        return false;
    }

    /** Something of Lunar's does not want this player to be seen. */
    static boolean hides(Object render, AbstractClientPlayer player, double x, double y, double z, float partial) {
        ask();
        if (before == null) return false;
        try {
            Class<?> type = before.getParameterTypes()[6];
            Object answer = type.getConstructor(String.class, boolean.class).newInstance("doRender", true);
            before.invoke(render, player, x, y, z, player.rotationYaw, partial, answer);
            return (boolean) type.getMethod("isCancelled").invoke(answer);
        } catch (ReflectiveOperationException other) { return false; }
    }

    /** What Lunar does just before a body's parts are drawn: here it decides whether the outer layer of the skin is flat or raised. */
    static void body(ModelBase of, Entity who, float swing, float amount, float age, float head, float pitch, float scale) {
        ask();
        if (body == null || !(who instanceof AbstractClientPlayer) || of.getClass() != ModelPlayer.class) return;
        try { body.invoke(of, who, swing, amount, age, head, pitch, scale, null); }
        catch (ReflectiveOperationException other) { throw new IllegalStateException(other); }
    }

    /** The body as Lunar lets it be drawn, or not. */
    static void model(RendererLivingEntity<EntityLivingBase> render, EntityLivingBase who, float swing, float amount, float age, float head, float pitch, float scale) {
        ask();
        if (model == null) { render.renderModel(who, swing, amount, age, head, pitch, scale); return; }
        try { model.invoke(render, render, who, swing, amount, age, head, pitch, scale); }
        catch (ReflectiveOperationException other) { throw new IllegalStateException(other); }
    }
}
