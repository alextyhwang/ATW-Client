package com.atw.modern.feature;

import com.atw.modern.Part;
import com.atw.modern.game.Mc;
import com.atw.modern.game.Setting;
import com.atw.modern.link.LunarIcons;
import com.atw.rebrand.look.Account;
import com.atw.rebrand.marks.Mark;
import com.atw.rebrand.marks.Marks;
import com.atw.rebrand.skin.MarkRow;
import com.atw.rebrand.skin.Theme;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/** {@link Marks} in the newer versions: a letter of our own font after the name, so Minecraft places, dims and draws it with the name. */
public final class NameMarks {
    private static final Map<Mark, Component> LETTERS = new EnumMap<>(Mark.class);
    private static int ticks;

    private NameMarks() {}

    public static void tick() {
        if (++ticks % 20 != 0) return;
        LunarIcons.tick();
        Set<UUID> around = new HashSet<>();
        boolean in = Mc.mc().player != null && Mc.mc().level != null && Mc.mc().getConnection() != null;
        if (in) {
            for (PlayerInfo each : Mc.mc().getConnection().getOnlinePlayers()) around.add(Mc.id(each));
            for (AbstractClientPlayer each : Mc.others()) around.add(each.getUUID());
        }
        String token = Mc.mc().getUser().getAccessToken(), id = Mc.userId();
        Marks.lunar = LunarIcons::has;
        Marks.tick(around, in ? Mc.mc().player.getUUID() : null, () -> new Account(id, token));
    }

    private static Component marked(Component name, UUID id) {
        Mark mark = Marks.of(id);
        if (mark == null || name == null) return name;
        return ((MutableComponent) Mc.words("")).append(name).append(LETTERS.computeIfAbsent(mark, NameMarks::letter));
    }

    private static Component letter(Mark mark) {
        Style style = Style.EMPTY.withColor(ChatFormatting.WHITE);
        //#if MC >= 12109
        style = style.withFont(new net.minecraft.network.chat.FontDescription.Resource(Mc.id("atw", "marks")));
        //#else
        style = style.withFont(Mc.id("atw", "marks"));
        //#endif
        return ((MutableComponent) Mc.words(String.valueOf(mark.letter))).setStyle(style);
    }

    /** A fault costs the mark, never the name. */
    private static Component safely(Component name, Supplier<Component> work) {
        Component[] out = {name};
        Part.MARKS.run(() -> out[0] = work.get());
        return out[0];
    }

    /** The name in the player list. */
    public static Component listed(Component name, PlayerInfo player) {
        return Marks.any() ? safely(name, () -> marked(name, Mc.id(player))) : name;
    }

    /** The text above a head. Minecraft also draws the score below a name with it, and that gets no mark. */
    public static Component label(Component words, Object entity) {
        if (words == null || !Marks.any() || !(entity instanceof AbstractClientPlayer)) return words;
        AbstractClientPlayer player = (AbstractClientPlayer) entity;
        return safely(words, () -> words.getString().contains(Mc.name(player)) ? marked(words, player.getUUID()) : words);
    }

    public static Setting row() {
        return new Setting(Setting.Kind.SWITCH, MarkRow.ID, MarkRow.NAME) {
            @Override public String text() { return MarkRow.TEXT; }

            @Override public boolean on() { return Theme.marks(); }

            @Override public void flip() { Theme.marks(!Theme.marks()); }

            @Override public boolean plain() { return Theme.marks(); }

            @Override public void reset() { Theme.marks(true); }
        };
    }
}
