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
    private static final float LEFT = ModsWindow.LEFT, WIDTH = ModsWindow.WIDTH, RIGHT = LEFT + WIDTH, START = ModSide.START, LIST = ModsWindow.LIST, VIEW = ModsWindow.VIEW;
    private static final float ROW = 66, STEP = 72, HEADING = 38, ICON = 48;
    private static final int CARD = 0xFF313135, OVER = 0xFF3C3C41, CHOSEN = 0xFF46464D, FAINT = 0xFF96979F;
    static final int WARNING = 0xFFE8B65C;
    /** Minecraft's number for the Resource Packs button in its options. */
    private static final int OPTIONS_BUTTON = 105;

    private static final Scroll SCROLL = new Scroll();
    private static final PackLink LINK = new PackLink();
    private static final Map<BufferedImage, DynamicTexture> TEXTURES = new HashMap<>();
    private static TextBox search;
    private static String asked = "";
    /** The pack on the left, or null before there is one, and the file last asked about. */
    private static Row open;
    private static String looked = "";
    /** Whether the player chose it, and whether it is in the list now; a search can leave it out for a while. */
    private static boolean picked, listed;
    private static boolean opened, focused;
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
        if (LunarButtons.failed() || LINK.failed() || button.id != OPTIONS_BUTTON) return false;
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
            SCROLL.reveal(top, STEP, VIEW);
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
        if (state == null) return;
        if (!search.text().equals(asked)) { asked = search.text(); SCROLL.reset(); LINK.find(asked); }

        find(state.rows());
        boolean live = !state.busy() && applying == 0;
        float content = 0;
        for (Row row : state.rows()) content += height(row);
        SCROLL.measure(content, VIEW);
        Page.clip(START, LIST, RIGHT - START, VIEW);
        float y = LIST - SCROLL.at();
        for (Row row : state.rows()) {
            if (y < LIST + VIEW && y + height(row) > LIST) {
                if (row.pack()) pack(row, y, live);
                else if (row.kind.equals("header")) OptionsPage.heading(row.text, START, y);
                else Page.text(row.text, START, y + 14, 18, Surface.QUIET);
            }
            y += height(row);
        }
        Page.unclip();
        SCROLL.bar(1256, LIST, VIEW);
        if (open == null) { Page.rect(LEFT, LIST, PackSide.WIDTH, VIEW, 0xFF2B2B2E); return; }
        if (!open.path.equals(looked)) LINK.look(looked = open.path);
        PackLooks.Look look = LINK.look();
        PackSide.draw(LINK, open, look != null && look.path().equals(open.path) ? look : null, live);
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
        Page.rect(LEFT, ModsWindow.TOP, WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        boolean waiting = state != null && !LINK.failed() && changed(state);
        ModsWindow.searchIcon(LEFT + ModsWindow.INSET);
        // A click anywhere else on the page ends typing.
        Page.area(LEFT, ModsWindow.TOP, WIDTH, ModsWindow.END - ModsWindow.TOP, button -> search.focus(false));
        Page.area(201, ModsWindow.TOP, 330, ModsWindow.BAR, button -> search.focus(true));
        if (search.text().isEmpty() && !search.focused()) Page.line(state == null ? "Search" : state.hint(), LEFT + ModsWindow.INSET + 34, ModsWindow.MIDDLE, 21, 0xFFACACB7);
        else search.draw(LEFT + ModsWindow.INSET + 34, Page.top(ModsWindow.MIDDLE, 21), 280, 21, false);

        Page.button("Open folder", RIGHT - 7 - 146, ModsWindow.TOP + 7, 146, 34, Surface.Size.SMALL, 19, false, "packs.folder", button -> openFolder(repository().getDirResourcepacks()));
        String note = applying > 0 ? "Loading your packs..." : waiting ? "" : state == null ? "Looking for packs..." : state.status();
        if (waiting || applying > 0) button("Apply", RIGHT - 7 - 146 - 10 - 100, ModsWindow.TOP + 7, 100, true, applying == 0 && !state.busy(), () -> applying = 1);
        float end = RIGHT - 7 - 146 - 18 - (waiting || applying > 0 ? 112 : 0);
        if (!note.isEmpty() && !LINK.failed()) {
            note = Page.fit(note, 18, end - 560);
            Page.line(note, end - Page.width(note, 18), ModsWindow.MIDDLE, 18, Surface.QUIET);
        }
    }

    static void button(String label, float x, float y, float width, boolean accent, boolean enabled, Runnable action) {
        if (enabled) { Page.button(label, x, y, width, 34, Surface.Size.SMALL, 19, accent, ("packs." + label).intern(), button -> action.run()); return; }
        Surface.raised(Paint.x(x), Paint.y(y), width * Paint.s, 34 * Paint.s, Surface.Size.SMALL, null, 0, false, false);
        Surface.label(label, Paint.x(x), Paint.y(y), width * Paint.s, 34 * Paint.s, 19, 0.62f, false);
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
        Page.text(text, 720 - Page.width(text, 24) / 2, 372, 24, Surface.TEXT);
        Page.small("Use Minecraft's screen", 610, 420, 220, false, "packs.vanilla", button -> Minecraft.getMinecraft().displayGuiScreen(new GuiScreenResourcePacks(Minecraft.getMinecraft().currentScreen)));
    }

    private static void pack(Row row, float y, boolean live) {
        float left = START, right = RIGHT;
        boolean chosen = row == open, over = Page.area(left, y, right - left, ROW, button -> { search.focus(false); open = row; picked = true; });
        Page.rect(left, y + ROW, right - left, 3, 0xFF1C1C20);
        Page.rect(left, y, right - left, ROW, chosen ? CHOSEN : over ? OVER : CARD);
        if (row.active) Page.rect(left, y, 5, ROW, 0xFF000000 | Theme.accent().middle);
        icon(row, left + 16, y + 9, ICON);

        float x = left + 80, end = right - 14 - (row.active ? 3 * 40 + 2 * 8 : 80) - 20;
        name(row, row.name.isEmpty() ? List.of(new Span(row.text, -1, false)) : row.name, x, y + 13, end - x);
        float at = x;
        at = part(row.version, at, y + 41, end, row.warn ? WARNING : 0xFF000000 | Theme.accent().top);
        at = part(row.what, at, y + 41, end, Surface.TEXT);
        at = part(row.note, at, y + 41, end, Surface.QUIET);
        part(row.about, at, y + 41, end, FAINT);

        if (row.active) {
            // From the right: remove, down, up, as in the launcher.
            small(Icon.X, right - 14 - 40, y + 14, row.remove, live, () -> LINK.remove(row));
            small(Icon.DOWN, right - 14 - 88, y + 14, row.down, live && !row.last, () -> LINK.move(row, -1));
            small(Icon.UP, right - 14 - 136, y + 14, row.up, live && !row.first, () -> LINK.move(row, 1));
        } else if (row.usable && live) {
            Page.button("Use", right - 14 - 80, y + 14, 80, 34, Surface.Size.SMALL, 19, false, row.use, button -> LINK.use(row));
        }
    }

    static void small(Icon icon, float x, float y, Object key, boolean enabled, Runnable action) {
        float s = Paint.s;
        if (enabled) {
            boolean over = Page.area(x, y, 40, 34, button -> action.run());
            Surface.iconButton(icon, Paint.x(x), Paint.y(y), 40 * s, 34 * s, 14, key, over);
            return;
        }
        Surface.raised(Paint.x(x), Paint.y(y), 40 * s, 34 * s, Surface.Size.SMALL, null, 0, false, false);
        Paint.begin();
        icon.draw(Paint.x(x + 13), Paint.y(y + 10), 14 * s, 0xFF65666E, false);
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
        text = Page.fit(text, 17, end - x);
        Page.text(text, x, y, 17, color);
        return x + Page.wide(text, 17) + 14;
    }

    /** A name in its colors, cut with dots at the end of the room. */
    static void name(Row row, List<Span> name, float x, float y, float room) {
        int plain = row.usable || row.active ? Surface.TEXT : FAINT;
        float end = x + room;
        for (Span span : name) {
            int color = span.color() < 0 ? plain : 0xFF000000 | span.color();
            String text = span.text();
            boolean cut = Page.wide(text, 20) > end - x;
            if (cut) text = Page.cut(text, 20, end - x);
            Page.text(text, x, y, 20, color);
            if (span.bold()) Page.text(text, x + 1, y, 20, color);
            x += Page.wide(text, 20);
            if (cut) return;
        }
    }
}
