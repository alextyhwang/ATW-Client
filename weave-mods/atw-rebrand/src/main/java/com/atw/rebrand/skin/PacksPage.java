package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.skin.PackLink.Row;
import com.atw.rebrand.skin.PackLink.Span;
import com.atw.rebrand.skin.PackLink.State;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.ResourcePackRepository;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.Display;

/**
 * Resource packs: the launcher's list of every pack on this computer, in place of Minecraft's own
 * screen. Loading packs takes the game a moment, so choices wait until Apply or until the page is left.
 */
public final class PacksPage {
    private static final float ROW = 64, STEP = ROW + 4 + 4, HEADING = 36, ICON = 48, BUTTON = 32;
    private static final int CARD = 0xFF313135, OVER = 0xFF3C3C41, CHOSEN = 0xFF46464D, FAINT = 0xFF96979F;
    static final int WARNING = 0xFFE8B65C;
    /** Minecraft's number for the Resource Packs button in its options. */
    private static final int OPTIONS_BUTTON = 105;

    private static final Scroll SCROLL = new Scroll();
    private static final PackLink LINK = new PackLink();
    /** The packs that are not found yet. */
    private static final Skeleton SOON = new Skeleton();
    private static final Map<BufferedImage, DynamicTexture> TEXTURES = new HashMap<>();
    private static TextBox search;
    private static String asked = "";
    /** The pack on the left, or null before there is one, and the file last asked about. */
    private static Row open;
    private static String looked = "";
    /** Whether the player chose it, and whether it is in the list now; a search can leave it out for a while. */
    private static boolean picked, listed;
    private static boolean opened, focused;
    /** Where the shapes begin in the list. */
    private static float below = Room.list;
    /** Counts the frames that say so before the game stops to load the packs. */
    private static int applying;

    private PacksPage() {}

    // ---- Coming and going ----

    static void reset() {
        opened = false;
        applying = 0;
        search = null;
        open = null;
        picked = false;
        looked = "";
        SCROLL.reset();
        PackLooks.reset();
        for (DynamicTexture texture : TEXTURES.values()) texture.deleteGlTexture();
        TEXTURES.clear();
    }

    /** Minecraft's Options screen: our page instead of its own. */
    public static boolean pressed(GuiButton button) {
        if (LINK.failed() || button.id != OPTIONS_BUTTON) return false;
        return ModsWindow.openPacks();
    }

    private static void look() {
        opened = true;
        focused = true;
        // The finder may have ended before it could answer.
        if (LINK.look() == null || !LINK.look().path().equals(looked)) looked = "";
        GameSettings settings = Minecraft.getMinecraft().gameSettings;
        State state = LINK.state();
        // What is still waiting for Apply stays chosen.
        boolean waiting = state != null && LINK.running() && changed(state);
        LINK.open(repository().getDirResourcepacks().getAbsoluteFile().getParentFile(), waiting ? state.packs() : settings.resourcePacks, waiting ? state.incompatible() : settings.incompatibleResourcePacks);
    }

    /** The page is no longer on screen: what was chosen counts, as with Done on Minecraft's screen. */
    static void leave() {
        if (!opened) return;
        opened = false;
        State state = LINK.state();
        if (state != null && LINK.running() && changed(state)) Minecraft.getMinecraft().addScheduledTask(() -> apply(state));
    }

    private static ResourcePackRepository repository() { return Minecraft.getMinecraft().getResourcePackRepository(); }

    private static boolean changed(State state) { return !state.packs().equals(Minecraft.getMinecraft().gameSettings.resourcePacks); }

    /** The steps Minecraft's own screen takes. */
    private static void apply(State state) {
        Minecraft game = Minecraft.getMinecraft();
        ResourcePackRepository repository = repository();
        repository.updateRepositoryEntriesAll();
        Map<String, ResourcePackRepository.Entry> all = new HashMap<>();
        for (ResourcePackRepository.Entry entry : repository.getRepositoryEntriesAll()) all.put(entry.getResourcePackName(), entry);
        List<ResourcePackRepository.Entry> chosen = new ArrayList<>();
        for (String name : state.packs()) if (all.containsKey(name)) chosen.add(all.get(name));
        repository.setRepositories(chosen);
        GameSettings settings = game.gameSettings;
        settings.resourcePacks.clear();
        settings.incompatibleResourcePacks.clear();
        for (ResourcePackRepository.Entry entry : chosen) {
            settings.resourcePacks.add(entry.getResourcePackName());
            if (state.incompatible().contains(entry.getResourcePackName())) settings.incompatibleResourcePacks.add(entry.getResourcePackName());
        }
        settings.saveOptions();
        game.refreshResources();
        ATWRebrand.log("Resource packs in use: " + chosen.size());
        // A file that is gone or damaged is no longer chosen, and the list should say so.
        if (opened) look();
    }

    static void wheel(int amount) { SCROLL.wheel(amount); }

    static boolean typing() { return search != null && search.focused(); }

    /** The arrows go through the list. */
    private static boolean arrow(int code) {
        int step = code == Keyboard.KEY_UP ? -1 : code == Keyboard.KEY_DOWN ? 1 : 0;
        State state = LINK.state();
        if (step == 0 || state == null || LINK.failed()) return false;
        List<Row> rows = state.rows();
        find(rows);
        int at = open == null || !listed ? step > 0 ? -1 : rows.size() : rows.indexOf(open);
        for (at += step; at >= 0 && at < rows.size(); at += step) if (rows.get(at).pack()) {
            open = rows.get(at);
            picked = listed = true;
            float top = 0;
            for (int i = 0; i < at; i++) top += height(rows.get(i));
            SCROLL.reveal(top, STEP, Room.view);
            break;
        }
        return true;
    }

    /** The key Minecraft is handing out now. */
    static boolean typed() {
        if (arrow(Keyboard.getEventKey())) return true;
        if (search != null && search.focused()) search.key(Keyboard.getEventCharacter(), Keyboard.getEventKey());
        return true;
    }

    // ---- Drawing ----

    static void draw() {
        LINK.inUse();
        if (search == null) search = new TextBox();
        // Back from a browser or the folder: there may be new packs.
        boolean active = Display.isActive();
        if (!opened || active && !focused) look();
        focused = active || !opened;
        if (applying > 0 && ++applying > 3) { applying = 0; apply(LINK.state()); }

        State state = LINK.state();
        bar(state);
        if (LINK.failed()) { unavailable(); return; }
        SOON.expect(state == null || state.looking());
        if (state == null) {
            Page.rect(Room.left, Room.list, Room.side, Room.view, 0xFF2B2B2E);
            // As the list is going to begin: with what is in use, or "None".
            int used = Minecraft.getMinecraft().gameSettings.resourcePacks.size();
            Page.clip(Room.start, Room.list, Room.right - Room.start, Room.view);
            Skeleton.piece(Room.start, Room.list + 12, 90, 12, 0xFF37373A, SOON.amount());
            for (int i = 0; i < used; i++) row(Room.list + HEADING + i * STEP, i + 1);
            shapes(Room.list + HEADING + (used == 0 ? 48 : used * STEP), true);
            Page.unclip();
            return;
        }
        if (!search.text().equals(asked)) { asked = search.text(); SCROLL.reset(); LINK.find(asked); }

        find(state.rows());
        boolean live = !state.busy() && applying == 0;
        float content = 0;
        for (Row row : state.rows()) content += height(row);
        SCROLL.measure(content, Room.view);
        Page.clip(Room.start, Room.list, Room.right - Room.start, Room.view);
        float y = Room.list - SCROLL.at();
        for (Row row : state.rows()) {
            if (y < Room.list + Room.view && y + height(row) > Room.list) {
                if (row.pack()) pack(row, y, live);
                else if (row.kind.equals("header")) OptionsPage.heading(row.text, Room.start, y);
                else Page.text(row.text, Room.start, y + 14, Type.NOTE, Surface.QUIET);
            }
            y += height(row);
        }
        int found = 0, headers = 0;
        for (Row row : state.rows()) if (row.kind.equals("header")) headers++; else if (row.pack() && !row.active) found++;
        if (state.looking() && asked.isEmpty()) {
            below = y + SCROLL.at();
            shapes(y, headers < 2);
        } else if (!state.looking()) {
            if (asked.isEmpty()) Skeleton.remember("packs", found);
            // They go away over what took their place.
            if (asked.isEmpty() && SCROLL.at() == 0) shapes(below, true);
        }
        Page.unclip();
        SCROLL.bar( Room.list, Room.view);
        if (open == null) { Page.rect(Room.left, Room.list, Room.side, Room.view, 0xFF2B2B2E); return; }
        if (!open.path.equals(looked)) LINK.look(looked = open.path);
        PackLooks.Look look = LINK.look();
        PackSide.draw(LINK, open, look != null && look.path().equals(open.path) ? look : null, live);
    }

    /** Rows from y on to the end of the list, with the heading before them. */
    private static void shapes(float y, boolean heading) {
        float amount = SOON.amount(), left = Room.start, end = Room.list + Room.view;
        int count = Skeleton.last("packs", 100);
        if (amount <= 0 || count == 0) return;
        if (heading) {
            Skeleton.piece(left, y + 12, 148, 12, 0xFF37373A, amount);
            y += HEADING;
        }
        for (int i = 0; i < count && y < end; i++, y += STEP) row(y, i);
    }

    private static void row(float y, int turn) {
        float left = Room.start, wide = Room.right - left, amount = SOON.amount();
        Skeleton.piece(left, y, wide, ROW, 0xFF2B2B2E, amount);
        Skeleton.piece(left + 16, y + 8, ICON, ICON, 0xFF39393C, amount);
        Skeleton.piece(left + 80, y + 14, turn % 3 == 0 ? 256 : turn % 3 == 1 ? 312 : 184, 14, 0xFF434347, amount);
        Skeleton.piece(left + 80, y + 38, turn % 3 == 0 ? 300 : turn % 3 == 1 ? 208 : 328, 12, 0xFF39393C, amount);
        Skeleton.piece(left + wide - 14 - 80, y + 14, 80, BUTTON, 0xFF39393C, amount);
    }

    /** The chosen pack in the list as it is now, or the first one: that is the top one in use. Its id is the pack's own; before the finder came to its file, only its name in the game is known. */
    private static void find(List<Row> rows) {
        listed = false;
        Row same = null;
        if (!picked) for (Row row : rows) if (row.pack()) { same = row; break; }
        if (!picked && same != null) open = same;
        if (open == null) return;
        for (Row row : rows) if (row.pack()) {
            if (row.id.equals(open.id)) { same = row; break; }
            if (!open.installed.isEmpty() && row.installed.equals(open.installed)) same = row;
        }
        // One in use is never left out by a search, so it was just taken out of use and is no longer what the side says.
        if (same == null) { picked &= !open.active; return; }
        open = same;
        listed = true;
    }

    private static float height(Row row) { return row.pack() ? STEP : row.kind.equals("header") ? HEADING : 48; }

    private static void bar(State state) {
        Page.rect(Room.left, Room.top, Room.width, Room.BAR, 0xFF1B1B1E);
        boolean waiting = state != null && !LINK.failed() && changed(state);
        ModsWindow.searchIcon(Room.left + Room.INSET);
        // A click anywhere else on the page ends typing.
        Page.area(Room.left, Room.top, Room.width, Room.end - Room.top, button -> search.focus(false));
        float end = Room.right - 8 - 146 - 10 - 72 - (waiting || applying > 0 ? 110 : 0), typed = Math.min(330, end - Room.left - 16);
        Page.area(Room.left + 8, Room.top, typed, Room.BAR, button -> search.focus(true));
        if (search.text().isEmpty() && !search.focused()) Page.line(state == null ? "Search" : state.hint(), Room.left + Room.INSET + 34, Room.middle, Type.BAR, 0xFFACACB7);
        else search.draw(Room.left + Room.INSET + 34, Page.top(Room.middle, Type.BAR), typed - 50, Type.BAR, false);

        Page.button("Open folder", Room.right - 8 - 146, Room.top + 8, 146, BUTTON, Surface.Size.SMALL, Type.NOTE, false, "packs.folder", button -> openFolder(repository().getDirResourcepacks()));
        button("Add", Room.right - 8 - 146 - 10 - 72, Room.top + 8, 72, false, state != null && !LINK.failed() && !state.busy() && applying == 0, LINK::add);
        String note = applying > 0 ? "Loading your packs..." : waiting ? "" : state == null ? "Looking for packs..." : state.status();
        if (waiting || applying > 0) button("Apply", end, Room.top + 8, 100, true, applying == 0 && !state.busy(), () -> applying = 1);
        end -= 8;
        if (!note.isEmpty() && !LINK.failed()) {
            note = Page.fit(note, Type.NOTE, end - Room.left - 368);
            Page.line(note, end - Page.width(note, Type.NOTE), Room.middle, Type.NOTE, Surface.QUIET);
        }
    }

    static void button(String label, float x, float y, float width, boolean accent, boolean enabled, Runnable action) {
        if (enabled) { Page.button(label, x, y, width, BUTTON, Surface.Size.SMALL, Type.NOTE, accent, ("packs." + label).intern(), button -> action.run()); return; }
        Surface.raised(Paint.x(x), Paint.y(y), width * Paint.s, BUTTON * Paint.s, Surface.Size.SMALL, null, 0, false, false);
        Surface.label(label, Paint.x(x), Paint.y(y), width * Paint.s, BUTTON * Paint.s, Type.NOTE, 0.62f, false);
    }

    /** Shows a folder in the system's file window. */
    static void openFolder(java.io.File folder) {
        String path = folder.getAbsolutePath();
        folder.mkdirs();
        try {
            if (System.getProperty("os.name", "").startsWith("Mac")) new ProcessBuilder("/usr/bin/open", path).start();
            else if (System.getProperty("os.name", "").startsWith("Windows")) new ProcessBuilder("explorer.exe", path).start();
            else new ProcessBuilder("xdg-open", path).start();
        } catch (java.io.IOException unavailable) { ATWRebrand.log("The folder could not be opened: " + unavailable.getMessage()); }
    }

    /** Shows a file marked in its folder. */
    static void showFile(java.io.File file) {
        String os = System.getProperty("os.name", "");
        try {
            if (os.startsWith("Mac")) new ProcessBuilder("/usr/bin/open", "-R", file.getAbsolutePath()).start();
            // Explorer wants quotes around the path alone, not around the option too.
            else if (os.startsWith("Windows")) new ProcessBuilder("explorer.exe", "/select,", file.getAbsolutePath()).start();
            else openFolder(file.getParentFile());
        } catch (java.io.IOException unavailable) { ATWRebrand.log("The file could not be shown: " + unavailable.getMessage()); }
    }

    /** Without the launcher's finder Minecraft's own screen still works. */
    private static void unavailable() {
        String text = "The pack list could not be opened.";
        Page.text(text, 720 - Page.width(text, Type.ROW) / 2, 373, Type.ROW, Surface.TEXT);
        Page.small("Use Minecraft's screen", 610, 409, 220, false, "packs.vanilla", button -> Minecraft.getMinecraft().displayGuiScreen(new GuiScreenResourcePacks(Minecraft.getMinecraft().currentScreen)));
    }

    private static void pack(Row row, float y, boolean live) {
        float left = Room.start, right = Room.right;
        boolean chosen = row == open, over = Page.area(left, y, right - left, ROW, button -> { search.focus(false); open = row; picked = true; });
        Page.rect(left, y + ROW, right - left, 4, 0xFF1C1C20);
        Page.rect(left, y, right - left, ROW, chosen ? CHOSEN : over ? OVER : CARD);
        if (row.active) Page.rect(left, y, 4, ROW, 0xFF000000 | Theme.accent().middle);
        icon(row, left + 16, y + 8, ICON);

        float x = left + 80, end = right - 14 - (row.active ? 3 * 40 + 2 * 8 : 80) - 20;
        name(row, row.name.isEmpty() ? List.of(new Span(row.text, -1)) : row.name, x, y + 14, end - x);
        float at = x;
        at = part(row.version, at, y + 38, end, row.warn ? WARNING : 0xFF000000 | Theme.accent().top);
        at = part(row.what, at, y + 38, end, Surface.TEXT);
        at = part(row.note, at, y + 38, end, Surface.QUIET);
        part(row.about, at, y + 38, end, FAINT);

        if (row.active) {
            // From the right: remove, down, up, as in the launcher.
            small(Icon.X, right - 14 - 40, y + 14, row.remove, live, () -> LINK.remove(row));
            small(Icon.DOWN, right - 14 - 88, y + 14, row.down, live && !row.last, () -> LINK.move(row, -1));
            small(Icon.UP, right - 14 - 136, y + 14, row.up, live && !row.first, () -> LINK.move(row, 1));
        } else if (row.usable && live) {
            Page.button("Use", right - 14 - 80, y + 14, 80, BUTTON, Surface.Size.SMALL, Type.NOTE, false, row.use, button -> LINK.use(row));
        }
    }

    static void small(Icon icon, float x, float y, Object key, boolean enabled, Runnable action) {
        float s = Paint.s;
        if (enabled) {
            boolean over = Page.area(x, y, 40, BUTTON, button -> action.run());
            Surface.iconButton(icon, Paint.x(x), Paint.y(y), 40 * s, BUTTON * s, key, over);
            return;
        }
        Surface.raised(Paint.x(x), Paint.y(y), 40 * s, BUTTON * s, Surface.Size.SMALL, null, 0, false, false);
        Paint.begin();
        icon.draw(Paint.x(x + 8), Paint.y(y + 4), Icon.BOX * s, 0xFF65666E, false);
        Paint.end();
    }

    /** side is 48 in the list. */
    static void icon(Row row, float x, float y, float side) {
        BufferedImage picture = row.icon.isEmpty() ? null : LINK.icon(row.icon);
        if (picture != null) {
            int texture = TEXTURES.computeIfAbsent(picture, DynamicTexture::new).getGlTextureId();
            Paint.texture(texture, Paint.x(x), Paint.y(y), side * Paint.s, side * Paint.s, 0, 0, 1, 1, 0xFFFFFFFF);
            return;
        }
        // The launcher's stand-in for a pack without a picture: a block in the accent color.
        Theme.Accent accent = Theme.accent();
        float cell = side / 8;
        Page.rect(x + cell, y + cell, 6 * cell, 6 * cell, 0xFF000000 | accent.bottom);
        Page.rect(x + cell, y + cell, 6 * cell, 2 * cell, 0xFF000000 | accent.top);
        Page.rect(x + cell, y + 3 * cell, 3 * cell, 4 * cell, 0xFF000000 | accent.middle);
    }

    private static float part(String text, float x, float y, float end, int color) {
        if (text.isEmpty() || x > end - 30) return x;
        text = Page.fit(text, Type.NOTE, end - x);
        Page.text(text, x, y, Type.NOTE, color);
        return x + Page.wide(text, Type.NOTE) + 14;
    }

    /** A name in its colors, cut with dots at the end of the room. */
    static void name(Row row, List<Span> name, float x, float y, float room) {
        int plain = row.usable || row.active ? Surface.TEXT : FAINT;
        float end = x + room;
        for (Span span : name) {
            int color = span.color() < 0 ? plain : 0xFF000000 | span.color();
            String text = span.text();
            boolean cut = Page.wide(text, Type.ROW) > end - x;
            if (cut) text = Page.cut(text, Type.ROW, end - x);
            Page.name(text, x, y, Type.ROW, color);
            x += Page.wide(text, Type.ROW);
            if (cut) return;
        }
    }
}
