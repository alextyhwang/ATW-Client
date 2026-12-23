package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.lwjgl.input.Mouse;

/**
 * Every mod as a card: our own first, then Lunar's list with its order, search words and switches,
 * in the design's grid and filters.
 */
final class ModsPage {
    private static final List<String> FILTERS = List.of("All", "Enabled", "ATW", "HUD", "Combat", "Players", "World");
    private static final Set<String> COMBAT = ids("crosshair reach_display cps combo cooldowns hitbox hit_color damage_tint hurt_cam pvp_info one_seven_visuals tnt_countdown uhc_overlay shiny_pots toggle_sneak");
    private static final Set<String> PLAYERS = ids("level_head nametag 3d_skins nick_hider team_view tab chat mumble_link hypixel_mod hypixel_bedwars quickplay horse_stats freelook snaplook auto_text_hotkey");
    private static final Set<String> WORLD = ids("minimap time_changer coordinates weather_changer waypoints block_outline chunk_borders color_saturation fog fov lighting motion_blur particle_changer "
            + "sound_changer item_physics 2d_items glint_colorizer shulker_preview worldedit_cui zoom day_counter direction_hud skyblock neu sba replaymod screenshot");
    private static final long HOLD_NANOS = 350_000_000L;
    /** A heading and the gap below it. */
    private static final float HEADING = 38;
    private static final Map<Object, Card> CARDS = new WeakHashMap<>();
    private static final Scroll SCROLL = new Scroll();
    private static int filter;
    private static Card held;
    private static boolean onSwitch, dragging;
    private static long heldSince;
    private static float grabX, grabY, heldX, heldY;
    private static int slot;

    private ModsPage() {}

    private static Set<String> ids(String words) { return new HashSet<>(Arrays.asList(words.split(" "))); }

    /** What never changes about a mod, read once. */
    private static final class Card {
        final Object mod, toggle, order;
        /** Set for our own mods only; Lunar knows nothing about these. */
        final AtwMod own;
        final String id, name, category;
        final boolean ordered;
        final Object hover = new Object();

        Card(AtwMod own) {
            this.own = own;
            mod = order = null;
            toggle = new Object();
            id = own.id;
            name = own.name;
            category = own.switchable() ? "ATW" : "Always on";
            ordered = false;
        }

        Card(Object mod) {
            this.mod = mod;
            own = null;
            toggle = Lunar.call(mod, MOD_SWITCH);
            order = Lunar.call(mod, MOD_ORDER);
            Object details = Lunar.call(mod, MOD_DETAILS);
            String path = Lunar.call(details, "getLanguagePath");
            id = path.replaceFirst("^features\\.", "").replaceFirst("\\.details$", "").toLowerCase(Locale.ROOT);
            name = Lunar.call(details, "getName");
            Set<Object> tags = Lunar.call(details, MOD_CATEGORIES);
            // Lunar leaves mods it cannot place on the grid out of its numbering.
            ordered = tags.stream().noneMatch(tag -> "none".equals(tag.toString()));
            category = COMBAT.contains(id) ? "Combat" : PLAYERS.contains(id) ? "Players" : WORLD.contains(id) ? "World" : "HUD";
        }

        boolean on() { return own != null ? own.on() : Lunar.<Boolean>call(toggle, "get"); }

        void turn(boolean on) {
            if (own != null) own.turn(on);
            else Lunar.call(toggle, VALUE_SET, on);
        }

        boolean switchable() { return own == null || own.switchable(); }

        boolean locked() { return own == null && !((java.util.Optional<?>) Lunar.call(mod, MOD_LOCKED)).isEmpty(); }

        int index() { return ordered ? Lunar.<Integer>call(order, ORDER_INDEX) : Integer.MAX_VALUE; }

        long used() {
            Object use = Lunar.call(mod, MOD_USED);
            return use == null ? 0 : Lunar.<Long>call(use, "getLastModified");
        }
    }

    static void reset() {
        filter = 0;
        held = null;
        dragging = false;
        SCROLL.reset();
        AtwModPage.close();
    }

    static void wheel(int amount) {
        if (AtwModPage.shown()) AtwModPage.wheel(amount);
        else if (!dragging) SCROLL.wheel(amount);
    }

    private static List<Card> own() {
        List<Card> cards = new ArrayList<>();
        for (AtwMod mod : AtwMod.all()) cards.add(CARDS.computeIfAbsent(mod, ignored -> new Card(mod)));
        return cards;
    }

    private static List<Card> cards(Object page) {
        List<Object> shown = Lunar.get(page, PAGE_CARDS);
        List<Card> cards = new ArrayList<>(shown.size());
        for (Object component : ModsWindow.list(shown)) cards.add(CARDS.computeIfAbsent(Lunar.call(component, "getValue"), Card::new));
        return cards;
    }

    static int enabled(Object window) {
        int count = 0;
        for (Card card : own()) if (card.on()) count++;
        for (Card card : cards(Lunar.get(window, WINDOW_MODS))) if (card.on()) count++;
        return count;
    }

    static Object menuSettings() {
        return Lunar.call(Lunar.call(ModsWindow.client(ModsWindow.window()), CLIENT_SETTINGS), MENU_SETTINGS);
    }

    static void draw(Object page) {
        if (AtwModPage.shown()) { AtwModPage.draw(); return; }
        Object field = Lunar.get(page, PAGE_SEARCH), settings = menuSettings();
        ModsWindow.searchBar(field, "Search mods...");
        Page.filters(FILTERS, filter, 1233, chosen -> { filter = chosen; SCROLL.reset(); });

        String wanted = Lunar.<String>call(field, "getText").trim().toLowerCase(Locale.ROOT), sort = Lunar.call(Lunar.call(settings, MENU_SORT), "get").toString().toLowerCase(Locale.ROOT);
        boolean compact = Lunar.<Boolean>call(Lunar.call(settings, MENU_COMPACT), "get"), custom = !sort.contains("alphabet") && !sort.contains("modified");
        List<Card> own = own(), cards = cards(page);
        if (custom) cards.sort(Comparator.comparingInt(Card::index));
        else if (sort.contains("alphabet")) cards.sort(Comparator.comparing(card -> card.name));
        else cards.sort(Comparator.comparingLong(card -> -card.used()));
        boolean movable = custom && filter == 0 && wanted.isEmpty() && !Lunar.<Boolean>call(Lunar.call(settings, MENU_LOCKED), "get");
        for (List<Card> list : List.of(own, cards)) {
            list.removeIf(card -> !matches(card, wanted));
            // A mod called that comes before one that only mentions it.
            if (!wanted.isEmpty()) list.sort(Comparator.comparing(card -> !card.name.toLowerCase(Locale.ROOT).contains(wanted)));
        }

        float height = compact ? 58 : 110, step = height + 15;
        boolean headed = !own.isEmpty() && !cards.isEmpty();
        // Where each list starts, counted from the top of the page.
        float first = headed ? HEADING : 0, second = headed ? first + (own.size() + 2) / 3 * step + HEADING : 0;
        drag(cards, movable, step, second);
        SCROLL.measure((headed ? second : 0) + ((headed || own.isEmpty() ? cards : own).size() + 2) / 3 * step - 15 + 9, 378);
        Page.clip(ModsWindow.LEFT, 256, ModsWindow.WIDTH, 378);
        if (headed) {
            OptionsPage.heading("ATW", ModsWindow.LEFT, 256 - SCROLL.at());
            OptionsPage.heading("Lunar", ModsWindow.LEFT, 256 - SCROLL.at() + second - HEADING);
        }
        grid(own, first, step, height, compact, wanted);
        grid(cards, second, step, height, compact, wanted);
        if (dragging) card(held, design(Page.mouseX, true) - grabX, design(Page.mouseY, false) - grabY, height, compact, false, "");
        Page.unclip();
        SCROLL.bar(1256, 256, 378);
        if (cards.isEmpty() && own.isEmpty()) empty(field);
    }

    private static void grid(List<Card> cards, float from, float step, float height, boolean compact, String wanted) {
        for (int i = 0; i < cards.size(); i++) {
            float x = ModsWindow.LEFT + 355 * (i % 3), y = 256 - SCROLL.at() + from + step * (i / 3);
            if (y > 634 || y + height + 4 < 256) continue;
            Card card = cards.get(i);
            if (dragging && card == held) Page.rect(x, y, 340, height, 0xFF1E1E21);
            else card(card, x, y, height, compact, true, wanted);
        }
    }

    private static void empty(Object field) {
        Page.text("No matching mods", 720 - Page.width("No matching mods", 24) / 2, 372, 24, Surface.TEXT);
        Page.small("Clear filters", 654, 420, 132, false, "Clear filters", button -> { filter = 0; Lunar.call(field, "setText", ""); });
    }

    private static boolean matches(Card card, String wanted) {
        String chosen = FILTERS.get(filter);
        if (filter == 1 && !card.on() || filter > 1 && !(card.own != null ? "ATW" : card.category).equals(chosen)) return false;
        if (wanted.isEmpty() || card.name.toLowerCase(Locale.ROOT).contains(wanted)) return true;
        return card.own != null ? card.own.find(wanted) != null : Lunar.<Boolean>call(card.order, ORDER_MATCHES, wanted.replaceAll("\\s", ""));
    }

    private static void card(Card card, float x, float y, float height, boolean compact, boolean live, String wanted) {
        float s = Paint.s, left = Paint.x(x), top = Paint.y(y);
        boolean inside = live && !dragging && Page.over(x, y, 340, height), locked = card.locked(), on = card.on(), overSwitch = inside && card.switchable() && Page.over(x + 254, y, 86, height);
        if (live) Page.area(x, y, 340, height, button -> {
            held = card;
            onSwitch = overSwitch;
            heldSince = System.nanoTime();
            heldX = x;
            heldY = y;
            grabX = design(Page.mouseX, true) - x;
            grabY = design(Page.mouseY, false) - y;
        });
        float light = Surface.light(Surface.hover(card.hover, inside && !overSwitch), false);
        Paint.begin();
        if (!live) Paint.softShadow(left, top + 9 * s, 340 * s, height * s, 24 * s, 0x88070612);
        Paint.rect(left, top + height * s, 340 * s, 4 * s, 0xFF19191D);
        Paint.gradient(left, top, 340 * s, height * s, Paint.brighten(0xFF3C3C41, light), Paint.brighten(0xFF313136, light));
        Paint.end();
        float icon = compact ? 36 : 56, words = compact ? 65 : 85;
        Sprites.draw(Sprites.has(card.id) ? card.id : "missing", Paint.x(x + 16), Paint.y(y + (height - icon) / 2), icon * s, true);
        float room = (card.switchable() ? 262 : 324) - words, type = Type.canDraw(card.name) ? Math.max(16, Math.min(21, 21 * (room - 4) / Page.width(card.name, 21))) : 21;
        String name = Page.fit(card.name, type, room);
        float down = (21 - type) * 0.4f;
        if (compact) Page.text(name, x + words, y + 19 + down, type, Surface.TEXT);
        else {
            Page.text(name, x + words, y + 28.7f + down, type, Surface.TEXT);
            // Says why a card is here when its name does not.
            AtwMod.Setting found = card.own == null || wanted.isEmpty() || card.name.toLowerCase(Locale.ROOT).contains(wanted) ? null : card.own.find(wanted);
            Page.text(inside && !overSwitch ? "Options" : locked ? "Locked by server" : found != null ? Page.fit(found.name, 17, room) : card.category, x + words, y + 63.9f, 17, Surface.QUIET);
        }
        if (card.switchable()) Surface.toggle(Paint.x(x + 268), Paint.y(y + (height - 23) / 2), on, Surface.hover(card.toggle, on), overSwitch ? 1 : 0);
        if (inside && locked) Page.tip(on ? "This server keeps " + card.name + " on." : "This server does not allow " + card.name + ".");
    }

    private static float design(float pixel, boolean across) {
        return (pixel - (across ? Paint.windowWidth() : Paint.windowHeight()) / 2) / Paint.s + (across ? Paint.DESIGN_WIDTH : Paint.DESIGN_HEIGHT) / 2;
    }

    /** Holding a card for a moment picks it up; the others make room under the pointer. */
    private static void drag(List<Card> cards, boolean movable, float step, float from) {
        if (held == null) return;
        if (!Mouse.isButtonDown(0)) { if (dragging) drop(cards); return; }
        if (!dragging && (!movable || !held.ordered || System.nanoTime() - heldSince < HOLD_NANOS)) return;
        dragging = true;
        float y = design(Page.mouseY, false);
        if (y < 276) SCROLL.by(-9);
        else if (y > 614) SCROLL.by(9);
        int column = Math.max(0, Math.min(2, (int) ((design(Page.mouseX, true) - ModsWindow.LEFT) / 355)));
        int row = Math.max(0, (int) ((y - 256 + SCROLL.at() - from) / step));
        cards.remove(held);
        long ordered = cards.stream().filter(card -> card.ordered).count();
        slot = (int) Math.min(ordered, row * 3L + column);
        cards.add(slot, held);
    }

    private static void drop(List<Card> cards) {
        cards.remove(held);
        cards.add(Math.min(slot, cards.size()), held);
        int index = 0;
        for (Card card : cards) if (card.ordered) Lunar.call(card.order, ORDER_SET, index++);
        Lunar.call(Lunar.call(ModsWindow.client(ModsWindow.window()), CLIENT_MODS), SAVE);
        held = null;
        dragging = false;
    }

    /** A click counts when it ends on the card it began on. */
    static boolean release() {
        Card card = held;
        if (card == null || dragging) return false;
        held = null;
        if (!Page.over(heldX, heldY, 340, 110)) return false;
        if (onSwitch) card.turn(!card.on());
        else if (card.own != null) AtwModPage.open(card.own);
        else {
            Object use = Lunar.call(card.mod, MOD_USED), window = ModsWindow.window();
            if (use != null) Lunar.call(use, "setLastModified", System.currentTimeMillis());
            ModsWindow.show(Lunar.create(Lunar.type(window, MOD_PAGE), window, card.mod), 0);
            OptionsPage.reset();
        }
        return true;
    }
}
