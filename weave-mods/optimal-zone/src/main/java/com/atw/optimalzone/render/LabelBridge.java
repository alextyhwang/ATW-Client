package com.atw.optimalzone.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.EntityList;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Team;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.WorldEvent;

import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/** Cache only Lunar's immutable, pre-event Adventure conversion on the render thread. */
public final class LabelBridge {
    public interface Hover {}
    public interface Living {}
    public interface Override {}

    private static final boolean VERIFY = "1".equals(System.getenv("ATW_LAB_DISPOSABLE"))
            && "1".equals(System.getenv("ATW_LAB_VERIFY_BRIDGE"));
    private static final LabelBridge CACHE = new LabelBridge();
    private static boolean subscribed, reported, disabled;
    private static int checked;

    private final Entry[] entries = new Entry[512];
    private Object world;
    private int clientTick;

    record Entry(Object player, int tick, UUID uuid, String name, String formatted, String type, Object value) {
        boolean matches(Object player, int tick, UUID uuid, String name, String formatted, String type) {
            return this.player == player && this.tick == tick && this.uuid.equals(uuid) && this.name.equals(name)
                    && this.formatted.equals(formatted) && Objects.equals(this.type, type);
        }
    }

    void begin(Object currentWorld, int tick) {
        if (world != currentWorld || clientTick != tick) {
            Arrays.fill(entries, null);
            world = currentWorld;
            clientTick = tick;
        }
    }

    Entry get(int id) {
        return entries[id & (entries.length - 1)];
    }

    void put(int id, Entry entry) {
        entries[id & (entries.length - 1)] = entry;
    }

    private static boolean supported(Object player) {
        return !disabled && player instanceof Hover && player instanceof Living && !(player instanceof Override)
                && LabelRoot.admitted(player);
    }

    public static Object lookup(Object entity) {
        if (!supported(entity)) return null;
        EntityOtherPlayerMP player = (EntityOtherPlayerMP) entity;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null || mc.theWorld != player.worldObj
                || !mc.isCallingFromMinecraftThread()) return null;
        if (!subscribed) {
            EventBus.subscribe(WorldEvent.Unload.class, event -> CACHE.begin(null, 0));
            subscribed = true;
        }
        CACHE.begin(mc.theWorld, mc.thePlayer.ticksExisted);
        int id = player.getEntityId();
        Team team = player.getTeam();
        String name = player.getName();
        UUID uuid = player.getUniqueID();
        if ((team != null && team.getClass() != ScorePlayerTeam.class) || name == null || uuid == null) {
            CACHE.put(id, null);
            return null;
        }
        String formatted = ScorePlayerTeam.formatPlayerName(team, name);
        String type = EntityList.getEntityString(player);
        Entry old = CACHE.get(id);
        if (old == null || !old.matches(player, player.ticksExisted, uuid, name, formatted, type)) {
            // A miss records the inputs before the original call. Never associate a
            // result with a later name, team or hover payload sampled after that call.
            CACHE.put(id, formatted == null ? null : new Entry(player, player.ticksExisted, uuid, name, formatted, type, null));
            return null;
        }
        if (VERIFY || old.value == null) return null;
        if (!reported) {
            reported = true;
            System.out.println("[ATW Overlay] Reusing Lunar label bridge");
        }
        return old.value;
    }

    public static void save(Object entity, Object value) {
        if (!supported(entity) || !Minecraft.getMinecraft().isCallingFromMinecraftThread()) return;
        EntityOtherPlayerMP player = (EntityOtherPlayerMP) entity;
        int id = player.getEntityId();
        Entry old = CACHE.get(id);
        if (old == null || old.player != player || player.worldObj != CACHE.world) return;
        if (VERIFY && old.value != null) {
            ++checked;
            if (!old.value.equals(value)) {
                disabled = true;
                CACHE.begin(null, 0);
                System.out.println("[ATW Overlay] Label bridge mismatch, disabling cache");
            } else if (checked == 1 || (checked & 131071) == 0) {
                System.out.println("[ATW Overlay] Label bridge checked=" + checked + " mismatches=0");
            }
            return;
        }
        if (value == null || !value.getClass().getName().equals("net.kyori.adventure.text.TextComponentImpl")) {
            CACHE.put(id, null);
            return;
        }
        CACHE.put(id, new Entry(player, old.tick, old.uuid, old.name, old.formatted, old.type, value));
    }
}
