package com.atw.rebrand.skin;

import com.atw.modern.game.Faces;
import com.atw.modern.game.Mc;
import com.atw.modern.link.Bridge;
import java.util.ArrayList;
import java.util.List;

/**
 * The account switcher: the name plate and the list below it, as on 1.8.9. Lunar owns the accounts
 * and does the switching; {@link Bridge} asks it. Real pixels unless noted.
 */
final class AccountList {
    private static final float DESIGN_FACE = 43, FADE_MILLIS = 120;
    private static final int MOST = 6, EXPIRED = 0xFFFFA39C;
    private static final long KEEP_NANOS = 250_000_000L;

    private enum Kind { CURRENT, OTHER, ADD }

    private record Row(Kind kind, String name, Bridge.Person person) {}

    private static float x, y, face, letters, scale, plate, wide, shown;
    private static int first, others;
    private static boolean open;
    private static long last, inside, askedAt;
    private static String asking;

    private AccountList() {}

    static void wheel(int amount) {
        if (!open || amount == 0) return;
        first = Math.max(0, Math.min(others - MOST, first - Wheel.rows(amount, step() / Paint.s)));
        asking = null;
    }

    private static float word(String text) { return Type.width(text, letters) + 22 * scale; }

    private static float step() { return face + 7 * scale; }

    private static float top(int row) { return y + face + 11 * scale + row * step(); }

    private static boolean over(float left, float top, float width, float height) {
        return Page.mouseX >= left && Page.mouseX < left + width && Page.mouseY >= top && Page.mouseY < top + height;
    }

    /** Registers a click area given in real pixels. */
    private static boolean area(float left, float top, float width, float height, Runnable press) {
        float s = Paint.s;
        return Page.area(Paint.DESIGN_WIDTH / 2 + (left - Paint.windowWidth() / 2) / s, Paint.DESIGN_HEIGHT / 2 + (top - Paint.windowHeight() / 2) / s, width / s, height / s, button -> press.run());
    }

    static void draw(float left, float top, float plateFace, float lettering) {
        x = left; y = top; face = plateFace; letters = Type.size(lettering * Paint.s); scale = plateFace / DESIGN_FACE;
        String name = Mc.mc().getUser().getName(), id = Mc.userId().replace("-", "");
        plate = 90 * scale + Type.width(name, letters);

        List<Row> rows = new ArrayList<>();
        List<Bridge.Person> rest = new ArrayList<>();
        Bridge.Person self = null;
        for (Bridge.Person p : Bridge.people) if (p.uuid().replace("-", "").equals(id)) self = p; else rest.add(p);
        others = rest.size();
        first = Math.max(0, Math.min(others - MOST, first));
        rows.add(new Row(Kind.CURRENT, name, self));
        for (int i = first; i < Math.min(others, first + MOST); i++) rows.add(new Row(Kind.OTHER, rest.get(i).name(), rest.get(i)));
        rows.add(new Row(Kind.ADD, Bridge.signingIn() ? "Signing in..." : "Add account", null));

        float widest = Type.width("Remove?", letters) + word("Yes") + word("No");
        for (Row row : rows) widest = Math.max(widest, Type.width(row.name, letters) + (row.person == null ? 0 : 34 * scale));
        wide = Math.max(plate, 66 * scale + widest);

        // Opens under the pointer and stays while the pointer is on it, as Lunar's does.
        long now = System.nanoTime();
        float bottom = top(rows.size() - 1) + face + 4 * scale;
        boolean onPlate = over(x, y, plate, face), onList = open && over(x, y, wide + 14 * scale, bottom - y);
        if (onPlate || onList) inside = now;
        boolean was = open;
        open = !Reveal.running() && now - inside < KEEP_NANOS && inside != 0;
        if (open != was) { asking = null; if (open) first = 0; }

        area(x, y, plate, face, () -> { });
        float lit = Surface.hover("account.plate", onPlate);
        Reveal.arriving(Reveal.in(560, 260), 0, () -> {
            float move = Surface.raised(x, y, plate, face, Surface.Size.SMALL, null, lit, false, true), light = Surface.light(lit, false);
            Sprites.face(x + 12 * scale, y + move + 5.5f * scale, 32 * scale);
            Surface.text(name, x + 54 * scale, letterTop(y) + move, letters, light, true);
            Paint.begin();
            Icon.DOWN.draw(x + plate - 26 * scale, y + move + 14.5f * scale, 14 * scale, light);
            Paint.end();
        });
        float passed = Math.min(0.35f, (now - last) / 1_000_000f / FADE_MILLIS);
        last = now;
        shown = Math.max(0, Math.min(1, shown + (open ? passed : -passed)));
        if (shown <= 0) return;
        // Takes the clicks between the rows, so none reaches what lies behind the list.
        if (open) area(x, y + face, wide, bottom - y - face, () -> { });
        Reveal.arriving(Reveal.out(shown), -7, () -> {
            for (int i = 0; i < rows.size(); i++) row(rows.get(i), top(i));
            if (others > MOST) bar();
        });
    }

    private static float letterTop(float top) { return top + 11.1f * scale; }

    private static void row(Row row, float top) {
        String key = row.kind + row.name;
        if (key.equals(asking)) { question(row, top); return; }
        boolean removable = row.person != null, onRemove = open && removable && over(x + wide - 40 * scale, top, 40 * scale, face);
        boolean hovered = open && row.kind != Kind.CURRENT && !onRemove && over(x, top, wide, face), pressed = Surface.pressed(hovered);
        if (open && row.kind != Kind.CURRENT) area(x, top, wide, face, () -> {
            Sounds.play("click");
            if (row.kind == Kind.ADD || !row.person.valid()) Bridge.addAccount();
            else Bridge.switchTo(row.person);
        });
        float over = Surface.hover(key.intern(), hovered), light = Surface.light(over, pressed);
        float at = top + Surface.raised(x, top, wide, face, Surface.Size.SMALL, row.kind == Kind.CURRENT ? Theme.accent() : null, over, pressed, true);
        if (row.kind == Kind.CURRENT) Sprites.face(x + 12 * scale, at + 5.5f * scale, 32 * scale);
        else if (row.kind == Kind.OTHER) Sprites.face(Faces.of(Faces.id(row.person.uuid()), row.name), x + 12 * scale, at + 5.5f * scale, 32 * scale);
        else {
            Paint.begin();
            Icon.PLUS.draw(x + 21 * scale, at + 14.5f * scale, 14 * scale, light);
            Paint.end();
        }
        if (row.person == null || row.person.valid()) Surface.text(row.name, x + 54 * scale, letterTop(at), letters, light, true);
        else {
            Type.draw(row.name, letters, x + 54 * scale, letterTop(at), EXPIRED, 4 * Paint.s, Surface.TEXT_SHADOW);
            if (hovered) Page.tip("Sign in again");
        }
        if (!removable) return;
        if (open) area(x + wide - 40 * scale, top, 40 * scale, face, () -> { asking = key; askedAt = System.nanoTime(); });
        float glow = Surface.hover(("remove " + row.name).intern(), onRemove), size = 12 * scale;
        Paint.begin();
        Icon.X.draw(x + wide - 40 * scale + (40 * scale - size) / 2, at + (face - size) / 2, size, Paint.mix(Surface.QUIET, Surface.LIT, row.kind == Kind.CURRENT ? 1 : glow), true);
        Paint.end();
        if (onRemove) Page.tip("Remove account");
    }

    private static void question(Row row, float top) {
        Surface.raised(x, top, wide, face, Surface.Size.SMALL, Theme.Accent.RED, 0, false, true);
        Sprites.face(row.kind == Kind.CURRENT ? Faces.own() : Faces.of(Faces.id(row.person.uuid()), row.name), x + 12 * scale, top + 5.5f * scale, 32 * scale);
        Surface.text("Remove?", x + 54 * scale, letterTop(top), letters, 1, true);
        float no = x + wide - word("No"), yes = no - word("Yes");
        answer("Yes", yes, top, () -> Bridge.remove(row.person));
        answer("No", no, top, () -> { });
    }

    private static void answer(String text, float left, float top, Runnable press) {
        float width = word(text);
        boolean hovered = area(left, top, width, face, () -> {
            // "No" appears where the X was, so the click that asked must not answer.
            if (System.nanoTime() - askedAt < 300_000_000L) return;
            asking = null;
            press.run();
        });
        float over = Surface.hover(("answer " + text).intern(), hovered);
        Paint.begin();
        Paint.rect(left, top, width, face, Math.round(0x18 + 0x30 * over) << 24 | 0xFFFFFF);
        Paint.end();
        Surface.text(text, left + 11 * scale, letterTop(top), letters, 1, true);
        Paint.begin();
        Paint.rect(left, top, Math.max(1, Math.round(scale)), face, 0x40000000);
        Paint.end();
    }

    private static void bar() {
        float left = x + wide + 6 * scale, top = top(1), height = top(1 + MOST) - 7 * scale - top, thumb = height * MOST / others;
        Paint.begin();
        Paint.rect(left, top, 6 * scale, height, 0xFF19191D);
        Paint.rect(left, top + (height - thumb) * first / (others - MOST), 6 * scale, thumb, 0xFF000000 | Theme.accent().middle);
        Paint.end();
    }
}
