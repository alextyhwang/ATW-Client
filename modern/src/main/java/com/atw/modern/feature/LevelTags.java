package com.atw.modern.feature;

import com.atw.levelhead.config.LevelHeadConfig;
import com.atw.levelhead.data.HypixelBedwarsProvider;
import com.atw.levelhead.data.LevelTag;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.game.View;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;

/** Bed Wars stats above players on Hypixel, fetched and worded by the same code as on 1.8.9. */
public final class LevelTags {
    private static final int BATCH = 6, EVERY = 30;
    private final Map<UUID, LevelTag> tags = new ConcurrentHashMap<>();
    private final Map<UUID, Long> asked = new ConcurrentHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "ATW Level Head");
        thread.setDaemon(true);
        return thread;
    });
    private LevelHeadConfig config;
    private HypixelBedwarsProvider provider;
    private volatile boolean busy;
    private int wait;
    /** Whether nothing stands before a player. Looked up once a tick: with a crowd it costs more than the drawing. */
    private final Map<AbstractClientPlayer, Boolean> clear = new java.util.IdentityHashMap<>();

    private LevelHeadConfig config() {
        if (config == null) {
            config = LevelHeadConfig.load();
            provider = new HypixelBedwarsProvider(config);
        }
        return config;
    }

    public boolean enabled() {
        return config().isEnabled();
    }

    public void enabled(boolean on) {
        config().setEnabled(on);
        config.save();
    }

    public String status() {
        config();
        return provider.getStatus() + ", " + tags.size() + " players";
    }

    public void key(String key) {
        config().setHypixelApiKey(key);
        config.save();
        provider.useConfiguredApiKey();
        asked.clear();
        worker.execute(() -> {
            String problem = provider.validateApiKeyWarning();
            Mc.mc().execute(() -> Mc.say(problem == null ? "\u00a7aHypixel API key saved." : problem));
        });
    }

    public void clear() {
        tags.clear();
        asked.clear();
    }

    public void leave() {
        clear.clear();
        if (!asked.isEmpty()) asked.clear();
    }

    /** For tests: a tag without asking Hypixel. */
    public void put(LevelTag tag) {
        tags.put(tag.getOwner(), tag);
    }

    public void tick() {
        clear.clear();
        if (busy || ++wait % EVERY != 0 || !enabled() || !BaseAlert.hypixel() || !provider.isReady()) return;
        long now = System.currentTimeMillis();
        Map<UUID, String> want = new LinkedHashMap<>();
        for (AbstractClientPlayer p : Mc.others()) {
            UUID id = p.getUUID();
            if (want.size() >= BATCH || tags.containsKey(id) || !Outline.real(p) || now - asked.getOrDefault(id, 0L) < 60_000) continue;
            want.put(id, Mc.name(p));
            asked.put(id, now);
        }
        if (want.isEmpty()) return;
        busy = true;
        worker.execute(() -> {
            try {
                tags.putAll(provider.fetchBedwars(want).getTags());
            } catch (Exception e) {
                com.atw.modern.Atw.log("Level Head lookup failed: " + e.getClass().getSimpleName());
            } finally {
                busy = false;
            }
        });
    }

    public void draw(Canvas canvas, View view, float partial) {
        if (tags.isEmpty() || !enabled()) return;
        List<Object[]> seen = new ArrayList<>();
        for (AbstractClientPlayer p : Mc.others()) {
            LevelTag tag = tags.get(p.getUUID());
            if (tag == null || p.isInvisible() || p.isShiftKeyDown() || !p.isAlive() || p.distanceToSqr(Mc.mc().player) > 4096) continue;
            Vec3 at = Mc.at(p, partial).add(0, p.getBbHeight() + 0.82, 0);
            double[] on = view.at(at);
            if (on != null) seen.add(new Object[] {on, tag, clear.computeIfAbsent(p, one -> Mc.sees(view.eye(), at))});
        }
        seen.sort((a, b) -> Double.compare(((double[]) b[0])[2], ((double[]) a[0])[2]));
        canvas.together(() -> words(canvas, view, seen));
    }

    private void words(Canvas canvas, View view, List<Object[]> seen) {
        for (Object[] each : seen) {
            double[] on = (double[]) each[0];
            double scale = view.size(on[2]) * 0.0266667;
            if (scale < 0.15) continue;
            canvas.push();
            canvas.translate(on[0], on[1]);
            canvas.scale(scale, scale);
            boolean clear = (Boolean) each[2];
            String text = ((LevelTag) each[1]).getText();
            int color = clear ? 0xFFFFFFFF : 0x50FFFFFF;
            canvas.kept(text, -Canvas.keptWidth(text, color, clear) / 2, -4, color, clear);
            canvas.pop();
        }
    }
}
