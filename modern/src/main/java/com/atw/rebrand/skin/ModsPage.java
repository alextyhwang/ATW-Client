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
    private static final float RIGHT = 1187;
    private static final float HEIGHT = ModCard.HEIGHT, STEP = ModCard.STEP;
    private static final Scroll SCROLL = new Scroll();
    private static final ModSections<Card> SECTIONS = new ModSections<>();
    /** The parts that have a mod in this game. */
    private static final List<String> NAMES = new ArrayList<>();
    private static TextBox search = new TextBox();

    private ModsPage() {}

    /** One card. The kinds differ only in where their switch and settings are. */
    private abstract static class Card {
        String id, name, category;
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

        boolean finds(String wanted) { return face.ours && ModCard.asksForOurs(wanted) || (name + " " + about.line).toLowerCase(Locale.ROOT).contains(wanted); }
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
        };
        card.id = mod.id;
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

            boolean finds(String wanted) { return super.finds(wanted) || mod.words.stream().anyMatch(word -> word.toLowerCase(Locale.ROOT).contains(wanted)); }
        };
        card.id = Sprites.has(id) ? id : "missing";
        card.name = mod.name;
        card.category = ModSections.of(id);
        card.face.ours = OptionRows.oneMap(mod.id);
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
        Page.area(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.END - ModsWindow.TOP, button -> search.focus(false));
        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        ModsWindow.searchIcon(ModsWindow.LEFT + ModsWindow.INSET);
        List<String> names = NAMES;
        float room = ModSections.room(names, RIGHT);
        Page.area(201, ModsWindow.TOP, room + 46, ModsWindow.BAR, button -> search.focus(true));
        if (search.text().isEmpty() && !search.focused()) Page.line(ModSections.HINT, ModsWindow.LEFT + ModsWindow.INSET + 34, ModsWindow.MIDDLE, Type.BAR, 0xFFACACB7);
        else search.draw(ModsWindow.LEFT + ModsWindow.INSET + 34, Page.top(ModsWindow.MIDDLE, Type.BAR), room, Type.BAR, false);
        if (com.atw.modern.menu.Menus.canArrange()) Page.icon(Icon.MOVE, 1196, ModsWindow.MIDDLE - 21, 42, 20, "Move what is on your screen", button -> { Sounds.play("click"); com.atw.modern.menu.Menus.arrange(); });

        String wanted = search.text().trim().toLowerCase(Locale.ROOT);
        List<Card> shown = new ArrayList<>();
        for (List<Card> list : List.of(OWN, YOURS, LUNAR)) for (Card card : list)
            if ((!SECTIONS.enabled() || card.on() && card.switchable()) && (wanted.isEmpty() || card.finds(wanted))) shown.add(card);
        // A mod called that comes before one that only mentions it.
        if (!wanted.isEmpty()) shown.sort(Comparator.comparing(card -> !card.name.toLowerCase(Locale.ROOT).contains(wanted)));
        SECTIONS.lay(shown, card -> card.category, !wanted.isEmpty(), STEP, SCROLL);
        SECTIONS.bar(names, RIGHT, SCROLL, search::clear, () -> Sounds.play("click"));
        // Room for a card that grows.
        Page.clip(ModsWindow.LEFT - 5, ModsWindow.LIST - 5, ModsWindow.WIDTH + 10, ModsWindow.VIEW + 10);
        for (ModSections.Part<Card> part : SECTIONS.parts()) {
            float y = ModsWindow.LIST - SCROLL.at() + part.top();
            if (SECTIONS.headed()) {
                if (y > 200 && y < ModsWindow.END) OptionRows.heading(part.name(), ModsWindow.LEFT, y);
                y += ModSections.HEADING;
            }
            for (int n = 0; n < part.cards().size(); n++) {
                float top = y + STEP * (n / ModCard.columns());
                if (top <= ModsWindow.END && top + HEIGHT + 4 >= ModsWindow.LIST) card(part.cards().get(n), ModsWindow.LEFT + (ModCard.width() + ModCard.GAP) * (n % ModCard.columns()), top);
            }
        }
        Page.unclip();
        SCROLL.bar(1256, ModsWindow.LIST, ModsWindow.VIEW);
        if (shown.isEmpty()) {
            Page.text("No matching mods", 720 - Page.width("No matching mods", 24) / 2, 372, 24, Surface.TEXT);
            Page.small("Clear filters", 654, 420, 132, false, "Clear filters", button -> { SECTIONS.reset(); search.clear(); });
        } else if (LUNAR.isEmpty() && wanted.isEmpty()) Page.text("Loading the mods...", ModsWindow.LEFT + 2, ModsWindow.END - 22, 17, Surface.QUIET);
    }

    private static void card(Card card, float x, float y) {
        boolean inside = Page.over(x, y, ModCard.width(), HEIGHT), on = card.on();
        Page.area(x, y, ModCard.width(), HEIGHT, button -> {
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
