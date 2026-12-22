package com.atw.modern.test;

import com.atw.modern.feature.Outline;
import com.atw.modern.game.Mc;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;

/** Which entities really reach the renderer, next to what Entity Culling thinks of them. */
public final class Culling {
    private static final Map<Integer, Long> last = new HashMap<>();

    private Culling() {}

    public static void drawn(Entity entity) {
        last.put(entity.getId(), System.nanoTime());
    }

    private static boolean drawnNow(Entity entity) {
        Long at = last.get(entity.getId());
        return at != null && System.nanoTime() - at < 1_000_000_000L;
    }

    /** Entity Culling's own verdict: true, false, or "-" without the mod. */
    private static String culled(Entity entity) {
        try {
            return String.valueOf(Class.forName("dev.tr7zw.entityculling.access.Cullable").getMethod("isCulled").invoke(entity));
        } catch (ReflectiveOperationException | IllegalArgumentException absent) {
            return "-";
        }
    }

    private static String skipped() {
        try {
            Class<?> type = Class.forName("dev.tr7zw.entityculling.EntityCullingModBase");
            Object mod = type.getField("instance").get(null);
            return type.getField("skippedEntities").get(mod) + " skipped, " + type.getField("renderedEntities").get(mod) + " drawn";
        } catch (ReflectiveOperationException absent) {
            return "-";
        }
    }

    static List<String> report(List<RemotePlayer> fakes) {
        List<String> out = new java.util.ArrayList<>();
        for (RemotePlayer fake : fakes)
            out.add("cull " + Mc.name(fake) + " outlined=" + Outline.glows(fake) + " invisible=" + fake.isInvisible() + " DRAWN=" + drawnNow(fake) + " ecCulled=" + culled(fake) + " glowing=" + Mc.mc().shouldEntityAppearGlowing(fake) + " box=" + fake.getBoundingBox());
        Map<String, int[]> others = new TreeMap<>();
        for (Entity entity : Mc.mc().level.entitiesForRendering()) {
            if (fakes.contains(entity) || entity == Mc.mc().player) continue;
            int[] count = others.computeIfAbsent(entity.getType().toString(), type -> new int[3]);
            count[drawnNow(entity) ? 0 : 1]++;
            if (culled(entity).equals("true")) count[2]++;
        }
        others.forEach((type, count) -> out.add("cull other " + type + " drawn=" + count[0] + " hidden=" + count[1] + " ecCulled=" + count[2]));
        out.add("cull counter " + skipped());
        return out;
    }
}
