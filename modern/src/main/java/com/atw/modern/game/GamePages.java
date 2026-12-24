package com.atw.modern.game;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;

/** The pages of Minecraft that our menu leads to. Each comes back to the screen it was opened from, called back here. */
public final class GamePages {
    private GamePages() {}

    public static void advancements(Screen back) {
        var known = Mc.mc().player.connection.getAdvancements();
        //#if MC >= 12005
        Mc.open(new net.minecraft.client.gui.screens.advancements.AdvancementsScreen(known, back));
        //#else
        com.atw.modern.menu.Menus.visit(new net.minecraft.client.gui.screens.advancements.AdvancementsScreen(known), back);
        //#endif
    }

    public static void statistics(Screen back) { Mc.open(new net.minecraft.client.gui.screens.achievement.StatsScreen(back, Mc.mc().player.getStats())); }

    /** Minecraft's own options, with everything in them. */
    public static Screen options(Screen parent) {
        //#if MC >= 260100 && MC < 260300
        return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, Mc.mc().options, false);
        //#elif MC >= 12100
        return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, Mc.mc().options);
        //#else
        return new net.minecraft.client.gui.screens.OptionsScreen(parent, Mc.mc().options);
        //#endif
    }

    private static Setting page(String id, String name, String text, java.util.function.Supplier<Screen> page) { return Setting.button(id, name, "Open", text, () -> Mc.open(page.get())); }

    public static List<Setting> general() {
        List<Setting> rows = new ArrayList<>();
        //#if MC >= 11903
        rows.add(page("page.telemetry", "What Minecraft sends about your game", "Minecraft's page about the data it collects, with all details.",
                () -> new net.minecraft.client.gui.screens.telemetry.TelemetryInfoScreen(Mc.screen(), Mc.mc().options)));
        //#endif
        //#if MC >= 11904
        rows.add(page("page.credits", I18n.get("options.credits_and_attribution").replaceAll("\\.+$", ""), "", () -> new net.minecraft.client.gui.screens.CreditsAndAttributionScreen(Mc.screen())));
        //#endif
        rows.add(page("page.options", "Minecraft's own options", "The menu Minecraft comes with. Everything in it is also here.", () -> options(Mc.screen())));
        return rows;
    }

    public static List<Setting> online() {
        List<Setting> rows = new ArrayList<>();
        //#if MC >= 260200
        rows.add(page("page.friends", "Friends list", "Minecraft's page for friends: the list, requests and your Xbox settings.", () -> new net.minecraft.client.gui.screens.options.OnlineOptionsScreen(Mc.screen(), Mc.mc().options)));
        //#endif
        if (Mc.mc().level != null && !Mc.mc().hasSingleplayerServer())
            rows.add(Setting.button("page.players", "Players on this server", "Open", "Hide or report other players.", GamePages::players));
        return rows;
    }

    private static void players() {
        //#if MC >= 12005
        Mc.open(new net.minecraft.client.gui.screens.social.SocialInteractionsScreen(Mc.screen()));
        //#else
        com.atw.modern.menu.Menus.visit(new net.minecraft.client.gui.screens.social.SocialInteractionsScreen(), Mc.screen());
        //#endif
    }

    //#if MC >= 260100
    static Setting gameRules() {
        return new Setting(Setting.Kind.BUTTON, "page.rules", "Game rules") {
            @Override public String value() { return "Open"; }

            @Override public boolean usable() { return Mc.operator() && !Mc.mc().level.getLevelData().isHardcore(); }

            @Override public String text() { return usable() ? "What happens in this world, such as fire, weather and keeping your things." : I18n.get("editGamerule.inGame.disabled.tooltip"); }

            @Override public void press() {
                Screen back = Mc.screen();
                Mc.open(new net.minecraft.client.gui.screens.options.InWorldGameRulesScreen(Mc.mc().player.connection, rules -> Mc.open(back), back));
            }
        };
    }

    static Setting worldOptions() {
        return page("page.world", "Chat and other limits", "Minecraft's page for this world, which also says what your account may do.",
                //#if MC >= 260300
                () -> new net.minecraft.client.gui.screens.WorldOptionsScreen(Mc.screen(), Mc.mc().level));
                //#else
                () -> new net.minecraft.client.gui.screens.options.WorldOptionsScreen(Mc.screen(), Mc.mc().level));
                //#endif
    }
    //#endif
}
