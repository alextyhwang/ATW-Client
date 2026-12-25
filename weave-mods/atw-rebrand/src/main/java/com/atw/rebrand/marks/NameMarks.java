package com.atw.rebrand.marks;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.look.Account;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Session;

/** {@link Marks} in 1.8.9: called from MarkHook on the game's thread. A fault costs the marks, never a name. */
public final class NameMarks {
    /** The page of letters the marks are in. No pack of a server has been seen to use it. */
    private static final int PAGE = Mark.ATW.letter >> 8;
    private static final ResourceLocation PICTURE = new ResourceLocation("atw", "marks.png");

    /** What a label was made of the last time, for each player. */
    private record Label(Object from, Mark mark, Object made) {}

    private static final Map<UUID, Label> LABELS = new HashMap<>();
    private static Map<?, ?> table;
    private static MethodHandle text, append;
    private static Object white;
    private static boolean failed;
    private static int ticks;

    private NameMarks() {}

    public static void tick() {
        if (failed || ++ticks % 20 != 0) return;
        try {
            Minecraft game = Minecraft.getMinecraft();
            boolean in = game.thePlayer != null && game.theWorld != null && game.getNetHandler() != null;
            Set<UUID> around = new HashSet<>();
            if (in) {
                for (NetworkPlayerInfo each : game.getNetHandler().getPlayerInfoMap()) around.add(each.getGameProfile().getId());
                for (EntityPlayer each : game.theWorld.playerEntities) around.add(each.getUniqueID());
            } else LABELS.clear();
            Marks.lunar = id -> table != null && table.containsKey(id);
            Session session = game.getSession();
            Marks.tick(around, in ? game.thePlayer.getUniqueID() : null, () -> new Account(session.getPlayerID(), session.getToken()));
        } catch (RuntimeException | LinkageError error) { stop(error); }
    }

    private static void stop(Throwable error) {
        failed = true;
        ATWRebrand.log("Client marks are off: " + error);
    }

    // ---- In place of Lunar's icon. Its table says who is on Lunar ----

    /** Lunar asks its table who gets its icon: nobody. */
    public static boolean theirs(Map<?, ?> from, Object id) {
        table = from;
        return false;
    }

    public static Object entry(Map<?, ?> from, Object id) {
        table = from;
        return null;
    }

    // ---- Names ----

    /** The text above a head. words is one of Lunar's own text components, and so is what comes back. */
    public static Object label(Object words, Entity player, boolean name) {
        if (!name || failed || !Marks.any()) return words;
        Mark mark = Marks.of(player.getUniqueID());
        if (mark == null) return words;
        Label last = LABELS.get(player.getUniqueID());
        if (last != null && last.mark == mark && (last.from == words || last.from.equals(words))) return last.made;
        try {
            if (text == null) open(words.getClass().getClassLoader());
            Object made = append.invoke(words, text.invoke(String.valueOf(mark.letter), white));
            LABELS.put(player.getUniqueID(), new Label(words, mark, made));
            return made;
        } catch (Throwable error) {
            stop(error);
            return words;
        }
    }

    private static void open(ClassLoader from) throws ReflectiveOperationException {
        Class<?> component = Class.forName("net.kyori.adventure.text.Component", true, from), words = Class.forName("net.kyori.adventure.text.TextComponent", true, from);
        Class<?> color = Class.forName("net.kyori.adventure.text.format.TextColor", true, from);
        white = Class.forName("net.kyori.adventure.text.format.NamedTextColor", true, from).getField("WHITE").get(null);
        append = MethodHandles.publicLookup().unreflect(component.getMethod("append", component));
        text = MethodHandles.publicLookup().findStatic(component, "text", MethodType.methodType(words, String.class, color));
    }

    /** A name in the player list. */
    public static String listed(String name, NetworkPlayerInfo player) {
        if (failed || !Marks.any()) return name;
        Mark mark = Marks.of(player.getGameProfile().getId());
        return mark == null ? name : name + "\u00a7r\u00a7f" + mark.letter;
    }

    // ---- The letters ----

    /** Minecraft reads how wide each letter is from a file, which has nothing for ours: all 16 columns. */
    public static void widths(byte[] widths) {
        for (Mark mark : Mark.values()) if (widths.length > mark.letter) widths[mark.letter] = 0x0F;
    }

    public static ResourceLocation page(ResourceLocation theirs, int page) { return page == PAGE ? PICTURE : theirs; }
}
