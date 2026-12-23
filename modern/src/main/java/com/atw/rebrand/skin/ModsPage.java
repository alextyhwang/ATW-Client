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
import java.util.Map;
import java.util.Set;

/** Every mod as a card, whoever made it: ours, the player's own Fabric mods and Lunar's. Laid out as on 1.8.9. */
final class ModsPage {
    private static final List<String> FILTERS = List.of("All", "Enabled", "ATW", "Yours", "HUD", "Combat", "Players", "World");
    private static final Set<String> COMBAT = ids("crosshair reach_display cps combo cooldowns hitbox hit_color damage_tint hurt_cam pvp_info one_seven_visuals tnt_countdown uhc_overlay shiny_pots toggle_sneak attack_indicator shields kill_sounds");
    private static final Set<String> PLAYERS = ids("level_head nametag 3d_skins nick_hider team_view tab chat mumble_link hypixel_mod hypixel_bedwars quickplay horse_stats freelook speclook snaplook auto_text_hotkey auto_text_actions locator_bar tier_tagger");
    private static final Set<String> WORLD = ids("minimap time_changer coordinates weather_changer waypoints block_outline chunk_borders color_saturation fog fov lighting motion_blur particle_changer "
            + "sound_changer item_physics 2d_items glint_colorizer shulker_preview tooltip_preview worldedit_cui zoom day_counter direction_hud skyblock screenshot custom_skies mob_size waila light_overlay markers");
    /** Pictures drawn for 1.8.9's names that fit mods with another name here. */
    private static final Map<String, String> ICONS = Map.of("Overlay", "atw-overlay", "Level Head", "atw-levelhead", "Safe Walk", "atw-safe-walk", "No Hit Delay", "nohitdelay", "Raw Input", "rawinput",
            "Render Boost", "atw-render-boost", "Audio Follow", "atw-audio-follow");
    private static final float HEADING = 38, HEIGHT = 110, STEP = 125;
    private static final Scroll SCROLL = new Scroll();
    private static TextBox search = new TextBox();
    private static int filter;

    private ModsPage() {}

    private static Set<String> ids(String words) { return new HashSet<>(Arrays.asList(words.split(" "))); }

    /** One card. The kinds differ only in where their switch and settings are. */
    private abstract static class Card {
        String id, name, group, category, about = "";

        abstract boolean on();

        abstract void turn(boolean on);

        abstract void open();

        boolean switchable() { return true; }

        String note() { return category; }

        String tip() { return null; }

        /** What a click does, shown while the pointer is on the card. */
        String action() { return "Options"; }

        boolean finds(String wanted) { return name.toLowerCase(Locale.ROOT).contains(wanted) || about.toLowerCase(Locale.ROOT).contains(wanted); }
    }

    private static Card own(ModList.Mod mod) {
        Card card = new Card() {
            boolean on() { return mod.on(); }

            void turn(boolean on) { mod.flipAll(); }

            void open() { OptionRows.open(mod.name, mod.about + (mod.off == null ? "" : "\n" + mod.off), OptionRows.own(mod)); }

            boolean switchable() { return !mod.rows.isEmpty(); }

            String note() { return mod.broken() != null ? mod.broken() : mod.off == null ? "ATW" : mod.off.startsWith("Built") ? "Built into Minecraft" : "Not on this version"; }

            String tip() { return mod.broken() != null ? "It stopped working and switched itself off. Turn it on again in its options." : mod.off; }
        };
        card.id = ICONS.getOrDefault(mod.name, "missing");
        card.name = mod.name;
        card.group = card.category = "ATW";
        card.about = mod.about;
        return card;
    }

    private static Card yours(OtherMods.Entry mod) {
        Card card = new Card() {
            boolean on() { return mod.on(); }

            void turn(boolean on) { mod.turn(on); }

            void open() {
                boolean own = mod.running && mod.hasSettings();
                if (own && mod.open()) return;
                OptionRows.open(mod.name, mod.about + (mod.version.isEmpty() ? "" : "\nVersion " + mod.version) + (own ? "\nIts settings did not open." : ""), new ArrayList<>());
            }

            String note() { return mod.waits() ? "After a restart" : mod.version.isEmpty() ? "Yours" : mod.version; }

            String action() { return mod.running && mod.hasSettings() ? "Options" : "About"; }

            String tip() { return mod.waits() ? "Switches " + (mod.on() ? "on" : "off") + " the next time the game starts." : mod.about; }
        };
        card.id = Sprites.has(mod.id) ? mod.id : "missing";
        card.name = mod.name;
        card.group = card.category = "Yours";
        card.about = mod.about;
        return card;
    }

    private static Card lunar(LunarMods.Mod mod) {
        String id = mod.id.toLowerCase(Locale.ROOT);
        Card card = new Card() {
            boolean on() { return mod.on(); }

            void turn(boolean on) { mod.turn(on); }

            void open() { OptionRows.open(mod); }

            boolean switchable() { return mod.switchable(); }

            String note() { return mod.allowed ? category : "Locked by server"; }

            String tip() { return mod.allowed ? null : "This server does not allow " + name + "."; }

            boolean finds(String wanted) { return super.finds(wanted) || mod.words.stream().anyMatch(word -> word.toLowerCase(Locale.ROOT).contains(wanted)); }
        };
        card.id = Sprites.has(id) ? id : "missing";
        card.name = mod.name;
        card.group = "Lunar";
        card.category = COMBAT.contains(id) ? "Combat" : PLAYERS.contains(id) ? "Players" : WORLD.contains(id) ? "World" : "HUD";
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

    static int enabled() {
        collect();
        int count = 0;
        for (List<Card> list : List.of(OWN, YOURS, LUNAR)) for (Card card : list) if (card.on()) count++;
        return count;
    }

    static void draw() {
        if (OptionRows.shown()) { OptionRows.draw(); return; }
        collect();
        Page.area(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BOTTOM - ModsWindow.TOP, button -> search.focus(false));
        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, 70, 0xFF1B1B1E);
        ModsWindow.searchIcon(207);
        Page.area(201, 180, 250, 50, button -> search.focus(true));
        if (search.text().isEmpty() && !search.focused()) Page.text("Search mods...", 241, 194, 21, 0xFFACACB7);
        else search.draw(241, 194, 200, 21, false);
        Page.filters(FILTERS, filter, 1233, chosen -> { filter = chosen; SCROLL.reset(); Sounds.play("click"); });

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
        SCROLL.measure(total - 6, 378);
        Page.clip(ModsWindow.LEFT, 256, ModsWindow.WIDTH, 378);
        float y = 256 - SCROLL.at();
        for (int i = 0; i < lists.size(); i++) {
            if (headed) {
                if (y > 200 && y < 634) OptionRows.heading(names.get(i), ModsWindow.LEFT, y);
                y += HEADING;
            }
            List<Card> list = lists.get(i);
            for (int n = 0; n < list.size(); n++) {
                float top = y + STEP * (n / 3);
                if (top <= 634 && top + HEIGHT + 4 >= 256) card(list.get(n), ModsWindow.LEFT + 355 * (n % 3), top);
            }
            y += (list.size() + 2) / 3 * STEP;
        }
        Page.unclip();
        SCROLL.bar(1256, 256, 378);
        if (lists.isEmpty()) {
            Page.text("No matching mods", 720 - Page.width("No matching mods", 24) / 2, 372, 24, Surface.TEXT);
            Page.small("Clear filters", 654, 420, 132, false, "Clear filters", button -> { filter = 0; search.clear(); });
        } else if (LUNAR.isEmpty() && filter == 0 && wanted.isEmpty()) Page.text("Loading Lunar's mods...", ModsWindow.LEFT + 140, 675, 17, Surface.QUIET);
    }

    private static boolean matches(Card card, String wanted) {
        String chosen = FILTERS.get(filter);
        if (filter == 1 && !(card.on() && card.switchable()) || filter > 1 && !card.category.equals(chosen)) return false;
        return wanted.isEmpty() || card.finds(wanted);
    }

    private static void card(Card card, float x, float y) {
        float s = Paint.s, left = Paint.x(x), top = Paint.y(y);
        boolean inside = Page.over(x, y, 340, HEIGHT), on = card.on(), overSwitch = inside && card.switchable() && Page.over(x + 254, y, 86, HEIGHT);
        Page.area(x, y, 340, HEIGHT, button -> {
            Sounds.play("click");
            if (overSwitch || card.switchable() && Page.over(x + 254, y, 86, HEIGHT)) card.turn(!on);
            else card.open();
        });
        float light = Surface.light(Surface.hover(card, inside && !overSwitch), false);
        Paint.begin();
        Paint.rect(left, top + HEIGHT * s, 340 * s, 4 * s, 0xFF19191D);
        Paint.gradient(left, top, 340 * s, HEIGHT * s, Paint.brighten(0xFF3C3C41, light), Paint.brighten(0xFF313136, light));
        Paint.end();
        Sprites.draw(card.id, Paint.x(x + 16), Paint.y(y + 27), 56 * s, true);
        float room = (card.switchable() ? 262 : 324) - 85, type = Type.canDraw(card.name) ? Math.max(16, Math.min(21, 21 * (room - 4) / Page.width(card.name, 21))) : 21;
        Page.text(Page.fit(card.name, type, room), x + 85, y + 28.7f + (21 - type) * 0.4f, type, Surface.TEXT);
        Page.text(Page.fit(inside && !overSwitch ? card.action() : card.note(), 17, room), x + 85, y + 63.9f, 17, Surface.QUIET);
        if (card.switchable()) Surface.toggle(Paint.x(x + 268), Paint.y(y + 43.5f), on, Surface.hover(card.name + card.group, on), overSwitch ? 1 : 0);
        if (inside && card.tip() != null) Page.tip(card.tip());
    }
}
