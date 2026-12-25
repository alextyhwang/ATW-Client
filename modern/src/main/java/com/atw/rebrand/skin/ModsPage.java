package com.atw.rebrand.skin;

import com.atw.modern.ModList;
import com.atw.modern.link.LunarMods;
import com.atw.modern.link.OtherMods;
import com.atw.modern.old.Keyboard;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Every mod as a card, whoever made it: ours, the player's own Fabric mods and Lunar's. Laid out as on 1.8.9. */
final class ModsPage {
    /** Where the names of the parts end. */
    private static float right() { return Room.right - 60; }
    private static final float HEIGHT = ModCard.HEIGHT, STEP = ModCard.STEP;
    private static final Scroll SCROLL = new Scroll();
    private static final ModSections<Card> SECTIONS = new ModSections<>();
    /** The parts that have a mod in this game. */
    private static final List<String> NAMES = new ArrayList<>();
    private static TextBox search = new TextBox();

    private ModsPage() {}

    /** One card. The kinds differ only in where their switch and settings are. */
    private abstract static class Card {
        /** id names the icon, key the words of the search. */
        String id, key, name, category;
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

        /** Whose card it is, for the search of the Settings tab: ours or Lunar's. */
        ModList.Mod ours;
        LunarMods.Mod lunar;

        boolean locked() { return lunar != null && !lunar.allowed; }

        /** What the search says about it. */
        Search.Hit hit;

        Search.Hit fit(Search search) { return ModCard.fit(search, this.key, name, about.line, face.ours, () -> inside(search)); }

        /** The setting that fits a search, an empty word for another reason to be found, or null. */
        String inside(Search search) { return null; }
    }

    private static Card own(ModList.Mod mod) {
        Card card = new Card() {
            boolean on() { return mod.on(); }

            void turn(boolean on) { mod.flipAll(); }

            void open() { OptionRows.open(this::on, switchable() ? this::turn : null, mod.name, id, note(), about, OptionRows.own(mod)); }

            boolean switchable() { return mod.switchable(); }

            String note() { return mod.broken() != null ? mod.broken() : ""; }

            boolean warns() { return mod.broken() != null; }

            String tip() { return mod.broken() != null ? "It stopped working and switched itself off. Turn it on again in its options." : null; }

            @Override String inside(Search search) { return setting(mod, search); }
        };
        card.id = card.key = mod.id;
        card.ours = mod;
        card.name = mod.name;
        card.category = ModSections.of("atw", mod.id);
        card.face.ours = true;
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
        card.key = mod.id;
        card.id = Sprites.has(mod.id) ? mod.id : "missing";
        card.name = mod.name;
        card.category = ModSections.of("fabric", mod.id);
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

            @Override String inside(Search search) {
                String ours = OptionRows.oneMap(mod.id) ? setting(ModList.MINIMAP, search) : null;
                // Lunar has a few search words of its own.
                return ours != null ? ours : mod.words.stream().filter(word -> search.fit("", word, "") != null).findFirst().orElse(null);
            }
        };
        card.key = id;
        card.lunar = mod;
        card.id = Sprites.has(id) ? id : "missing";
        card.name = mod.name;
        card.category = ModSections.of(id);
        card.face.ours = OptionRows.oneMap(mod.id);
        card.about = OptionRows.oneMap(mod.id) ? ModAbout.find("atw", id, "newer").add("", "Modified by ATW Overlay") : ModAbout.find("lunar", id, "newer");
        if (card.about == null) card.about = ModAbout.of(mod.name, mod.text);
        return card;
    }

    private static String setting(ModList.Mod mod, Search search) {
        List<OptionRows.Row> rows = new ArrayList<>(OptionRows.own(mod));
        rows.removeIf(row -> !row.fits(search));
        return rows.stream().min(Comparator.comparingInt(OptionRows.Row::rank)).map(row -> row.name).orElse(null);
    }

    // ---- For the search of the Settings tab ----

    /** Not read for it: thousands of single sounds, and the parts of two mods that have a card for each. */
    private static final List<String> APART = List.of("SOUND_CHANGER", "SKYBLOCK_", "PARTICLE_CHANGER_");
    /** Lunar's page answers one question after the other. */
    private static final int ASKED = 12;
    private static List<FoundMods.Entry> mods = List.of(), inside = List.of();
    private static List<LunarMods.Mod> modsOf;
    /** The answers the settings were made of, by mod. */
    private static final java.util.Map<String, List<LunarMods.Option>> ANSWERS = new java.util.HashMap<>();
    private static final java.util.Map<String, List<FoundMods.Entry>> SETTINGS = new java.util.LinkedHashMap<>();

    private static final class Found extends FoundMods.Entry {
        final Card card;

        Found(Card card) {
            super(String.valueOf(card.key), card.name, card.about.line, "");
            this.card = card;
        }

        @Override Boolean on() { return card.switchable() ? card.on() : null; }

        @Override void flip() { card.turn(!card.on()); }

        @Override void open() { ModsWindow.toMods(card::open); }

        @Override String locked() { return card.locked() ? card.note() : ""; }
    }

    private static final class Inside extends FoundMods.Entry {
        private final Card card;
        private final OptionRows.Row row;

        Inside(Card card, OptionRows.Row row) {
            super(row.id, row.name, "", card.name);
            this.card = card;
            this.row = row;
        }

        @Override Boolean on() { return row.kind == OptionRows.Kind.SWITCH ? row.on() : null; }

        @Override void flip() { row.flip(); }

        @Override void open() { ModsWindow.toMods(() -> { card.open(); OptionRows.look(name); }); }
    }

    static List<FoundMods.Entry> mods() {
        collect();
        if (modsOf == read && !mods.isEmpty()) return mods;
        modsOf = read;
        mods = new ArrayList<>();
        ANSWERS.clear();
        SETTINGS.clear();
        for (List<Card> list : List.of(OWN, YOURS, LUNAR)) for (Card card : list) mods.add(new Found(card));
        for (Card card : OWN) SETTINGS.put(card.key, inside(card, OptionRows.own(card.ours)));
        return mods;
    }

    private static List<FoundMods.Entry> inside(Card card, List<OptionRows.Row> rows) {
        List<FoundMods.Entry> made = new ArrayList<>();
        for (OptionRows.Row row : rows) if (row.kind != OptionRows.Kind.HEADING) made.add(new Inside(card, row));
        return made;
    }

    /** The settings inside the mods, as far as Lunar has told them. Each call asks for a few more. */
    static List<FoundMods.Entry> inside() {
        boolean changed = inside.isEmpty();
        int waiting = 0;
        for (Card card : LUNAR) {
            List<LunarMods.Mod> parts = new ArrayList<>(card.lunar.children);
            parts.add(0, card.lunar);
            for (LunarMods.Mod part : parts) {
                if (waiting >= ASKED || APART.stream().anyMatch(part.id::startsWith)) continue;
                List<LunarMods.Option> now = LunarMods.options(part.id);
                if (now == null) waiting++;
                if (now == null || ANSWERS.put(part.id, now) == now) continue;
                changed = true;
                SETTINGS.put(part.id, inside(card, OptionRows.oneMap(part.id) ? OptionRows.minimap(now) : OptionRows.all(now)));
            }
        }
        if (changed) {
            inside = new ArrayList<>();
            SETTINGS.values().forEach(inside::addAll);
        }
        return inside;
    }

    private static final List<Card> OWN = new ArrayList<>(), YOURS = new ArrayList<>(), LUNAR = new ArrayList<>();
    private static List<LunarMods.Mod> read;

    private static void collect() {
        if (OWN.isEmpty()) {
            for (ModList.Mod mod : ModList.ALL) OWN.add(own(mod));
            for (OtherMods.Entry mod : OtherMods.all()) YOURS.add(yours(mod));
            YOURS.sort(Comparator.comparing(card -> card.name.toLowerCase(Locale.ROOT)));
            for (String name : ModSections.NAMES)
                if (!name.equals(ModSections.YOURS) && !name.equals(ModSections.PERFORMANCE) || YOURS.stream().anyMatch(card -> card.category.equals(name))) NAMES.add(name);
        }
        List<LunarMods.Mod> now = LunarMods.all();
        if (now == read) return;
        read = now;
        LUNAR.clear();
        // Staff tools only show up for staff on 1.8.9 too.
        for (LunarMods.Mod mod : now) if (!mod.id.startsWith("STAFF_")) LUNAR.add(lunar(mod));
    }

    static void reset() {
        SECTIONS.reset();
        search = new TextBox();
        SCROLL.reset();
        OptionRows.close();
    }

    static void wheel(int amount) {
        if (OptionRows.shown()) OptionRows.wheel(amount);
        else {
            SECTIONS.follow();
            SCROLL.wheel(amount);
        }
    }

    /** The key or letter being handed out. False leaves Escape to the window. */
    static boolean typed() {
        if (OptionRows.shown()) return OptionRows.typed();
        if (Keyboard.key == 256 && !search.focused()) return false;
        // Typing searches right away, without a click on the field first.
        if (Keyboard.letter != 0) search.focus(true);
        search.key(Keyboard.letter, Keyboard.key);
        SECTIONS.follow();
        SCROLL.reset();
        return true;
    }

    static void draw() {
        ShaderPictures.frame();
        if (OptionRows.shown()) { OptionRows.draw(); return; }
        collect();
        Page.area(Room.left, Room.top, Room.width, Room.end - Room.top, button -> search.focus(false));
        Page.rect(Room.left, Room.top, Room.width, Room.BAR, 0xFF1B1B1E);
        ModsWindow.searchIcon(Room.left + Room.INSET);
        List<String> names = NAMES;
        float room = ModSections.room(names, right());
        Page.area(Room.left + 8, Room.top, room + 46, Room.BAR, button -> search.focus(true));
        if (search.text().isEmpty() && !search.focused()) Page.line(ModSections.HINT, Room.left + Room.INSET + 34, Room.middle, Type.BAR, 0xFFACACB7);
        else search.draw(Room.left + Room.INSET + 34, Page.top(Room.middle, Type.BAR), room, Type.BAR, false);
        if (com.atw.modern.menu.Menus.canArrange()) Page.icon(Icon.MOVE, Room.right - 52, Room.middle - 22, 44, "Move what is on your screen", button -> { Sounds.play("click"); com.atw.modern.menu.Menus.arrange(); });

        String wanted = search.text().trim();
        List<Card> all = new ArrayList<>();
        for (List<Card> list : List.of(OWN, YOURS, LUNAR)) for (Card card : list) if (!SECTIONS.enabled() || card.on() && card.switchable()) all.add(card);
        List<Card> shown = wanted.isEmpty() ? all : Search.rows(wanted, typed -> all.stream().filter(card -> (card.hit = card.fit(typed)) != null).sorted(Comparator.comparingInt(card -> card.hit.rank())).toList());
        SECTIONS.lay(shown, card -> card.category, !wanted.isEmpty(), STEP, SCROLL);
        SECTIONS.bar(names, right(), SCROLL, search::clear, () -> Sounds.play("click"));
        // Room for a card that grows.
        Page.clip(Room.left - 4, Room.list - 4, Room.width + 8, Room.view + 8);
        for (ModSections.Part<Card> part : SECTIONS.parts()) {
            float y = Room.list - SCROLL.at() + part.top();
            if (SECTIONS.headed()) {
                if (y > Room.list - 30 && y < Room.end) OptionRows.heading(part.name(), Room.left, y);
                y += ModSections.HEADING;
            }
            for (int n = 0; n < part.cards().size(); n++) {
                float top = y + STEP * (n / Room.columns());
                if (top <= Room.end && top + HEIGHT + 4 >= Room.list) card(part.cards().get(n), !wanted.isEmpty(), Room.left + (Room.card() + Room.GAP) * (n % Room.columns()), top);
            }
        }
        Page.unclip();
        SCROLL.bar( Room.list, Room.view);
        if (shown.isEmpty()) {
            Page.text("No matching mods", 720 - Page.width("No matching mods", Type.ROW) / 2, 373, Type.ROW, Surface.TEXT);
            Page.small("Clear filters", 654, 409, 132, false, "Clear filters", button -> { SECTIONS.reset(); search.clear(); });
        } else if (LUNAR.isEmpty() && wanted.isEmpty()) {
            // In a strip of its own, or it would stand on the cards.
            Page.rect(Room.left - 4, Room.end - 28, Room.width + 8, 28, 0xFF252526);
            Page.text("Loading the mods...", Room.left, Room.end - 18, Type.NOTE, Surface.QUIET);
        }
    }

    private static void card(Card card, boolean searched, float x, float y) {
        boolean inside = Page.over(x, y, Room.card(), HEIGHT), on = card.on();
        Page.area(x, y, Room.card(), HEIGHT, button -> {
            Sounds.play("click");
            if (card.switchable() && ModCard.overSwitch(x, y, HEIGHT, false)) card.turn(!on);
            else card.open();
        });
        ModCard face = card.face;
        face.icon = card.id;
        face.name = card.name;
        face.about = card.about;
        face.state = card.note();
        face.also = searched && card.hit != null ? card.hit.also() : "";
        face.warns = card.warns();
        face.on = on;
        face.switchable = card.switchable();
        face.key = card;
        face.toggle = face;
        face.draw(x, y, HEIGHT, false, true, inside);
        if (inside && card.tip() != null) Page.tip(card.tip());
    }
}
