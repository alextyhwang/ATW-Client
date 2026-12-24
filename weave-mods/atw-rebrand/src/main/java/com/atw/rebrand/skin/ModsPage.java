package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import org.lwjgl.input.Mouse;

/** Every mod as a card, ours and Lunar's with its switches, search words and order, in the parts of {@link ModSections}. */
final class ModsPage {
    private static final List<String> NAMES = ModSections.NAMES.stream().filter(name -> !name.equals(ModSections.YOURS)).toList();
    /** Where the names of the parts end. */
    private static final float RIGHT = 1187;
    private static final long HOLD_NANOS = 350_000_000L;
    private static final Map<Object, Card> CARDS = new WeakHashMap<>();
    private static final Scroll SCROLL = new Scroll();
    private static final ModSections<Card> SECTIONS = new ModSections<>();
    private static Card held;
    private static boolean onSwitch, dragging;
    private static long heldSince;
    private static float grabX, grabY, heldX, heldY;
    private static int slot;

    private ModsPage() {}

    /** What never changes about a mod, read once. */
    private static final class Card {
        final Object mod, toggle, order;
        /** Set for our own mods only; Lunar knows nothing about these. */
        final AtwMod own;
        /** Our page for one of Lunar's mods, or null. */
        final AtwMod page;
        final String id, name, category;
        final boolean ordered;
        final ModAbout about;
        final ModCard face = new ModCard();

        Card(AtwMod own) {
            this.own = own;
            page = null;
            mod = order = null;
            toggle = new Object();
            id = own.id;
            name = own.name;
            category = ModSections.of("atw", id);
            ordered = false;
            ModAbout words = ModAbout.find("atw", id, "1.8.9");
            about = words == null ? ModAbout.of(name, own.about) : words;
        }

        Card(Object mod) {
            this.mod = mod;
            own = null;
            toggle = Lunar.call(mod, MOD_SWITCH);
            order = Lunar.call(mod, MOD_ORDER);
            Object details = Lunar.call(mod, MOD_DETAILS);
            id = id(details);
            name = Lunar.call(details, "getName");
            Set<Object> tags = Lunar.call(details, MOD_CATEGORIES);
            // Lunar leaves mods it cannot place on the grid out of its numbering.
            ordered = tags.stream().noneMatch(tag -> "none".equals(tag.toString()));
            category = ModSections.of(id);
            if (!ModSections.knows(id)) com.atw.rebrand.ATWRebrand.log("No place on the Mods page for " + id);
            page = AtwMod.all().stream().filter(each -> each.lunar.equals(id)).findFirst().orElse(null);
            ModAbout ours = page == null ? null : ModAbout.find("atw", page.id, "1.8.9");
            about = ours == null ? lunar(id, name, details) : ours.add("", page.credit);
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

    static String id(Object details) { return Lunar.<String>call(details, "getLanguagePath").replaceFirst("^features\\.", "").replaceFirst("\\.details$", "").toLowerCase(Locale.ROOT); }

    /** Our words for one of Lunar's mods, or its own where we have none, and who made it. */
    static ModAbout lunar(String id, String name, Object details) {
        ModAbout about = ModAbout.find("lunar", id, "1.8.9");
        String text = Lunar.call(details, "getDescription");
        if (about == null) about = ModAbout.of(name, text == null || text.equals("description") ? "" : text);
        java.util.Collection<String> authors = Lunar.call(details, MOD_AUTHORS);
        return authors == null || authors.isEmpty() ? about : about.add("By", String.join(", ", authors));
    }

    static void reset() {
        SECTIONS.reset();
        held = null;
        dragging = false;
        SCROLL.reset();
        AtwModPage.close();
    }

    static void wheel(int amount) {
        if (AtwModPage.shown()) AtwModPage.wheel(amount);
        else if (!dragging) {
            SECTIONS.follow();
            SCROLL.wheel(amount);
        }
    }

    private static List<Card> own() {
        List<Card> cards = new ArrayList<>();
        for (AtwMod mod : AtwMod.all()) if (mod.lunar.isEmpty()) cards.add(CARDS.computeIfAbsent(mod, ignored -> new Card(mod)));
        return cards;
    }

    private static List<Card> cards(Object page) {
        List<Object> shown = Lunar.get(page, PAGE_CARDS);
        List<Card> cards = new ArrayList<>(shown.size());
        for (Object component : ModsWindow.list(shown)) cards.add(CARDS.computeIfAbsent(Lunar.call(component, "getValue"), Card::new));
        return cards;
    }

    static Object menuSettings() {
        return Lunar.call(Lunar.call(ModsWindow.client(ModsWindow.window()), CLIENT_SETTINGS), MENU_SETTINGS);
    }

    static void draw(Object page) {
        ShaderPictures.frame();
        if (AtwModPage.shown()) { AtwModPage.draw(); return; }
        Object field = Lunar.get(page, PAGE_SEARCH), settings = menuSettings();
        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        ModsWindow.search(field, ModSections.HINT, ModsWindow.LEFT + ModsWindow.INSET, ModSections.room(NAMES, RIGHT));
        Page.icon(Icon.MOVE, 1196, ModsWindow.MIDDLE - 21, 42, 20, "Move what is on your screen", button -> HudEditor.open());

        String wanted = Lunar.<String>call(field, "getText").trim().toLowerCase(Locale.ROOT), sort = Lunar.call(Lunar.call(settings, MENU_SORT), "get").toString().toLowerCase(Locale.ROOT);
        boolean compact = Lunar.<Boolean>call(Lunar.call(settings, MENU_COMPACT), "get"), custom = !sort.contains("alphabet") && !sort.contains("modified");
        List<Card> cards = cards(page);
        if (custom) cards.sort(Comparator.comparingInt(Card::index));
        else if (sort.contains("alphabet")) cards.sort(Comparator.comparing(card -> card.name));
        else cards.sort(Comparator.comparingLong(card -> -card.used()));
        boolean movable = custom && !SECTIONS.enabled() && wanted.isEmpty() && !Lunar.<Boolean>call(Lunar.call(settings, MENU_LOCKED), "get");
        cards.addAll(0, own());
        cards.removeIf(card -> !matches(card, wanted));
        // A mod called that comes before one that only mentions it.
        if (!wanted.isEmpty()) cards.sort(Comparator.comparing(card -> !card.name.toLowerCase(Locale.ROOT).contains(wanted)));

        float height = compact ? ModCard.COMPACT : ModCard.HEIGHT, step = height + 15;
        drag(cards, movable, step);
        SECTIONS.lay(cards, card -> card.category, !wanted.isEmpty(), step, SCROLL);
        SECTIONS.bar(NAMES, RIGHT, SCROLL, () -> Lunar.call(field, "setText", ""), () -> {});
        // Room for a card that grows.
        Page.clip(ModsWindow.LEFT - 5, ModsWindow.LIST - 5, ModsWindow.WIDTH + 10, ModsWindow.VIEW + 10);
        for (ModSections.Part<Card> part : SECTIONS.parts()) {
            float y = ModsWindow.LIST - SCROLL.at() + part.top();
            if (SECTIONS.headed()) {
                if (y > ModsWindow.TOP && y < ModsWindow.END) OptionsPage.heading(part.name(), ModsWindow.LEFT, y);
                y += ModSections.HEADING;
            }
            grid(part.cards(), y, step, height, compact, wanted);
        }
        if (dragging) card(held, design(Page.mouseX, true) - grabX, design(Page.mouseY, false) - grabY, height, compact, false, "");
        Page.unclip();
        SCROLL.bar(1256, ModsWindow.LIST, ModsWindow.VIEW);
        if (cards.isEmpty()) empty(field);
    }

    private static void grid(List<Card> cards, float from, float step, float height, boolean compact, String wanted) {
        for (int i = 0; i < cards.size(); i++) {
            float x = ModsWindow.LEFT + (ModCard.width() + ModCard.GAP) * (i % ModCard.columns()), y = from + step * (i / ModCard.columns());
            if (y > ModsWindow.END || y + height + 4 < ModsWindow.LIST) continue;
            Card card = cards.get(i);
            if (dragging && card == held) Page.rect(x, y, ModCard.width(), height, 0xFF1E1E21);
            else card(card, x, y, height, compact, true, wanted);
        }
    }

    private static void empty(Object field) {
        Page.text("No matching mods", 720 - Page.width("No matching mods", 24) / 2, 372, 24, Surface.TEXT);
        Page.small("Clear filters", 654, 420, 132, false, "Clear filters", button -> { SECTIONS.reset(); Lunar.call(field, "setText", ""); });
    }

    private static boolean matches(Card card, String wanted) {
        if (SECTIONS.enabled() && !card.on()) return false;
        if (ModCard.asksForOurs(wanted) && (card.own != null || card.page != null)) return true;
        if (wanted.isEmpty() || card.name.toLowerCase(Locale.ROOT).contains(wanted) || card.about.line.toLowerCase(Locale.ROOT).contains(wanted)) return true;
        return card.own != null ? card.own.find(wanted) != null : card.page != null && card.page.find(wanted) != null || Lunar.<Boolean>call(card.order, ORDER_MATCHES, wanted.replaceAll("\\s", ""));
    }

    private static void card(Card card, float x, float y, float height, boolean compact, boolean live, String wanted) {
        boolean inside = live && !dragging && Page.over(x, y, ModCard.width(), height), locked = card.locked(), overSwitch = inside && card.switchable() && ModCard.overSwitch(x, y, height, compact);
        ModCard face = card.face;
        if (live) Page.area(x, y, ModCard.width(), height, button -> {
            held = card;
            onSwitch = overSwitch;
            heldSince = System.nanoTime();
            heldX = x;
            heldY = y;
            grabX = design(Page.mouseX, true) - x;
            grabY = design(Page.mouseY, false) - y;
        });
        // Says why a card is here when neither its name nor its line does.
        AtwMod.Setting found = card.own == null || wanted.isEmpty() || (card.name + " " + card.about.line).toLowerCase(Locale.ROOT).contains(wanted) ? null : card.own.find(wanted);
        face.icon = card.id;
        face.name = card.name;
        face.about = card.about;
        face.state = locked ? "Locked by server" : found != null ? found.name : "";
        face.on = card.on();
        face.switchable = card.switchable();
        face.ours = card.own != null || card.page != null;
        face.key = card;
        face.toggle = card.toggle;
        face.draw(x, y, height, compact, live, inside);
        if (inside && locked) Page.tip(face.on ? "This server keeps " + card.name + " on." : "This server does not allow " + card.name + ".");
        else if (inside && compact) Page.tip(card.about.line);
    }

    private static float design(float pixel, boolean across) {
        return (pixel - (across ? Paint.windowWidth() : Paint.windowHeight()) / 2) / Paint.s + (across ? Paint.DESIGN_WIDTH : Paint.DESIGN_HEIGHT) / 2;
    }

    /** Holding a card for a moment picks it up; the others of its part make room under the pointer. */
    private static void drag(List<Card> cards, boolean movable, float step) {
        if (held == null) return;
        if (!Mouse.isButtonDown(0)) { if (dragging) drop(cards); return; }
        if (!dragging && (!movable || !held.ordered || System.nanoTime() - heldSince < HOLD_NANOS)) return;
        dragging = true;
        SECTIONS.follow();
        float y = design(Page.mouseY, false), from = ModSections.HEADING;
        if (y < ModsWindow.LIST + 20) SCROLL.by(-9);
        else if (y > ModsWindow.END - 20) SCROLL.by(9);
        // The parts are where they were in the last frame: moving a card inside its own changes none of them.
        for (ModSections.Part<Card> part : SECTIONS.parts()) if (part.name().equals(held.category)) from += part.top();
        int column = Math.max(0, Math.min(ModCard.columns() - 1, (int) ((design(Page.mouseX, true) - ModsWindow.LEFT) / (ModCard.width() + ModCard.GAP))));
        int row = Math.max(0, (int) ((y - ModsWindow.LIST + SCROLL.at() - from) / step));
        slot = row * ModCard.columns() + column;
        place(cards);
    }

    private static void place(List<Card> cards) { ModSections.move(cards, card -> card.ordered && card.category.equals(held.category), held, slot); }

    private static void drop(List<Card> cards) {
        place(cards);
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
        if (!Page.over(heldX, heldY, ModCard.width(), ModCard.HEIGHT)) return false;
        if (onSwitch) card.turn(!card.on());
        else if (card.own != null || card.page != null) AtwModPage.open(card.own != null ? card.own : card.page, card.about);
        else {
            Object use = Lunar.call(card.mod, MOD_USED), window = ModsWindow.window();
            if (use != null) Lunar.call(use, "setLastModified", System.currentTimeMillis());
            ModsWindow.show(Lunar.create(Lunar.type(window, MOD_PAGE), window, card.mod), 0);
            OptionsPage.reset();
        }
        return true;
    }
}
