package com.atw.rebrand.skin;

import com.atw.rebrand.look.Account;
import com.atw.rebrand.look.Look;
import com.atw.rebrand.look.Problem;
import com.atw.rebrand.look.Profile;
import com.atw.rebrand.look.ProfileApi;
import com.atw.rebrand.look.SkinImage;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Session;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * The account's skin and capes. Everything clicked only shows up on the player at the left;
 * the buttons that say Wear or Take off are the only ones that change the account.
 */
final class LookPage {
    /** A tile is tall enough for a skin, or a cape, three GUI pixels for each of its own, and the name below. */
    private static final float SKIN_HEIGHT = 238, CAPE_HEIGHT = 154, GAP = 10, STATUS = 52, NARROW = 110, REMOVE = 28;
    private static final long RESULT_NANOS = 5_000_000_000L;
    private static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");
    private static final String[] TABS = {"Skins", "Capes"}, ARMS = {"Classic", "Slim"};
    private static final int PANEL = 0xFF1B1B1E, CARD = 0xFF343435, SHOWN = 0xFF4D4D54, QUIET = Surface.QUIET, WHITE = Surface.TEXT;
    /** The player's size, for each of its 32 pixels. */
    private static final float FRONT = -24, BACK = 152, MODEL = 12;

    private static final Scroll SKINS = new Scroll(), CAPES = new Scroll();
    /** The player and the capes until it is known what the account wears; the list of skins is there earlier. */
    private static final Skeleton SOON = new Skeleton(), LIST = new Skeleton();
    private static final Map<Object, DynamicTexture> TEXTURES = new HashMap<>();
    private static final Map<BufferedImage, BufferedImage> CAPES_OUTSIDE = new HashMap<>();
    private static Look look;
    /** What the player is trying on; null and false mean what the account wears. */
    private static SkinImage skin, opened;
    private static String cape;
    /** The last result, once it has been read or something else is being tried on; and the one on screen since then. */
    private static String read, result;
    private static long resultSince;
    /** The worn cape the list has been opened at. */
    private static boolean placed;
    private static boolean tryingCape, turning, onCapes;
    /** What the Delete key takes out of the list: the skin under the pointer, else the one being tried on. One for each press. */
    private static Look.Choice aimed;
    private static boolean released = true;
    private static SkinImage stock;
    private static java.util.UUID stockOwner;
    private static float yaw = FRONT, target = FRONT, grabbed;
    private static long last = System.nanoTime();

    private LookPage() {}

    private static float across() { return Room.right - Room.start; }

    private static float grid() { return Room.top + 56; }

    private static float view() { return Room.end - grid(); }

    /** Five in a row, or fewer in a narrow window. */
    private static int columns() { return Math.min(5, (int) ((across() + GAP) / (NARROW + GAP))); }

    private static float tile() { return 2 * (float) Math.floor((across() - (columns() - 1) * GAP) / columns() / 2); }

    static void reset() {
        SKINS.reset();
        CAPES.reset();
        placed = false;
        aimed = null;
        wornOnly();
        Crown.end();
        yaw = target = FRONT;
        for (DynamicTexture texture : TEXTURES.values()) texture.deleteGlTexture();
        TEXTURES.clear();
        CAPES_OUTSIDE.clear();
    }

    static void wheel(int amount) {
        if (onCapes) CAPES.wheel(amount, CAPE_HEIGHT + GAP);
        else SKINS.wheel(amount, SKIN_HEIGHT + GAP);
    }

    private static void wornOnly() { skin = null; cape = null; tryingCape = false; }

    private static Look look() {
        if (look != null) return look;
        // Only for the test client: a server on this computer, which gets a made-up token and never the real one.
        String test = System.getProperty("atw.look.test");
        ProfileApi api = test == null ? ProfileApi.live() : ProfileApi.test(test, 20);
        return look = new Look(api, () -> {
            Session session = Minecraft.getMinecraft().getSession();
            return new Account(session.getPlayerID(), api.isTest() ? "made-up-token-for-the-fake-server" : session.getToken());
        }, Theme.folder().getParent(), LookInGame::show);
    }

    static void draw() {
        Look look = look();
        look.open();
        Look.State state = look.state();
        if (state.opened() != opened) {
            opened = state.opened();
            if (opened != null) { skin = opened; read = null; target = FRONT; }
        }
        String worn = state.profile() == null ? null : state.profile().wornCape();
        if (skin != null && skin.same(state.skin())) skin = null;
        if (tryingCape && Objects.equals(cape, worn)) { cape = null; tryingCape = false; }
        if (state.profile() == null && !state.busy()) { cape = null; tryingCape = false; }
        boolean loading = state.profile() == null && state.busy();
        SOON.expect(loading);
        LIST.expect(loading && look.skins().isEmpty());
        boolean empty = loading || SOON.covers();
        SkinImage shownSkin = skin != null ? skin : state.skin();
        String shownCape = tryingCape ? cape : worn;

        preview(state, shownSkin, shownCape, empty && skin == null);
        Page.segments(TABS, onCapes ? 1 : 0, Room.start, Room.top, 240, 44, Type.BAR, true, TABS, chosen -> { onCapes = chosen == 1; placed = false; target = nearest(onCapes ? BACK : FRONT); });
        action(look, worn);
        if (onCapes) capes(state, shownCape, worn, empty);
        else skins(look, state, shownSkin, LIST.covers());
        if (!loading) status(look, state);
    }

    // ---- The player ----

    private static void preview(Look.State state, SkinImage shownSkin, String shownCape, boolean nobody) {
        Page.rect(Room.left, Room.top, Room.side, Room.end - Room.top, PANEL);
        String name = Minecraft.getMinecraft().getSession().getUsername();
        if (state.profile() != null) name = state.profile().name();
        name = Page.fit(name, Type.ROW, Room.side - 30);
        Page.name(name, Room.left + (Room.side - (Type.canDraw(name) ? Page.width(name, Type.ROW) : 0)) / 2, Room.top + 18, Type.ROW, WHITE);

        float y = Room.end - 56, middle = (Room.top + 48 + y) / 2, model = Math.min(MODEL, (y - Room.top - 60) / 33);
        Page.area(Room.left, Room.top + 48, Room.side, y - Room.top - 56, button -> { turning = true; grabbed = Page.mouseX; });
        turn();
        BufferedImage pictured = shownCape == null ? null : state.capes().get(shownCape);
        // The crown is around the lower edge of the hair, a little below the top of the head.
        float crown = middle - 14.5f * model;
        Crown.behind(Room.left + Room.side / 2, crown, model);
        // Nobody else's skin while that of the account is on its way.
        if (!nobody) LookModel.draw(skinTexture(shownSkin), slim(shownSkin), pictured == null ? 0 : texture(pictured), Paint.x(Room.left + Room.side / 2), Paint.y(middle), model * Paint.s, yaw, 9);
        if (nobody || skin == null) Skeleton.figure(Room.left + Room.side / 2 - 8 * model, middle - 16 * model, model, 0xFF29292D, SOON.amount());
        Crown.front(Room.left + Room.side / 2, crown, model);

        boolean armed = shownSkin != null && shownSkin != SkinImage.DEFAULT;
        Page.segments(ARMS, slim(shownSkin) ? 1 : 0, Room.left + 12, y, Room.side - 24, 44, Type.NOTE, armed && !state.busy(), ARMS, chosen -> arms(shownSkin, chosen == 1));
    }

    private static void turn() {
        long now = System.nanoTime();
        float share = 1 - (float) Math.exp(-(now - last) / 110_000_000.0);
        last = now;
        if (turning) {
            yaw = target = yaw + (Page.mouseX - grabbed) / Paint.s * 0.6f;
            grabbed = Page.mouseX;
            if (!Mouse.isButtonDown(0)) turning = false;
        } else yaw += (target - yaw) * share;
    }

    /** The same view without winding back through every turn made by hand. */
    private static float nearest(float view) { return view + 360 * Math.round((yaw - view) / 360); }

    // ---- What is going on ----

    /** Over the end of the list, and only while there is something to say. */
    private static void status(Look look, Look.State state) {
        String text = look.message(state);
        boolean problem = state.problem() != null, again = problem && !state.busy();
        if (!problem && !state.busy() && text != null) {
            long now = System.nanoTime();
            if (text != result) { result = text; resultSince = now; }
            if (now - resultSince > RESULT_NANOS) read = text;
            if (text == read) text = null;
        } else result = null;
        if (text == null) return;
        int color = problem ? 0xFFD84747 : 0xFF000000 | Theme.accent().middle;
        if (state.busy()) color = Paint.mix(0xFF26262C, color, 0.5f + 0.5f * (float) Math.sin(System.nanoTime() / 220_000_000.0));
        float top = Room.end - STATUS;
        // Takes the clicks, so none reaches the tiles below it.
        Page.area(Room.start, top, across(), STATUS, button -> read = look.state().done());
        Paint.begin();
        Paint.softShadow(Paint.x(Room.start), Paint.y(top), across() * Paint.s, STATUS * Paint.s, 30 * Paint.s, 0xB0070612);
        Paint.end();
        Page.rect(Room.start, top, across(), STATUS, PANEL);
        Page.rect(Room.start, top, 4, STATUS, color);
        List<String> lines = Page.wrap(text, Type.NOTE, across() - (again ? 170 : 40));
        int count = Math.min(2, lines.size());
        for (int i = 0; i < count; i++) Page.text(lines.get(i), Room.start + 20, top + STATUS / 2 - 11 * count + 5 + 22 * i, Type.NOTE, WHITE);
        // Another account loads by itself.
        if (state.problem() == Problem.SIGNED_OUT) button("Sign in", Room.right - 126, top + 4, 120, true, !LookInGame.signingIn(), "look.again", LookInGame::signIn);
        else if (again) button("Try again", Room.right - 126, top + 4, 120, false, look.waiting() == 0, "look.again", look::again);
    }

    /** The button at the top right: what is being tried on in this tab comes first, then in the other. */
    private static void action(Look look, String worn) {
        boolean wearSkin = skin != null && !(onCapes && tryingCape), wearCape = !wearSkin && tryingCape && cape != null;
        if (wearSkin) button("Wear skin", Room.right - 166, Room.top, 166, true, look.ready(), "look.wear", () -> look.wear(skin));
        else if (wearCape) button("Wear cape", Room.right - 166, Room.top, 166, true, look.ready(), "look.wear", () -> look.wearCape(cape));
        // Without a cape being tried on, the only thing left to do is to take the worn one off.
        else if (onCapes || tryingCape) button("Take off", Room.right - 166, Room.top, 166, tryingCape, look.ready() && worn != null, "look.wear", () -> {
            cape = null;
            tryingCape = true;
            look.wearCape(null);
        });
        else button("Wear skin", Room.right - 166, Room.top, 166, false, false, "look.wear", () -> { });
    }

    // ---- Skins ----

    /** A new file first, then the skins worn before and the included ones. */
    private static void skins(Look look, Look.State state, SkinImage shown, boolean blank) {
        List<Look.Choice> list = blank ? List.of() : look.skins();
        boolean idle = !state.busy(), choosing = LookPicker.open();
        SkinImage worn = state.skin() == SkinImage.DEFAULT ? stock() : state.skin(), seen = shown == SkinImage.DEFAULT ? worn : shown;
        if (!Keyboard.isKeyDown(Keyboard.KEY_DELETE) && !(MAC && Keyboard.isKeyDown(Keyboard.KEY_BACK))) released = true;
        aimed = null;
        int shapes = LIST.amount() > 0 ? Skeleton.last("skins", 2 * columns()) : 0;
        if (!state.busy() && !blank && state.profile() != null) Skeleton.remember("skins", list.size() + 1);
        begin(SKINS, blank ? Math.max(1, shapes) : list.size() + 1, SKIN_HEIGHT);
        tile(SKINS, SKIN_HEIGHT, 0, choosing ? "Choosing..." : "Upload", false, false, idle && !choosing, null, 0, 0, Icon.PLUS, () -> LookPicker.choose(look::openFile), null);
        for (int i = 0; i < list.size(); i++) {
            Look.Choice choice = list.get(i);
            SkinImage each = choice.skin();
            boolean isWorn = each.same(worn);
            String name = choice.name() != null ? choice.name() : isWorn ? "Worn" : each.slim ? "Slim" : "Classic";
            boolean over = tile(SKINS, SKIN_HEIGHT, i + 1, name, isWorn, each.same(seen), idle, each.front(), 96, 192, null, () -> { tryOn(each); if (Crown.WHO.equals(choice.name())) Crown.begin(each.picture); }, () -> remove(choice));
            if (over || aimed == null && skin != null && each.same(skin)) aimed = choice;
        }
        // While they go away they lie over the real ones.
        for (int i = 1; i < (blank ? shapes : Math.min(shapes, list.size() + 1)); i++) shape(SKINS, SKIN_HEIGHT, i, 96, 192, LIST.amount());
        end(SKINS);
    }

    private static void remove(Look.Choice choice) {
        if (skin != null && choice.skin().same(skin)) skin = null;
        look().remove(choice);
    }

    static boolean key(int code) {
        if (onCapes || code != Keyboard.KEY_DELETE && !(MAC && code == Keyboard.KEY_BACK)) return false;
        if (aimed != null && released) remove(aimed);
        aimed = null;
        released = false;
        return true;
    }

    private static void tryOn(SkinImage other) { skin = other; read = look.state().done(); target = nearest(FRONT); }

    /** Minecraft's skin for this account as a picture. Null if a resource pack made something unusual of it. */
    private static SkinImage stock() {
        if (player().equals(stockOwner)) return stock;
        stockOwner = player();
        stock = null;
        try (java.io.InputStream in = Minecraft.getMinecraft().getResourceManager().getResource(DefaultPlayerSkin.getDefaultSkin(stockOwner)).getInputStream()) {
            stock = SkinImage.read(in.readAllBytes()).withArms("slim".equals(DefaultPlayerSkin.getSkinType(stockOwner)));
        } catch (java.io.IOException unusual) { /* The tile then shows an icon. */ }
        return stock;
    }

    private static void arms(SkinImage shown, boolean slim) { skin = shown.withArms(slim); read = look.state().done(); }

    // ---- Capes ----

    private static void capes(Look.State state, String shown, String worn, boolean empty) {
        Profile profile = state.profile();
        List<Profile.Cape> capes = profile == null ? List.of() : profile.capes();
        int shapes = SOON.amount() > 0 ? Skeleton.last("capes", 3 * columns()) : 0;
        if (empty) {
            begin(CAPES, Math.max(1, shapes), CAPE_HEIGHT);
            for (int i = 0; i < shapes; i++) shape(CAPES, CAPE_HEIGHT, i, 60, 96, SOON.amount());
            end(CAPES);
            return;
        }
        if (profile != null && !state.busy()) Skeleton.remember("capes", capes.isEmpty() ? 0 : capes.size() + 1);
        if (capes.isEmpty()) {
            Page.rect(Room.start, grid(), across(), view(), 0xFF2A2A2C);
            String text = profile == null ? state.busy() ? "" : "Your capes show up here once they can be loaded." : "This account has no capes. Minecraft gives them out at events.";
            if (!text.isEmpty()) Page.text(text, Room.start + (across() - Page.width(text, Type.NOTE)) / 2, grid() + 2 * Math.round(view() / 4), Type.NOTE, QUIET);
            return;
        }
        if (!placed) {
            placed = true;
            for (int i = 0; i < capes.size(); i++) if (capes.get(i).worn()) CAPES.reveal((i + 1) / columns() * (CAPE_HEIGHT + GAP), CAPE_HEIGHT + GAP, view() + GAP);
        }
        begin(CAPES, capes.size() + 1, CAPE_HEIGHT);
        tile(CAPES, CAPE_HEIGHT, 0, "No cape", worn == null, shown == null, !state.busy(), null, 0, 0, Icon.X, () -> tryCape(null), null);
        for (int i = 0; i < capes.size(); i++) {
            Profile.Cape each = capes.get(i);
            BufferedImage picture = state.capes().get(each.id());
            // Without a picture while the engine only loads, and has no words for it: that is on its way.
            boolean soon = picture == null && state.busy() && look().message(state) == null;
            tile(CAPES, CAPE_HEIGHT, i + 1, each.name(), each.worn(), each.id().equals(shown), !state.busy(), picture == null ? null : CAPES_OUTSIDE.computeIfAbsent(picture, SkinImage::outside), 60, 96, null, () -> tryCape(each.id()), null);
            if (soon) picture(CAPES, CAPE_HEIGHT, i + 1, 60, 96, 0xFF46464A, 1);
        }
        for (int i = 0; i < Math.min(shapes, capes.size() + 1); i++) shape(CAPES, CAPE_HEIGHT, i, 60, 96, SOON.amount());
        end(CAPES);
    }

    private static void tryCape(String id) { cape = id; tryingCape = true; read = look.state().done(); target = nearest(BACK); }

    // ---- Tiles ----

    private static void begin(Scroll scroll, int count, float height) {
        scroll.measure((count + columns() - 1) / columns() * (height + GAP) - GAP, view());
        Page.clip(Room.start, grid(), across(), view());
    }

    private static void end(Scroll scroll) {
        Page.unclip();
        scroll.bar( grid(), view());
    }

    /** Where a tile is going to be: its ground, the picture and the name. */
    private static void shape(Scroll scroll, float height, int index, float wide, float tall, float amount) {
        float x = Room.start + index % columns() * (tile() + GAP), y = grid() + index / columns() * (height + GAP) - scroll.at(), name = 2 * Math.round(tile() * (index % 3 == 0 ? 0.22f : index % 3 == 1 ? 0.3f : 0.18f));
        if (y >= grid() + view() || y + height <= grid()) return;
        Skeleton.piece(x, y, tile(), height, 0xFF2B2B2D, amount);
        Skeleton.piece(x + 2 * Math.round((tile() - name) / 4), y + height - 24, name, 12, 0xFF37373A, amount);
        picture(scroll, height, index, wide, tall, 0xFF37373A, amount);
    }

    private static void picture(Scroll scroll, float height, int index, float wide, float tall, int color, float amount) {
        float x = Room.start + index % columns() * (tile() + GAP) + (tile() - wide) / 2, y = grid() + index / columns() * (height + GAP) - scroll.at() + (height - 26) / 2 + 2 - tall / 2;
        if (tall == 2 * wide) Skeleton.figure(x, y, wide / 16, color, amount);
        else Skeleton.piece(x, y, wide, tall, color, amount);
    }

    /** One skin or cape, and whether the pointer is on it. The worn one has an outline in the accent color and a check, the one being looked at a lighter card. */
    private static boolean tile(Scroll scroll, float height, int index, String label, boolean worn, boolean shown, boolean live, BufferedImage picture, float wide, float tall, Icon icon, Runnable pick, Runnable remove) {
        float x = Room.start + index % columns() * (tile() + GAP), y = grid() + index / columns() * (height + GAP) - scroll.at(), s = Paint.s;
        if (y >= grid() + view() || y + height <= grid()) return false;
        boolean inside = Page.area(x, y, tile(), height, button -> { if (live) pick.run(); }), over = inside && live;
        Theme.Accent accent = Theme.accent();
        Page.rect(x, y, tile(), height, shown ? SHOWN : over ? 0xFF3C3C3E : CARD);
        Paint.begin();
        if (worn) {
            Paint.innerGlow(Paint.x(x), Paint.y(y), tile() * s, height * s, 22 * s, 2 * s, 0x8C000000 | accent.middle);
            Paint.outline(Paint.x(x), Paint.y(y), tile() * s, height * s, 2 * s, 0xFF000000 | accent.top);
        } else if (shown) Paint.outline(Paint.x(x), Paint.y(y), tile() * s, height * s, 2 * s, 0xFF8E8F99);
        Paint.end();
        float middle = y + (height - 26) / 2 + 2;
        if (picture != null) flat(picture, x + (tile() - wide) / 2, middle - tall / 2, wide, tall);
        else if (icon != null) {
            Paint.begin();
            icon.draw(Paint.x(x + tile() / 2 - 20), Paint.y(middle - 20), 40 * s, !live ? Surface.OFF : over ? Surface.LIT : QUIET, true);
            Paint.end();
        }
        String text = Page.fit(label, Type.NOTE, tile() - 6);
        if (over && !text.equals(label)) Page.tip(label);
        Page.name(text, x + (tile() - Page.wide(text, Type.NOTE)) / 2, y + height - 24, Type.NOTE, worn ? Surface.LIT : shown || over ? WHITE : QUIET);
        if (inside && remove != null) {
            boolean aim = Page.area(x + tile() - REMOVE - 6, y + 6, REMOVE, REMOVE, button -> remove.run());
            Page.rect(x + tile() - REMOVE - 6, y + 6, REMOVE, REMOVE, aim ? 0xFFD84747 : 0xFF1B1B1E);
            Paint.begin();
            Icon.X.draw(Paint.x(x + tile() - REMOVE - 4), Paint.y(y + 8), Icon.BOX * s, aim ? 0xFFFFFFFF : QUIET, false);
            Paint.end();
            return true;
        }
        if (!worn) return inside;
        // The check sits in the corner of the outline.
        Paint.begin();
        Paint.rect(Paint.x(x + tile() - 28), Paint.y(y), 28 * s, 26 * s, 0xFF000000 | accent.top);
        Icon.CHECK.draw(Paint.x(x + tile() - 26), Paint.y(y), Icon.BOX * s, 0xFFFFFFFF, false);
        Paint.end();
        return inside;
    }

    // ---- Shared pieces ----

    /** The small raised button, or its dimmed form when it can do nothing now. */
    private static void button(String label, float x, float y, float width, boolean accent, boolean enabled, Object key, Runnable action) {
        if (enabled) { Page.small(label, x, y, width, accent, key, button -> action.run()); return; }
        // Takes the click, so nothing behind it gets it.
        Page.area(x, y, width, Page.SMALL, button -> { });
        float s = Paint.s;
        Surface.raised(Paint.x(x), Paint.y(y), width * s, Page.SMALL * s, Surface.Size.SMALL, null, 0, false, false);
        Surface.label(label, Paint.x(x), Paint.y(y), width * s, Page.SMALL * s, Type.NOTE, 0.62f, false);
    }

    private static boolean slim(SkinImage skin) { return skin == null || skin == SkinImage.DEFAULT ? "slim".equals(DefaultPlayerSkin.getSkinType(player())) : skin.slim; }

    private static java.util.UUID player() { return LookInGame.id(Minecraft.getMinecraft().getSession().getPlayerID()); }

    /** The account's default skin also stands in while the real one is still loading. */
    private static int skinTexture(SkinImage skin) {
        if (skin != null && skin != SkinImage.DEFAULT) return texture(Crown.now(skin.picture));
        ResourceLocation stock = DefaultPlayerSkin.getDefaultSkin(player());
        Minecraft.getMinecraft().getTextureManager().bindTexture(stock);
        return Minecraft.getMinecraft().getTextureManager().getTexture(stock).getGlTextureId();
    }

    private static void flat(BufferedImage picture, float x, float y, float width, float height) {
        Paint.texture(texture(picture), Paint.x(x), Paint.y(y), width * Paint.s, height * Paint.s, 0, 0, 1, 1, 0xFFFFFFFF);
    }

    private static int texture(BufferedImage picture) { return TEXTURES.computeIfAbsent(picture, ignored -> new DynamicTexture(picture)).getGlTextureId(); }
}
