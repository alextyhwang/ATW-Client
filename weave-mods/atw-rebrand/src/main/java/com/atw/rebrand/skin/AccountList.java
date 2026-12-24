package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.hook.LunarNames;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Session;

/**
 * The account switcher: the name plate and the list that opens below it. Lunar still opens and
 * closes it and handles every click; its own row components are moved under the rows drawn here,
 * so the picture and the click areas are the same rectangles. Real pixels unless noted.
 */
public final class AccountList {
    /** The plate the design was drawn with; everything in it and the list scales with its face. */
    private static final float DESIGN_FACE = 43;
    private static final float FADE_MILLIS = 120;
    /** Other accounts shown at once; the wheel reaches the rest. */
    private static final int MOST = 6;
    private static final int QUIET = Surface.QUIET, EXPIRED = 0xFFFFA39C;

    private enum Kind { CURRENT, OTHER, ADD }

    /** Everything the drawing needs, so a closing list can fade after Lunar has rebuilt its own. */
    private record Row(Kind kind, String name, Object face, boolean valid, boolean removable) {}

    private static final Map<String, String> KEYS = new HashMap<>();
    private static WeakReference<Object> owner = new WeakReference<>(null);
    private static float x, y, face, letters, scale, unit;
    private static float plate, wide;
    private static String name;
    private static List<Row> rows = List.of();
    private static Object laid;
    private static int first, others;
    private static boolean open, broken;
    private static float shown;
    /** The row that asks whether to remove its account, or null. */
    private static String asking;
    private static long askedAt;
    private static long last;

    private AccountList() {}

    /** face is the plate's height and lettering its text size in design pixels; perUnit is real pixels per Lunar unit. */
    static void layout(Object switcher, float left, float top, float plateFace, float lettering, float perUnit) {
        if (owner.get() != switcher) { owner = new WeakReference<>(switcher); open = false; shown = 0; rows = List.of(); asking = null; }
        x = left; y = top; face = plateFace; letters = Type.size(lettering * Paint.s); scale = plateFace / DESIGN_FACE; unit = perUnit;
        laid = null;
        measure(switcher);
        Lunar.bounds(switcher, x / unit, y / unit, plate / unit, face / unit);
        LunarButtons.paint(switcher, (px, py, width, height, free) -> Reveal.arriving(Reveal.in(560, 260), 0, () -> paint(switcher, free)));
    }

    /** Lunar returns to this size whenever the list closes. */
    private static void measure(Object switcher) {
        name = signedIn();
        plate = 90 * scale + Type.width(shownName(name), letters);
        Lunar.set(switcher, LunarNames.ACCOUNT_WIDTH, plate / unit);
        Lunar.set(switcher, LunarNames.ACCOUNT_HEIGHT, face / unit);
    }

    /** Null once the current account has been removed. */
    private static String signedIn() {
        Session session = Minecraft.getMinecraft().getSession();
        return session == null ? null : session.getUsername();
    }

    private static String shownName(String account) { return account == null ? "Not signed in" : account; }

    // ---- Called from Lunar's switcher ----

    /** Before Lunar decides whether the pointer has left: a click may just have rebuilt its rows. */
    public static void hold(Object switcher) {
        if (!ours(switcher)) return;
        try {
            if (!java.util.Objects.equals(name, signedIn())) {
                measure(switcher);
                laid = null;
                if (!open) Lunar.bounds(switcher, x / unit, y / unit, plate / unit, face / unit);
            }
            if (Lunar.<Boolean>get(switcher, LunarNames.ACCOUNT_OPEN)) arrange(switcher);
        } catch (RuntimeException | LinkageError error) {
            leaveToLunar(switcher, error);
        }
    }

    /** False lets Lunar draw. free means nothing covers the switcher. */
    public static boolean draw(Object switcher, boolean free, boolean opened) {
        if (ours(switcher)) try {
            if (opened != open) { first = 0; laid = null; asking = null; }
            if (opened) arrange(switcher);
            open = opened;
        } catch (RuntimeException | LinkageError error) {
            leaveToLunar(switcher, error);
        }
        return !(broken && opened) && LunarButtons.custom(switcher, 0, 0, 0, 0, free);
    }

    /** Whole rows, so none is ever cut and Lunar's own scrolling stays at rest. */
    public static boolean wheel(Object switcher, int amount) {
        if (!ours(switcher) || !open) return false;
        // Lunar asks on every frame, mostly about no movement at all.
        if (amount == 0) return true;
        Turns.send(amount, turn -> first = scrolled(first, Wheel.rows(turn, step() / Paint.s), others));
        asking = null;
        laid = null;
        return true;
    }

    static int scrolled(int from, int rows, int count) { return Math.max(0, Math.min(count - MOST, from - rows)); }

    private static boolean ours(Object switcher) { return !broken && !LunarButtons.failed() && owner.get() == switcher; }

    /** Something in Lunar is not as expected: its own list returns, the plate stays. */
    private static void leaveToLunar(Object switcher, Throwable error) {
        broken = true;
        shown = 0;
        ATWRebrand.log("Account list left to Lunar after an error: " + error);
        try { Lunar.bounds(switcher, x / unit, y / unit, Lunar.width(switcher), Lunar.height(switcher)); }
        catch (RuntimeException | LinkageError ignored) { /* Lunar rebuilds its rows the next time it opens. */ }
    }

    // ---- Removing asks first ----

    private static String asker(Kind kind, String account) { return kind + account; }

    /** Puts the question before Lunar's own remove button. While it is open the button covers its whole row. */
    private static void remover(Object button, Kind kind, String account, float top) {
        boolean asks = asker(kind, account).equals(asking);
        if (asks) place(button, x, top, wide, face);
        else place(button, removeLeft(), top, 40 * scale, face);
        if (Lunar.clickIsOurs(button)) return;
        Lunar.Click removes = Lunar.click(button);
        if (removes == null) throw new IllegalStateException("No remove action");
        Lunar.onClick(button, (px, py, mouse) -> {
            String row = asker(kind, account);
            // "No" appears where the X was, so the click that asked, or the second of a double click, must not answer.
            if (row.equals(asking) && System.nanoTime() - askedAt < 300_000_000L) return true;
            boolean yes = row.equals(asking) && Page.mouseX >= yesLeft() && Page.mouseX < noLeft(), no = row.equals(asking) && Page.mouseX >= noLeft();
            if (row.equals(asking) && !yes && !no) return true;
            asking = yes || no ? null : row;
            askedAt = System.nanoTime();
            laid = null;
            return !yes || removes.at(px, py, mouse);
        });
    }

    private static float word(String text) { return Type.width(text, letters) + 22 * scale; }

    private static float noLeft() { return x + wide - word("No"); }

    private static float yesLeft() { return noLeft() - word("Yes"); }

    /** What the question needs beyond the part of a row every kind has. */
    private static float question() { return Type.width("Remove?", letters) + word("Yes") + word("No"); }

    // ---- Rows ----

    private static float step() { return face + (4 + 3) * scale; }

    private static float top(int row) { return y + face + 11 * scale + row * step(); }

    /** Left side of the remove button at a row's right end. */
    private static float removeLeft() { return x + wide - 40 * scale; }

    /** Puts Lunar's own rows and their buttons where ours are drawn. It makes new ones every time it is resized. */
    private static void arrange(Object switcher) {
        List<Object> parts = Lunar.get(switcher, LunarNames.PAGE_OPTIONS);
        if (parts == laid) return;
        Object header = null;
        for (Object part : parts) if (Lunar.is(part, LunarNames.ACCOUNT_HEADER)) header = part;
        if (header == null) throw new IllegalStateException("No account header");
        // Lunar clicks the first part under the pointer. The header holds the add button and the
        // current account's remove button, so it spans the list and has to come after the rows.
        parts.remove(header);
        parts.add(header);
        place(header, x, y, 1, 1);
        Object active = Lunar.get(header, LunarNames.ROW_ACCOUNT);
        Session session = Minecraft.getMinecraft().getSession();
        String id = session == null ? "" : plain(session.getPlayerID());

        List<Object> found = new ArrayList<>();
        List<Row> drawn = new ArrayList<>();
        float widest = Type.width("Add account", letters);
        if (session != null) {
            drawn.add(new Row(Kind.CURRENT, session.getUsername(), null, active == null || valid(active), active != null));
            widest = Math.max(widest, Type.width(session.getUsername(), letters) + 34 * scale);
        }
        for (Object part : parts) {
            if (part == header) continue;
            Object account = Lunar.get(part, LunarNames.ROW_ACCOUNT);
            place(part, 0, 0, 0, 0);
            if (account == active || plain(Lunar.call(profile(account), "getId")).equals(id)) continue;
            found.add(part);
            widest = Math.max(widest, Type.width(named(account), letters) + 34 * scale);
        }
        others = found.size();
        first = Math.max(0, Math.min(others - MOST, first));
        // Always, so that the list keeps its width when a row asks.
        if (others > 0 || active != null) widest = Math.max(widest, question());
        wide = Math.max(plate, 66 * scale + widest);

        if (active != null && session != null) remover(Lunar.get(header, LunarNames.ROW_REMOVE), Kind.CURRENT, session.getUsername(), top(0));
        else place(Lunar.get(header, LunarNames.ROW_REMOVE), 0, 0, 0, 0);
        for (int i = first; i < Math.min(others, first + MOST); i++) {
            Object part = found.get(i), account = Lunar.get(part, LunarNames.ROW_ACCOUNT);
            place(part, x, top(drawn.size()), wide, face);
            remover(Lunar.get(part, LunarNames.ROW_REMOVE), Kind.OTHER, named(account), top(drawn.size()));
            drawn.add(new Row(Kind.OTHER, named(account), Lunar.call(account, LunarNames.ACCOUNT_FACE), valid(account), true));
        }
        place(Lunar.get(header, LunarNames.HEADER_ADD), x, top(drawn.size()), wide, face);
        drawn.add(new Row(Kind.ADD, "Add account", null, true, false));

        place(Lunar.get(switcher, LunarNames.ACCOUNT_SCROLL), 0, 0, 0, 0);
        // One area from the plate's top to the last row's edge: no gap the pointer could fall into.
        float bottom = top(drawn.size() - 1) + face + 4 * scale;
        Lunar.set(switcher, "width", (wide + (others > MOST ? 14 * scale : 0)) / unit);
        Lunar.set(switcher, "height", bottom / unit - Lunar.y(switcher));
        span(header, bottom - y);
        rows = drawn;
        laid = parts;
    }

    private static void place(Object part, float left, float top, float width, float height) {
        Lunar.bounds(part, left / unit, top / unit, width / unit, height / unit);
    }

    /** The header moves its two buttons when it is resized, so its own area is written directly. */
    private static void span(Object header, float height) {
        Lunar.set(header, "x", x / unit);
        Lunar.set(header, "y", y / unit);
        Lunar.set(header, "width", wide / unit);
        Lunar.set(header, "height", height / unit);
    }

    private static Object profile(Object account) { return Lunar.call(account, LunarNames.ACCOUNT_PROFILE); }

    private static String named(Object account) { return Lunar.call(profile(account), "getName"); }

    /** Lunar's test for a sign-in that has run out; a click on such a row opens its sign-in screen. */
    private static boolean valid(Object account) {
        return Lunar.call(account, "getAccessToken") != null && Lunar.<Boolean>call(account, LunarNames.ACCOUNT_VALID);
    }

    private static String plain(String id) { return id == null ? "?" : id.replace("-", ""); }

    // ---- Drawing ----

    private static void paint(Object switcher, boolean free) {
        Page.begin(switcher);
        float over = Surface.hover(switcher, free && inside(x, y, plate, face));
        float move = Surface.raised(x, y, plate, face, Surface.Size.SMALL, null, over, false, true), light = Surface.light(over, false);
        portrait(y + move);
        Surface.text(shownName(name), x + 54 * scale, letterTop(y) + move, letters, light, true);
        Paint.begin();
        Icon.DOWN.draw(x + plate - 26 * scale, y + move + 14.5f * scale, 14 * scale, light);
        Paint.end();

        long now = System.nanoTime();
        float passed = (now - last) / 1_000_000f / FADE_MILLIS;
        last = now;
        // A first frame after a pause must not skip the fade.
        passed = Math.min(passed, 0.35f);
        shown = Math.max(0, Math.min(1, shown + (open ? passed : -passed)));
        Reveal.arriving(Reveal.out(shown), -7, () -> {
            for (int i = 0; i < rows.size(); i++) row(rows.get(i), top(i), free && open);
            if (others > MOST) bar();
        });
        if (open) Page.drawTip();
    }

    private static void row(Row row, float top, boolean live) {
        if (row.removable && asker(row.kind, row.name).equals(asking)) { question(row, top, live); return; }
        boolean onRemove = live && row.removable && inside(removeLeft(), top, 40 * scale, face);
        // The current account's row does nothing, so it does not light up.
        boolean hovered = live && row.kind != Kind.CURRENT && !onRemove && inside(x, top, wide, face), pressed = Surface.pressed(hovered);
        float over = Surface.hover(key(row.kind + row.name), hovered), light = Surface.light(over, pressed);
        float at = top + Surface.raised(x, top, wide, face, Surface.Size.SMALL, row.kind == Kind.CURRENT ? Theme.accent() : null, over, pressed, true);
        if (row.kind == Kind.CURRENT) portrait(at);
        else if (row.kind == Kind.OTHER) head(row.face, x + 12 * scale, at + 5.5f * scale, 32 * scale);
        else {
            Paint.begin();
            Icon.PLUS.draw(x + 21 * scale, at + 14.5f * scale, 14 * scale, light);
            Paint.end();
        }
        if (row.valid) Surface.text(row.name, x + 54 * scale, letterTop(at), letters, light, true);
        else {
            Type.draw(row.name, letters, x + 54 * scale, letterTop(at), EXPIRED, 4 * Paint.s, Surface.TEXT_SHADOW);
            if (hovered) Page.tip("Sign in again");
        }
        if (!row.removable) return;
        float lit = Surface.hover(key("remove " + row.name), onRemove), size = 12 * scale, sink = Surface.pressed(onRemove) ? 2 * scale : 0;
        Paint.begin();
        Icon.X.draw(removeLeft() + (40 * scale - size) / 2, at + sink + (face - size) / 2, size, Paint.mix(QUIET, Surface.LIT, row.kind == Kind.CURRENT ? 1 : lit), true);
        if (lit > 0 && row.kind == Kind.CURRENT) Paint.rect(removeLeft(), at, 40 * scale, face, Math.round(0x24 * lit) << 24 | 0xFFFFFF);
        Paint.end();
        if (onRemove) Page.tip("Remove account");
    }

    private static void question(Row row, float top, boolean live) {
        Surface.raised(x, top, wide, face, Surface.Size.SMALL, Theme.Accent.RED, 0, false, true);
        if (row.kind == Kind.CURRENT) portrait(top);
        else head(row.face, x + 12 * scale, top + 5.5f * scale, 32 * scale);
        Surface.text("Remove?", x + 54 * scale, letterTop(top), letters, 1, true);
        answer("Yes", yesLeft(), top, live);
        answer("No", noLeft(), top, live);
    }

    private static void answer(String text, float left, float top, boolean live) {
        float width = word(text), over = Surface.hover(key("answer " + text), live && inside(left, top, width, face));
        Paint.begin();
        Paint.rect(left, top, width, face, Math.round(0x18 + 0x30 * over) << 24 | 0xFFFFFF);
        Paint.end();
        Surface.text(text, left + 11 * scale, letterTop(top), letters, 1, true);
        // A thin line between the two answers.
        Paint.begin();
        Paint.rect(left, top, Math.max(1, Math.round(scale)), face, 0x40000000);
        Paint.end();
    }

    /** Where in the list the visible rows are, in the style of the other lists' bar. */
    private static void bar() {
        int from = rows.get(0).kind == Kind.CURRENT ? 1 : 0;
        float left = x + wide + 6 * scale, top = top(from), height = top(from + MOST) - 7 * scale - top, thumb = height * MOST / others;
        Paint.begin();
        Paint.rect(left, top, 6 * scale, height, 0xFF19191D);
        Paint.rect(left, top + (height - thumb) * first / (others - MOST), 6 * scale, thumb, 0xFF000000 | Theme.accent().middle);
        Paint.end();
    }

    private static float letterTop(float top) { return top + 11.1f * scale; }

    private static boolean inside(float left, float top, float width, float height) {
        return Page.mouseX > left && Page.mouseX < left + width && Page.mouseY > top && Page.mouseY < top + height;
    }

    /** One object per control for its hover fade; Lunar replaces its own while the list opens. */
    private static String key(String control) { return KEYS.computeIfAbsent(control, same -> same); }

    private static void portrait(float top) {
        if (name == null) Sprites.draw("avatar", x + 12 * scale, top + 5.5f * scale, 32 * scale, false);
        else Sprites.face(x + 12 * scale, top + 5.5f * scale, 32 * scale);
    }

    /** Lunar's own picture of an account's head, in the frame {@link Sprites#face} uses. */
    private static void head(Object picture, float left, float top, float size) {
        if (!(picture instanceof ResourceLocation)) { Sprites.draw("avatar", left, top, size, false); return; }
        float line = size / 24, in = 2 * line, side = size - 4 * line;
        Paint.begin();
        Paint.rect(left + line, top + line, size - 2 * line, size - 2 * line, 0xFF15151F);
        Paint.end();
        var textures = Minecraft.getMinecraft().getTextureManager();
        textures.bindTexture((ResourceLocation) picture);
        Paint.texture(textures.getTexture((ResourceLocation) picture).getGlTextureId(), left + in, top + in, side, side, 0, 0, 1, 1, 0xFFFFFFFF);
    }
}
