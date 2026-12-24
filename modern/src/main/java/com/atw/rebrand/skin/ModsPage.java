package com.atw.rebrand.skin;

import com.atw.modern.ModList;
import com.atw.modern.link.LunarMods;
import com.atw.modern.link.OtherMods;
import com.atw.modern.old.Keyboard;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Every mod as a card, whoever made it: ours, the player's own Fabric mods and Lunar's. Laid out as on 1.8.9. */
final class ModsPage {
    private static final List<String> FILTERS = List.of("All", "Enabled", "ATW", "Yours", "HUD", "Combat", "Players", "World");
    private static final Set<String> COMBAT = ids("crosshair reach_display cps combo cooldowns hitbox hit_color damage_tint hurt_cam pvp_info one_seven_visuals tnt_countdown uhc_overlay shiny_pots toggle_sneak attack_indicator shields kill_sounds");
    private static final Set<String> PLAYERS = ids("level_head nametag 3d_skins nick_hider team_view tab chat mumble_link hypixel_mod hypixel_bedwars quickplay horse_stats freelook speclook snaplook auto_text_hotkey auto_text_actions locator_bar tier_tagger");
    private static final Set<String> WORLD = ids("minimap time_changer coordinates weather_changer waypoints block_outline chunk_borders color_saturation fog fov lighting motion_blur particle_changer "
            + "sound_changer item_physics 2d_items glint_colorizer shulker_preview tooltip_preview worldedit_cui zoom day_counter direction_hud skyblock screenshot custom_skies mob_size waila light_overlay markers");
    private static final float HEADING = 38, HEIGHT = ModCard.HEIGHT, STEP = ModCard.STEP;
    private static final Scroll SCROLL = new Scroll();
    private static TextBox search = new TextBox();
    private static int filter;

    private ModsPage() {}

    private static Set<String> ids(String words) { return new HashSet<>(Arrays.asList(words.split(" "))); }

    /** One card. The kinds differ only in where their switch and settings are. */
    private abstract static class Card {
        String id, name, group, category;
        ModAbout about;
        final ModCard face = new ModCard();

        abstract boolean on();

        abstract void turn(boolean on);

        abstract void open();

        boolean switchable() { return true; }

        /** What is out of the ordinary here, or an empty word. */
        String note() { return ""; }

        boolean warns() { return true; }

        String tip() { return null; }

        boolean finds(String wanted) { return (name + " " + about.line).toLowerCase(Locale.ROOT).contains(wanted); }
    }

    private static Card own(ModList.Mod mod) {
        Card card = new Card() {
            boolean on() { return mod.on(); }

            void turn(boolean on) { mod.flipAll(); }

            void open() { OptionRows.open(this::on, switchable() ? this::turn : null, mod.name, id, note(), about, OptionRows.own(mod)); }

            boolean switchable() { return true; }

            String note() { return mod.broken() != null ? mod.broken() : ""; }

            boolean warns() { return mod.broken() != null; }

            String tip() { return mod.broken() != null ? "It stopped working and switched itself off. Turn it on again in its options." : null; }
        };
        card.id = mod.id;
        card.name = mod.name;
        card.group = card.category = "ATW";
        card.about = ModAbout.find("atw", mod.id, "newer");
        if (card.about == null) card.about = ModAbout.of(mod.name, "");
        return card;
    }

    private static Card yours(OtherMods.Entry mod) {
        Card card = new Card() {
            boolean on() { return mod.on(); }

            void turn(boolean on) { mod.turn(on); }

            void open() {
                List<OptionRows.Row> rows = mod.running && mod.hasSettings() ? List.of(OptionRows.press("Its own settings page", "Open", () -> mod.open())) : List.of();
                OptionRows.open(this::on, this::turn, mod.name, id, note(), about, rows);
            }

            String note() { return mod.waits() ? "After a restart" : ""; }

            String tip() { return mod.waits() ? "Switches " + (mod.on() ? "on" : "off") + " the next time the game starts." : null; }
        };
        card.id = Sprites.has(mod.id) ? mod.id : "missing";
        card.name = mod.name;
        card.group = card.category = "Yours";
        card.about = ModAbout.find("fabric", mod.id, "newer");
        if (card.about == null) card.about = ModAbout.of(mod.name, mod.about);
        return card;
    }

    private static Card lunar(LunarMods.Mod mod) {
        String id = mod.id.toLowerCase(Locale.ROOT);
        Card card = new Card() {
            boolean on() { return mod.on(); }

            void turn(boolean on) {
                if (OptionRows.oneMap(mod.id)) com.atw.modern.Part.MINIMAP.retry();
                mod.turn(on);
            }

            void open() { OptionRows.open(this::on, switchable() ? this::turn : null, mod, this.id, note(), about); }

            boolean switchable() { return mod.switchable(); }

            String note() { return mod.allowed ? "" : "Locked by server"; }

            String tip() { return mod.allowed ? null : "This server does not allow " + name + "."; }

            boolean finds(String wanted) { return super.finds(wanted) || mod.words.stream().anyMatch(word -> word.toLowerCase(Locale.ROOT).contains(wanted)); }
        };
        card.id = Sprites.has(id) ? id : "missing";
        card.name = mod.name;
        card.group = "More mods";
        card.category = COMBAT.contains(id) ? "Combat" : PLAYERS.contains(id) ? "Players" : WORLD.contains(id) ? "World" : "HUD";
        card.about = OptionRows.oneMap(mod.id) ? ModAbout.find("atw", id, "newer").add("", "Modified by ATW Overlay") : ModAbout.find("lunar", id, "newer");
        if (card.about == null) card.about = ModAbout.of(mod.name, mod.text);
        return card;
    }

    private static final List<Card> OWN = new ArrayList<>(), YOURS = new ArrayList<>(), LUNAR = new ArrayList<>();
    private static List<LunarMods.Mod> read;

    private static void collect() {
        if (OWN.isEmpty()) {
            for (ModList.Mod mod : ModList.ALL) OWN.add(own(mod));
            for (OtherMods.Entry mod : OtherMods.all()) YOURS.add(yours(mod));
            YOURS.sort(Comparator.comparing(card -> card.name.toLowerCase(Locale.ROOT)));
        }
        List<LunarMods.Mod> now = LunarMods.all();
        if (now == read) return;
        read = now;
        LUNAR.clear();
        // Staff tools only show up for staff on 1.8.9 too.
        for (LunarMods.Mod mod : now) if (!mod.id.startsWith("STAFF_")) LUNAR.add(lunar(mod));
    }

    static void reset() {
        filter = 0;
        search = new TextBox();
        SCROLL.reset();
        OptionRows.close();
    }

    static void wheel(int amount) {
        if (OptionRows.shown()) OptionRows.wheel(amount);
        else SCROLL.wheel(amount);
    }

    /** The key or letter being handed out. False leaves Escape to the window. */
    static boolean typed() {
        if (OptionRows.shown()) return OptionRows.typed();
        if (Keyboard.key == 256 && !search.focused()) return false;
        // Typing searches right away, without a click on the field first.
        if (Keyboard.letter != 0) search.focus(true);
        search.key(Keyboard.letter, Keyboard.key);
        SCROLL.reset();
        return true;
    }

    static void draw() {
        ShaderPictures.frame();
        if (OptionRows.shown()) { OptionRows.draw(); return; }
        collect();
        Page.area(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.END - ModsWindow.TOP, button -> search.focus(false));
        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        ModsWindow.searchIcon(ModsWindow.LEFT + ModsWindow.INSET);
        Page.area(201, ModsWindow.TOP, 250, ModsWindow.BAR, button -> search.focus(true));
        if (search.text().isEmpty() && !search.focused()) Page.line("Search mods...", ModsWindow.LEFT + ModsWindow.INSET + 34, ModsWindow.MIDDLE, 21, 0xFFACACB7);
        else search.draw(ModsWindow.LEFT + ModsWindow.INSET + 34, Page.top(ModsWindow.MIDDLE, 21), 200, 21, false);
        Page.icon(Icon.MOVE, 1196, ModsWindow.MIDDLE - 21, 42, 20, "Move what is on your screen", button -> { Sounds.play("click"); com.atw.modern.link.Bridge.openLunar(); });
        Page.filters(FILTERS, filter, 1187, chosen -> { filter = chosen; SCROLL.reset(); Sounds.play("click"); });

        String wanted = search.text().trim().toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        List<List<Card>> lists = new ArrayList<>();
        for (List<Card> list : List.of(OWN, YOURS, LUNAR)) {
            List<Card> shown = new ArrayList<>(list);
            shown.removeIf(card -> !matches(card, wanted));
            if (!wanted.isEmpty()) shown.sort(Comparator.comparing(card -> !card.name.toLowerCase(Locale.ROOT).contains(wanted)));
            if (shown.isEmpty()) continue;
            names.add(shown.get(0).group.equals("Yours") ? "Your mods" : shown.get(0).group);
            lists.add(shown);
        }
        boolean headed = lists.size() > 1;
        float total = 0;
        for (List<Card> list : lists) total += (headed ? HEADING : 0) + (list.size() + 2) / 3 * STEP;
        SCROLL.measure(total - 6, ModsWindow.VIEW);
        // Room for a card that grows.
        Page.clip(ModsWindow.LEFT - 5, ModsWindow.LIST - 5, ModsWindow.WIDTH + 10, ModsWindow.VIEW + 10);
        float y = ModsWindow.LIST - SCROLL.at();
        for (int i = 0; i < lists.size(); i++) {
            if (headed) {
                if (y > 200 && y < ModsWindow.END) OptionRows.heading(names.get(i), ModsWindow.LEFT, y);
                y += HEADING;
            }
            List<Card> list = lists.get(i);
            for (int n = 0; n < list.size(); n++) {
                float top = y + STEP * (n / 3);
                if (top <= ModsWindow.END && top + HEIGHT + 4 >= ModsWindow.LIST) card(list.get(n), ModsWindow.LEFT + 355 * (n % 3), top);
            }
            y += (list.size() + 2) / 3 * STEP;
        }
        Page.unclip();
        SCROLL.bar(1256, ModsWindow.LIST, ModsWindow.VIEW);
        if (lists.isEmpty()) {
            Page.text("No matching mods", 720 - Page.width("No matching mods", 24) / 2, 372, 24, Surface.TEXT);
            Page.small("Clear filters", 654, 420, 132, false, "Clear filters", button -> { filter = 0; search.clear(); });
        } else if (LUNAR.isEmpty() && filter == 0 && wanted.isEmpty()) Page.text("Loading the mods...", ModsWindow.LEFT + 2, ModsWindow.END - 22, 17, Surface.QUIET);
    }

    private static boolean matches(Card card, String wanted) {
        String chosen = FILTERS.get(filter);
        if (filter == 1 && !(card.on() && card.switchable()) || filter > 1 && !card.category.equals(chosen)) return false;
        return wanted.isEmpty() || card.finds(wanted);
    }

    private static void card(Card card, float x, float y) {
        boolean inside = Page.over(x, y, ModCard.WIDTH, HEIGHT), on = card.on();
        Page.area(x, y, ModCard.WIDTH, HEIGHT, button -> {
            Sounds.play("click");
            if (card.switchable() && ModCard.overSwitch(x, y, HEIGHT, false)) card.turn(!on);
            else card.open();
        });
        ModCard face = card.face;
        face.icon = card.id;
        face.name = card.name;
        face.about = card.about;
        face.state = card.note();
        face.warns = card.warns();
        face.on = on;
        face.switchable = card.switchable();
        face.key = card;
        face.toggle = face;
        face.draw(x, y, HEIGHT, false, true, inside);
        if (inside && card.tip() != null) Page.tip(card.tip());
    }
}
