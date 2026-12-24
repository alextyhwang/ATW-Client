package com.atw.feel;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

/**
 * The red flash of a hit at once instead of one ping later, but only for hits that are sure to count: a server takes a new hit only ten ticks after the
 * last one, and it answers a refused one with silence. So every hit is watched, and the flash comes early only on a server that has kept saying yes.
 * Health, knockback, sound and death always wait for the server.
 */
public final class Hits {
    private static final double MARGIN = 20;
    static final int SURE = 1, OPEN = 0, POINTLESS = -1;
    private static final int PROOF = 5, LAST = 25;
    private static final long MS = 1_000_000L;

    /** One hit on its way. */
    private static final class Sent {
        final long at; final boolean sure; boolean red;
        Sent(long at, boolean sure) { this.at = at; this.sure = sure; }
    }
    /** What is known about one player. */
    private static final class Target {
        final ArrayDeque<Sent> open = new ArrayDeque<>();
        /** Everything sent in the last moments, also what cannot count. */
        final ArrayDeque<Long> all = new ArrayDeque<>();
        long hurt = Long.MIN_VALUE / 2; int silent;
    }

    private static final Map<Integer, Target> targets = new HashMap<>();
    private static int proven, history;
    /** For the tests. */
    public static int sent, sure, red, right, wrong;

    private static final boolean LOG = Boolean.getBoolean("atw.feel.log");
    private static void log(String line) { if (LOG) System.out.printf("[ATW Feel] %.1f %s%n", System.nanoTime() / 1e6 % 1e7, line); }

    private Hits() {}

    static int kind(double since) { return Ping.counts(since, MARGIN); }

    static void leave() { targets.clear(); }
    static void forget() { targets.clear(); proven = history = 0; }

    /** The flash may come early: the last hits called sure have all counted, but for one of 25 at most. */
    static boolean trusted() { return proven >= PROOF && Integer.bitCount(history & (1 << LAST) - 1) <= 1; }

    private static void learn(boolean counted) {
        history = history << 1 | (counted ? 0 : 1);
        proven = counted ? proven + 1 : 0;
        if (counted) right++; else wrong++;
    }

    /** After PlayerControllerMP.attackEntity. */
    public static void attacked(Entity entity) {
        if (!Feel.on("hits") || !(entity instanceof EntityOtherPlayerMP)) return;
        try {
            EntityOtherPlayerMP player = (EntityOtherPlayerMP) entity;
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.isSingleplayer() || !mc.playerController.gameIsSurvivalOrAdventure() || player.isDead || player.getHealth() <= 0) return;
            long now = System.nanoTime();
            double ping = Ping.ms();
            Target target = targets.computeIfAbsent(entity.getEntityId(), id -> new Target());
            sent++;
            target.all.add(now);
            log(String.format("sent, last hurt %.0f ago, ping %s, open %d", (now - target.hurt) / 1e6, Ping.show(), target.open.size()));
            if (ping < 0) return;
            int kind = kind((now - target.hurt) / (double) MS);
            if (kind == POINTLESS) return;
            boolean certain = kind == SURE && Ping.steady() && target.open.isEmpty() && target.silent < 2;
            Sent hit = new Sent(now, certain);
            target.open.add(hit);
            if (!certain) return;
            if (Ping.settled()) sure++;
            if (!trusted()) return;
            hit.red = true;
            red++;
            player.hurtTime = player.maxHurtTime = 10;
        } catch (Throwable error) { Feel.failed("hits", error); }
    }

    private static int goesOn;

    /** Around the server's word that somebody was hurt: a flash that is already there goes on and does not start again. */
    public static void hurting(EntityLivingBase living, byte what) { goesOn = what == 2 ? hurt(living) : 0; }
    public static void hurtDone(EntityLivingBase living) {
        if (goesOn > 0) living.hurtTime = goesOn;
        goesOn = 0;
    }

    private static int hurt(EntityLivingBase living) {
        if (!Feel.on("hits") || !(living instanceof EntityOtherPlayerMP)) return 0;
        Target target = targets.computeIfAbsent(living.getEntityId(), id -> new Target());
        long now = System.nanoTime();
        double last = (now - target.hurt) / (double) MS;
        target.hurt = now;
        target.silent = 0;
        while (!target.all.isEmpty() && now - target.all.peek() > 700 * MS) target.all.poll();
        double[] sent = new double[target.all.size()];
        int n = 0;
        for (long at : target.all) sent[n++] = (now - at) / (double) MS;
        Ping.answer(sent, last);
        log(String.format("HURT after %.0f, sent before: %s", last, java.util.Arrays.stream(sent).mapToObj(one -> String.valueOf(Math.round(one))).collect(java.util.stream.Collectors.joining(" "))));
        double ping = Ping.ms();
        int left = 0;
        if (ping < 0) return 0;
        while (!target.open.isEmpty()) {
            Sent hit = target.open.peek();
            double took = (now - hit.at) / (double) MS;
            // Sent a moment ago and still on its way: somebody else made this hurt.
            if (took < ping - 20) break;
            target.open.poll();
            if (hit.sure && Ping.settled()) learn(true);
            if (hit.red) left = Math.max(1, living.hurtTime);
        }
        return left;
    }

    static void tick(long now) {
        if (targets.isEmpty()) return;
        double wait = Ping.longest() + 45;
        Minecraft mc = Minecraft.getMinecraft();
        for (Iterator<Map.Entry<Integer, Target>> all = targets.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<Integer, Target> one = all.next();
            Target target = one.getValue();
            Entity entity = mc.theWorld.getEntityByID(one.getKey());
            if (!(entity instanceof EntityOtherPlayerMP)) { all.remove(); continue; }
            while (!target.open.isEmpty() && (now - target.open.peek().at) / (double) MS > wait) {
                Sent hit = target.open.poll();
                if (!hit.sure) continue;
                target.silent++;
                log("SILENCE " + Ping.show());
                // Somebody who died of it does not answer with a hurt.
                if (((EntityLivingBase) entity).getHealth() > 0 && Ping.settled()) learn(false);
                if (hit.red) ((EntityLivingBase) entity).hurtTime = 0;
            }
        }
    }
}
