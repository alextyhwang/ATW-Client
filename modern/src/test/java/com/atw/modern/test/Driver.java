package com.atw.modern.test;

import com.atw.levelhead.data.LevelTag;
import com.atw.modern.Atw;
import com.atw.modern.Config;
import com.atw.modern.feature.Outline;
import com.atw.modern.feature.Projectiles;
import com.atw.modern.feature.Selftest;
import com.atw.modern.game.Mc;
import com.atw.modern.game.PackList;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.menu.Menus;
import com.mojang.authlib.GameProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;

/** Runs steps from a file, one line each, and answers on the log. Only in test jars. */
public final class Driver implements Runnable {
    private final Path file = Paths.get(System.getProperty("atw.selftest"));
    private final Deque<String> steps = new ArrayDeque<>();
    private final java.util.List<Long> mapNanos = new java.util.ArrayList<>();
    private final List<RemotePlayer> fakes = new ArrayList<>();
    private final java.util.Set<String> failing = new java.util.HashSet<>();
    /** Ticks left to wait for the chunks, and how long all of them have been built. */
    private int settling, settled;
    private long settleStart;
    private int traffic, effects, sequence;
    private int wait, fpsLeft, fpsSum, fpsCount;

    public Driver() {
        Selftest.players = p -> fakes.contains(p);
        Selftest.fails = p -> failing.contains(p.toString());
        say("ready");
    }

    static void say(String line) {
        System.out.println("[ATWTEST] " + line);
    }

    @Override
    public void run() {
        com.atw.measure.TickFrames.tick();
        //#if MC >= 260200 || MC == 12111
        Lobby.tick();
        //#endif
        if (traffic != 0 || effects != 0) activity();
        //#if MC >= 12000
        Watch.tick();
        //#endif
        if (Bench.running() || MapFilm.running()) return;
        //#if MC >= 260400
        if (Film.running()) return;
        //#endif
        if (wait > 0) {
            wait--;
            return;
        }
        if (settling > 0) {
            settling--;
            settled = built() ? settled + 1 : 0;
            if (settled < 40 && settling > 0) return;
            say(settled < 40 ? "NOT SETTLED: chunks are still being built" : "settled ms=" + (System.nanoTime() - settleStart) / 1_000_000L);
            settling = 0;
        }
        //#if MC >= 12000
        if (fpsLeft > 0) {
            fpsSum += Mc.mc().getFps();
            fpsCount++;
            if (--fpsLeft == 0) say("fps " + fpsSum / fpsCount);
            else wait = 19;
            return;
        }
        //#endif
        if (steps.isEmpty()) {
            try {
                if (!Files.exists(file)) return;
                steps.addAll(Files.readAllLines(file));
                Files.delete(file);
            } catch (Exception busy) {
                return;
            }
        }
        //#if MC >= 260200 || MC == 12111
        Hands.hold();
        //#endif
        while (!steps.isEmpty() && wait == 0 && settling == 0) {
            String step = steps.poll().trim();
            // A player clicks what is on screen; a busy computer may not have drawn it yet.
            if ((step.startsWith("tap ") || step.startsWith("down ")) && Mc.screen() instanceof AtwScreen && !((AtwScreen) Mc.screen()).drawn()) {
                steps.addFirst(step);
                wait = 1;
                return;
            }
            if (step.isEmpty()) continue;
            try {
                step(step.split(" ", 2)[0], step.contains(" ") ? step.split(" ", 2)[1] : "");
            } catch (Throwable t) {
                say("ERROR " + step + ": " + t);
                t.printStackTrace();
            }
        }
    }

    private static boolean built() {
        //#if MC >= 12002
        return Mc.mc().levelRenderer.hasRenderedAllSections();
        //#else
        return Mc.mc().levelRenderer.hasRenderedAllChunks();
        //#endif
    }

    private void step(String what, String with) throws Exception {
        LocalPlayer me = Mc.mc().player;
        Config c = Config.get();
        switch (what) {
            case "wait": wait = Integer.parseInt(with); break;
            case "settle":
                // settle SECONDS: goes on once every chunk in view has been built for two seconds.
                settling = 20 * Integer.parseInt(with);
                settleStart = System.nanoTime();
                settled = 0;
                wait = 1;
                break;
            case "bench": Bench.begin(with); wait = 1; break;
            //#if MC >= 260200 || MC == 12111
            case "lobby": if (!Lobby.step(with)) { steps.addFirst("lobby " + with); wait = 1; } break;
            //#endif
            case "crowd": crowd(Integer.parseInt(with)); break;
            //#if MC >= 260200 || MC == 12111
            case "hands": if (with.equals("stands")) Hands.stands(Mc.mc().level, me.getX(), me.getY(), me.getZ()); else Hands.fill(fakes); break;
            case "camera": Mc.mc().options.setCameraType(net.minecraft.client.CameraType.values()[Integer.parseInt(with)]); break;
            case "poses": Hands.poses = !with.equals("off"); break;
            case "turned": Hands.turned(Mc.mc().level, me.getX(), me.getY(), me.getZ()); break;
            case "setfield": Hands.set(with.split(" ")); break;
            case "unseen":
                Bench.unseen = with.equals("on");
                Mc.mc().options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
                break;
            //#endif
            case "fighters":
                c.chams = c.minimap = true;
                if (Mc.hudHidden()) throw new IllegalStateException("HUD hidden");
                fighters(Integer.parseInt(with));
                break;
            case "things": Bench.noThings = with.equals("off"); break;
            case "traffic": {
                String[] args = with.split(" ");
                int moves = Integer.parseInt(args[0]), particles = Integer.parseInt(args[1]);
                if (moves < 0 || moves > fakes.size() || particles < 0) throw new IllegalArgumentException(with);
                traffic = moves;
                effects = particles;
                sequence = 0;
                break;
            }
            case "marked": marked(Integer.parseInt(with)); break;
            case "onlunar": onLunar(with.split(" ")); break;
            case "playerlist": listing = with.equals("on"); break;
            case "marks": com.atw.rebrand.skin.Theme.marks(with.equals("on")); break;
            case "fly": fly(me); break;
            case "culling": Culling.report(fakes).forEach(Driver::say); break;
            case "escape":
                // Through the screen's own input method, as Minecraft's key handler calls it.
                //#if MC >= 260400
                Mc.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.atw.modern.game.Keys.toGame(256), 0, 0, false));
                //#elif MC >= 12109
                Mc.screen().keyPressed(new net.minecraft.client.input.KeyEvent(com.atw.modern.game.Keys.toGame(256), 0, 0));
                //#else
                Mc.screen().keyPressed(256, 0, 0);
                //#endif
                break;
            case "detail": {
                // Which mod's page is open inside our Mods page.
                var title = Class.forName("com.atw.rebrand.skin.OptionRows").getDeclaredField("title");
                title.setAccessible(true);
                say("detail " + title.get(null));
                break;
            }
            case "colors":
                for (RemotePlayer fake : fakes) say("color " + Mc.name(fake) + " " + Integer.toHexString(Outline.color(fake)) + " game " + Integer.toHexString(fake.getTeamColor()));
                break;
            case "arrive": {
                // Waits until a teleport has reached this client.
                String[] w = with.split(" ");
                if (me != null && Math.abs(me.getX() - Double.parseDouble(w[0])) + Math.abs(me.getY() - Double.parseDouble(w[1])) + Math.abs(me.getZ() - Double.parseDouble(w[2])) < 2) break;
                int tries = w.length > 3 ? Integer.parseInt(w[3]) : 0;
                if (tries > 120) throw new IllegalStateException("never arrived");
                steps.addFirst("arrive " + w[0] + " " + w[1] + " " + w[2] + " " + (tries + 1));
                wait = 5;
                break;
            }
            case "alert": {
                var show = com.atw.modern.feature.BaseAlert.class.getDeclaredMethod("show", String.class, int.class);
                show.setAccessible(true);
                show.invoke(null, with, 0xFF5555);
                break;
            }
            case "reload":
                //#if MC >= 260200
                Mc.mc().levelExtractor.allChanged();
                //#else
                Mc.mc().levelRenderer.allChanged();
                //#endif
                break;
            case "chams": c.chams = with.equals("on"); break;
            case "invis": c.invis = with.equals("on"); break;
            case "driver": say("gl " + renderer()); break;
            case "mark": say("MARK " + with); break;
            case "row": say("row " + with + " " + pressRow(with)); break;
            case "open": open(with); break;
            case "cost": Cost.begin(Integer.parseInt(with)); break;
            case "focus": {
                for (GuiEventListener child : Mc.screen().children())
                    if (child instanceof AbstractButton && ((AbstractButton) child).getMessage().getString().equals(with)) Mc.screen().setFocused(child);
                break;
            }
            case "fail":
                // fail MINIMAP PATHS: these parts throw from now on. fail: none does.
                failing.clear();
                failing.addAll(java.util.Arrays.asList(with.trim().split(" +")));
                break;
            case "works": {
                StringBuilder all = new StringBuilder();
                for (com.atw.modern.Part part : com.atw.modern.Part.values()) all.append(' ').append(part).append(part.broken() ? "=off" : "=on");
                say("works" + all);
                break;
            }
            case "break": {
                // A real fault in the drawing, to see the game's own look come back.
                Class<?> face = Class.forName("com.atw.rebrand.skin.GameButtons$Face");
                var faces = face.getDeclaredField("FACES");
                var picture = face.getDeclaredField("picture");
                faces.setAccessible(true);
                picture.setAccessible(true);
                for (Object one : ((java.util.Map<?, ?>) faces.get(null)).values()) picture.set(one, null);
                break;
            }
            case "style": {
                // "style off" shows the game's own look, for comparison.
                var failed = com.atw.rebrand.skin.GameButtons.class.getDeclaredField("failed");
                failed.setAccessible(true);
                failed.setBoolean(null, with.equals("off"));
                break;
            }
            case "many": {
                // The buttons on screen once more until there are this many, for the cost of drawing them.
                List<Object> drawn = new ArrayList<>(((com.atw.modern.mixin.DrawnAccess) Mc.screen()).atw$drawn()), buttons = new ArrayList<>();
                for (Object one : drawn) if (one instanceof AbstractButton) buttons.add(one);
                for (int i = buttons.size(); i < Integer.parseInt(with); i++) ((com.atw.modern.mixin.DrawnAccess) Mc.screen()).atw$drawn().add(buttons.get(i % buttons.size()));
                say("many " + buttons.size() + " of " + drawn.size());
                break;
            }
            case "press": say("press " + with + " " + press(with)); break;
            case "buttons": say("buttons " + buttons()); break;
            case "lunars": {
                // lunars btnLocker: presses one of the buttons Lunar has for its own pages, as its web page would.
                var command = com.atw.modern.link.Bridge.class.getDeclaredMethod("command", String.class, String[].class);
                command.setAccessible(true);
                command.invoke(null, "click", new String[] {with.contains(".") ? with : "gui.components." + with, String.valueOf(System.currentTimeMillis())});
                break;
            }
            case "tab": {
                // tab 5: one of the six tabs of our window.
                var at = com.atw.rebrand.skin.ModsWindow.class.getDeclaredMethod("open", Screen.class, int.class);
                at.setAccessible(true);
                at.invoke(null, Mc.screen(), Integer.parseInt(with));
                break;
            }
            case "screen": say("screen " + (Mc.screen() == null ? "none" : Mc.screen().getClass().getName() + " \"" + Mc.screen().getTitle().getString() + "\"")); break;
            case "close": Mc.open(null); break;
            case "inside": inside(Mc.screen(), 0); break;
            case "pause": Mc.mc().pauseGame(with.equals("only")); break;
            case "server": server(with); break;
            case "cmd": chat(with); break;
            case "look": {
                String[] w = with.split(" ");
                turn(me, Float.parseFloat(w[0]), Float.parseFloat(w[1]));
                break;
            }
            case "fake": fake(with.split(" ")); break;
            //#if MC >= 12005
            // sparks crit|magic|smoke: a burst on ourselves; sparks swirl: the first made-up player gets two potions; sparks count: how many particles there are.
            case "sparks": {
                var kind = with.equals("crit") ? net.minecraft.core.particles.ParticleTypes.CRIT : with.equals("magic") ? net.minecraft.core.particles.ParticleTypes.ENCHANTED_HIT : net.minecraft.core.particles.ParticleTypes.SMOKE;
                if (with.equals("count")) say("sparks " + Mc.mc().particleEngine.countParticles());
                else if (!with.equals("swirl")) Mc.mc().particleEngine.createTrackingEmitter(me, kind);
                else for (var field : net.minecraft.world.entity.LivingEntity.class.getDeclaredFields()) if (field.getType() == net.minecraft.network.syncher.EntityDataAccessor.class) {
                    field.setAccessible(true);
                    @SuppressWarnings("unchecked") var data = (net.minecraft.network.syncher.EntityDataAccessor<List<net.minecraft.core.particles.ParticleOptions>>) field.get(null);
                    if (data.serializer() == net.minecraft.network.syncher.EntityDataSerializers.PARTICLES) fakes.get(0).getEntityData().set(data, List.of(net.minecraft.core.particles.ParticleTypes.FLAME));
                }
                break;
            }
            //#endif
            case "hold": key(with).setDown(true); break;
            case "release": key(with).setDown(false); break;
            case "cit": {
                // What one look at a stack costs: the first hotbar slots, after a warm-up.
                for (int slot = 0; slot < 4; slot++) {
                    //#if MC >= 11700
                    net.minecraft.world.item.ItemStack stack = me.getInventory().getItem(slot);
                    //#else
                    net.minecraft.world.item.ItemStack stack = me.inventory.getItem(slot);
                    //#endif
                    Object found = null;
                    long start = 0;
                    for (int i = 0; i < 3000000; i++) {
                        if (i == 1000000) start = System.nanoTime();
                        found = com.atw.modern.cit.Cit.find(stack);
                    }
                    say("cit slot " + slot + " " + stack.getItem() + " " + (found != null) + " " + (System.nanoTime() - start) / 20000 / 100.0 + " ns");
                }
                break;
            }
            //#if MC >= 11903 && MC < 12104
            case "citsprites": {
                // Which picture the first finished models really carry.
                int left = 4;
                for (String name : com.atw.modern.cit.Cit.models()) {
                    if (left-- == 0) break;
                    //#if MC >= 12100
                    var model = Mc.mc().getModelManager().getModel(net.minecraft.client.resources.model.ModelResourceLocation.inventory(Mc.id("atwcit", name)));
                    //#else
                    var model = Mc.mc().getModelManager().getModel(new net.minecraft.client.resources.model.ModelResourceLocation(Mc.id("atwcit", name), "inventory"));
                    //#endif
                    var quads = model.getQuads(null, null, net.minecraft.util.RandomSource.create());
                    say("citsprite " + name + " missing=" + (model == Mc.mc().getModelManager().getMissingModel()) + " " + model.getClass().getName() + " icon " + model.getParticleIcon().contents().name()
                        + " quads " + quads.size() + " " + (quads.isEmpty() ? "" : quads.get(0).getSprite().contents().name() + " file " + Mc.mc().getResourceManager().getResource(Mc.id("atwcit", "models/item/" + name + ".json")).isPresent()));
                }
                //#if MC == 12001
                var manager = Mc.mc().getResourceManager();
                var atlas = Mc.mc().getModelManager().getAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
                int listed = 0, read = 0, stitched = 0;
                var lister = new net.minecraft.client.renderer.texture.atlas.sources.DirectoryLister("item", "item/");
                for (var made : net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader.load(manager, Mc.id("minecraft", "blocks")).list(manager)) {
                    var picture = made.get();
                    if (picture != null && picture.name().getNamespace().equals("atwcit")) read++;
                }
                for (var e : manager.listResources("textures/item", id -> id.getNamespace().equals("atwcit")).entrySet()) {
                    var id = Mc.id("atwcit", e.getKey().getPath().replace("textures/", "").replace(".png", ""));
                    if (atlas.getSprite(id).contents().name().equals(id)) stitched++;
                    if (listed++ == 0) say("citsprite first " + e.getKey() + " from " + e.getValue().sourcePackId() + " read " + net.minecraft.client.renderer.texture.SpriteLoader.loadSprite(id, e.getValue()));
                }
                say("citsprite atlas listed " + listed + " read " + read + " stitched " + stitched + " model text " + new String(manager.getResource(Mc.id("atwcit", "models/item/" + com.atw.modern.cit.Cit.models().iterator().next() + ".json")).get().open().readAllBytes()));
                //#endif
                say("citsprite pictures " + Mc.mc().getResourceManager().listResources("textures/item", id -> id.getNamespace().equals("atwcit")).size());
                break;
            }
            //#endif
            case "advancements": Mc.open(new net.minecraft.client.gui.screens.advancements.AdvancementsScreen(me.connection.getAdvancements())); break;
            case "ride": me.sendOpenInventory(); break;
            case "snap":
                // snap [NAME]: the game's own picture. Programs outside often see a Vulkan window black, and no more of a window than the screen has room for.
                if (!with.isEmpty() && !with.matches("[a-zA-Z0-9_.-]+")) throw new IllegalArgumentException(with);
                if (!with.isEmpty()) new java.io.File(Mc.mc().gameDirectory, "screenshots/" + with + ".png").delete();
                picture(with.isEmpty() ? null : with, said -> say("snap " + said));
                break;
            case "picture": {
                // The first button without words, such as the recipe book's.
                for (GuiEventListener child : Mc.screen().children()) if (child instanceof net.minecraft.client.gui.components.ImageButton) {
                    var b = (net.minecraft.client.gui.components.ImageButton) child;
                    //#if MC >= 11903
                    step("clickat", b.getX() + 5 + " " + (b.getY() + 5));
                    //#else
                    step("clickat", b.x + 5 + " " + (b.y + 5));
                    //#endif
                    break;
                }
                break;
            }
            case "inventory": Mc.open(new net.minecraft.client.gui.screens.inventory.InventoryScreen(me)); break;
            case "chat":
                //#if MC >= 12109
                Mc.open(new net.minecraft.client.gui.screens.ChatScreen("", false));
                //#else
                Mc.open(new net.minecraft.client.gui.screens.ChatScreen(""));
                //#endif
                break;
            case "big": Atw.minimap.big = !Atw.minimap.big; break;
            case "mapdraws": MapFilm.count(Integer.parseInt(with)); wait = 1; break;
            case "kept": MapFilm.kept = with.equals("on"); break;
            case "mapfilm": MapFilm.film(with); wait = 1; break;
            case "mapcost": {
                // The map's tick once more, timed: what it costs while the player rests, whatever the frame rate is held at.
                String[] w = with.split(" ");
                int left = Integer.parseInt(w[1]) - 1;
                long begun = System.nanoTime();
                Atw.minimap.tick();
                mapNanos.add(System.nanoTime() - begun);
                if (left > 0) steps.addFirst("mapcost " + w[0] + " " + left);
                else {
                    java.util.Collections.sort(mapNanos);
                    say(String.format(Locale.ROOT, "MAPCOST %s avg=%.3fms p50=%.3fms p99=%.3fms max=%.3fms", w[0], mapNanos.stream().mapToLong(n -> n).average().orElse(0) / 1e6,
                            mapNanos.get(mapNanos.size() / 2) / 1e6, mapNanos.get(mapNanos.size() * 99 / 100) / 1e6, mapNanos.get(mapNanos.size() - 1) / 1e6));
                    mapNanos.clear();
                }
                wait = 1;
                break;
            }
            case "map":
                // map 3d, flat, off, on, left, right, round, square, in, out or auto
                switch (with) {
                    case "3d": case "flat": c.map3d = with.equals("3d"); break;
                    case "broken": {
                        var broken = com.atw.modern.game.Diorama.class.getDeclaredMethod("broken", Object.class);
                        broken.setAccessible(true);
                        broken.invoke(null, "made to fail");
                        break;
                    }
                    case "on": case "off": Atw.minimap.turn(with.equals("on")); break;
                    case "rooms": case "surface": c.mapRooms = with.equals("rooms"); break;
                    case "slow": { // the change between surface and room takes eight seconds
                        var time = com.atw.optimalzone.map.MapChange.class.getDeclaredField("time");
                        time.setAccessible(true);
                        time.setInt(null, 8000);
                        break;
                    }
                    case "left": c.place().corner = 0; break; // beside Lunar's own, where that is there too
                    case "change": say("map " + Atw.minimap.change()); break;
                    case "point": Atw.minimap.point(); break;
                    case "add": com.atw.modern.link.LunarMap.add(me.getX() + 40, me.getY(), me.getZ() + 25); break;
                    case "where": say("map " + com.atw.modern.link.LunarMap.where()); break;
                    case "round": case "square": com.atw.modern.link.LunarMap.set("mapShape", with.equals("round") ? "circle" : "square"); break;
                    case "north": case "turning": com.atw.modern.link.LunarMap.set("rotateWithPlayer", String.valueOf(with.equals("turning"))); break;
                    default: Atw.minimap.zoom(with);
                }
                break;
            case "tags": for (var one : fakes) Atw.tags.put(new LevelTag(one.getUUID(), "&7[&a212*&7] ", "&f4.21")); break;
            case "pearl": me.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ENDER_PEARL)); break;
            case "tag": Atw.tags.put(new LevelTag(fakes.get(0).getUUID(), "&7[&a212*&7] ", "&f4.21")); break;
            case "packs": say("packs " + PackList.chosen()); break;
            case "state":
                say(String.format(Locale.ROOT, "state pos=%.2f,%.2f,%.2f ground=%b safewalk=%b fakes=%d glow=%s color=%s invisibleGlow=%s path=%s renderer=%s", me.getX(), me.getY(), me.getZ(),
                        Mc.grounded(me), c.safeWalk, fakes.size(), fakes.isEmpty() ? "-" : Outline.glows(fakes.get(0)), fakes.isEmpty() ? "-" : Integer.toHexString(Outline.color(fakes.get(0))),
                        fakes.stream().filter(f -> f.isInvisible()).map(Outline::glows).findFirst().orElse(null), Projectiles.path(1) == null ? "none" : "shown", System.getProperty("java.version")));
                break;
            case "turn":
                // turn on|off ID...: Lunar's mods as their switches do. Without ids: which are on.
                Pages.turn(with);
                break;
            case "actions": Pages.actions(with); break;
            case "sendon": say("sendon " + SendOn.ask(with)); break;
            case "shown": say("shown " + com.atw.modern.link.LunarMap.shows()); break;
            case "parts": say("parts " + com.atw.modern.link.LunarMods.describe(with)); break;
            case "point": Pages.point(number(with, 0, 0), number(with, 1, 0), number(with, 2, 1)); break;
            case "down": say("down " + Pages.down(number(with, 0, 0), number(with, 1, 0), number(with, 2, 1))); break;
            case "up": Pages.up(); break;
            case "find": say("find " + Pages.scrollTo(with)); break;
            case "show": say("show " + Pages.show(with)); break;
            case "settings": say("settings " + Pages.settings()); break;
            case "group": Pages.group(with); break;
            case "set": say("set " + Pages.set(with)); break;
            case "setting": say("setting " + Pages.setting(with)); break;
            case "default": Pages.reset(with); break;
            case "use": say("use " + with + " " + Pages.use(with)); break;
            case "cards": say("cards " + Pages.cards(with)); break;
            case "atw": com.atw.rebrand.skin.RowTour.show(with); break;
            case "rows": say("rows " + (with.equals("ask") ? com.atw.rebrand.skin.RowTour.ask() : com.atw.rebrand.skin.RowTour.all(with.isEmpty() ? "0" : with))); break;
            case "list": say("list " + com.atw.rebrand.skin.RowTour.list(with)); break;
            case "size": Pages.window((int) number(with, 0, 1920), (int) number(with, 1, 1080)); break;
            case "scale": Pages.scale(Integer.parseInt(with)); break;
            case "loadpacks": Mc.mc().reloadResourcePacks(); break;
            case "overlay": say("overlay " + Pages.loading() + " loading " + Pages.loaded()); break;
            case "menukey": Mc.press(com.atw.modern.game.Keys.toGame(com.atw.modern.link.LunarMods.menuCode())); break;
            case "strike": Mc.press(com.atw.modern.game.Keys.toGame(Integer.parseInt(with))); break;
            case "esc": Mc.press(com.atw.modern.game.Keys.toGame(256)); break;
            case "window": say("window " + com.atw.modern.old.Display.getWidth() + "x" + com.atw.modern.old.Display.getHeight() + " gui " + com.atw.modern.game.Canvas.scale()); break;
            //#if MC >= 260400
            case "swipe": {
                // swipe PARTS: a trackpad swipe downwards, 120 events a second, PARTS of a notch for each point, through the game's own entry.
                double part = Double.parseDouble(with);
                long window = Mc.mc().getWindow().handle();
                Thread fingers = new Thread(() -> {
                    double run = 34;
                    long next = System.nanoTime();
                    for (int i = 0; run >= 1; i++) {
                        double point = i < 40 ? Math.max(1, Math.round(40 * Math.sin(Math.PI * i / 60))) : Math.rint(run);
                        if (i >= 40) run *= 0.94;
                        Mc.mc().execute(() -> Mc.mc().mouseHandler.onScroll(window, 0, -point * part));
                        next += 8_333_333;
                        java.util.concurrent.locks.LockSupport.parkNanos(next - System.nanoTime());
                    }
                }, "swipe");
                fingers.setDaemon(true);
                fingers.start();
                break;
            }
            case "chord": {
                // chord MODS CODE...: keys with Shift 1, Ctrl 2, Alt 4, Cmd 8 held, as the event says it.
                String[] w = with.split(" ");
                int held = Integer.parseInt(w[0]), mods = (held & 1) | (held & 2) << 5 | (held & 4) << 6 | (held & 8) << 7;
                for (int i = 1; i < w.length; i++)
                    Mc.mc().keyboardHandler.keyPress(Mc.mc().getWindow().handle(), 1, new net.minecraft.client.input.KeyEvent(com.atw.modern.game.Keys.toGame(Integer.parseInt(w[i])), 0, mods, false));
                break;
            }
            //#endif
            case "mac": {
                // mac fingers|momentum|mouse|off: what macOS would say about the turns that follow.
                Class<?> type = Class.forName("com.atw.modern.game.MacEvent");
                java.lang.reflect.Constructor<?> make = type.getDeclaredConstructor(boolean.class, boolean.class);
                java.lang.reflect.Field kept = type.getDeclaredField("pretended");
                make.setAccessible(true);
                kept.setAccessible(true);
                kept.set(null, with.equals("off") ? null : make.newInstance(!with.equals("mouse"), with.equals("momentum")));
                break;
            }
            case "trace": ScrollTrace.start(with); break;
            case "wheel": Mc.wheel(Double.parseDouble(with)); break;
            case "type":
                //#if MC >= 260300
                // The system sends letters only while the game listens for them.
                java.lang.reflect.Field listening = Mc.mc().textInputManager().getClass().getDeclaredField("textInputEnabled");
                listening.setAccessible(true);
                if (!listening.getBoolean(Mc.mc().textInputManager())) { say("ERROR type " + with + ": the game does not listen for letters"); break; }
                Mc.mc().keyboardHandler.textInput(Mc.mc().getWindow().handle(), with);
                //#else
                for (char letter : with.toCharArray()) Mc.type(letter);
                //#endif
                break;
            case "tap": {
                // Design pixels from the middle of the window, then through the real click path.
                String[] w = with.split(" ");
                double s = Pages.scale(w.length > 2 ? Double.parseDouble(w[2]) : 1), g = com.atw.modern.game.Canvas.scale();
                double x = (com.atw.modern.old.Display.getWidth() / 2.0 + (Double.parseDouble(w[0]) - 720) * s) / g, y = (com.atw.modern.old.Display.getHeight() / 2.0 + (Double.parseDouble(w[1]) - 405) * s) / g;
                say("tap " + ((AtwScreen) Mc.screen()).click(x, y, com.atw.modern.game.Keys.mouseToGame(0)));
                com.atw.modern.old.Mouse.left = false;
                break;
            }
            //#if MC >= 260300
            case "mouse": {
                // mouse X Y move|down|up: real pixels through the game's own entry, which window messages do not reach here.
                String[] w = with.split(" ");
                long window = Mc.mc().getWindow().handle();
                Mc.mc().mouseHandler.onMove(window, Double.parseDouble(w[0]), Double.parseDouble(w[1]), 0, 0);
                if (!w[2].equals("move")) Mc.mc().mouseHandler.onButton(window, new net.minecraft.client.input.MouseButtonInfo(com.atw.modern.game.Keys.mouseToGame(0), 0), w[2].equals("down") ? 1 : 0);
                wait = 6;
                break;
            }
            //#endif
            case "letgo": {
                // letgo X Y: the left button goes up there, after clickat.
                double x = number(with, 0, 0), y = number(with, 1, 0);
                //#if MC >= 12109
                Mc.screen().mouseReleased(new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(com.atw.modern.game.Keys.mouseToGame(0), 0)));
                //#else
                Mc.screen().mouseReleased(x, y, 0);
                //#endif
                break;
            }
            case "clickat": {
                // Through the screen's own input method, as Minecraft's mouse handler calls it.
                double x = Double.parseDouble(with.split(" ")[0]), y = Double.parseDouble(with.split(" ")[1]);
                //#if MC >= 12109
                boolean hit = Mc.screen().mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y, new net.minecraft.client.input.MouseButtonInfo(com.atw.modern.game.Keys.mouseToGame(0), 0)), false);
                //#else
                boolean hit = Mc.screen().mouseClicked(x, y, 0);
                //#endif
                say("clickat " + hit);
                break;
            }
            //#if MC >= 260300
            case "keyevent": {
                // SDL3 leaves the window out of events for a window without focus, and the game drops those.
                int code = Integer.parseInt(with);
                long window = Mc.mc().getWindow().handle();
                for (int action = 1; action >= 0; action--)
                    //#if MC >= 260400
                    Mc.mc().keyboardHandler.keyPress(window, action, new net.minecraft.client.input.KeyEvent(code, 0, 0, false));
                    //#else
                    Mc.mc().keyboardHandler.keyPress(window, action, new net.minecraft.client.input.KeyEvent(code, 0, 0));
                    //#endif
                break;
            }
            //#endif
            case "gui": say("gui " + com.atw.modern.game.Canvas.width() + "x" + com.atw.modern.game.Canvas.height()); break;
            //#if MC >= 12111
            case "lan": {
                // lan PORT: this world for a second game on the same computer, without accounts.
                var host = Mc.mc().getSingleplayerServer();
                host.setUsesAuthentication(false);
                //#if MC >= 260300
                say("lan " + host.publishServer(net.minecraft.server.MinecraftServer.MultiplayerScope.LAN, false, Integer.parseInt(with)));
                //#elif MC >= 260200
                say("lan " + host.publishServer(net.minecraft.server.MinecraftServer.MultiplayerScope.LAN, Integer.parseInt(with)));
                //#else
                say("lan " + host.publishServer(net.minecraft.world.level.GameType.CREATIVE, false, Integer.parseInt(with)));
                //#endif
                break;
            }
            //#endif
            //#if MC >= 12000
            case "connect": Watch.connect(with); break;
            case "ground": Ground.next(with); break;
            case "servers": Mc.open(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(new net.minecraft.client.gui.screens.TitleScreen())); break;
            case "places": Watch.buttons(); break;
            case "cancel": Watch.cancel(with.equals("esc")); break;
            //#endif
            //#if MC >= 11800
            case "modded": say("modded " + net.minecraft.client.Minecraft.checkModStatus().fullDescription() + " / server hears " + net.minecraft.client.ClientBrandRetriever.getClientModName()); break;
            //#endif
            case "prop": System.setProperty(with.split(" ")[0], with.split(" ")[1]); break;
            case "now": say("NOW " + System.currentTimeMillis()); break;
            case "quit": Mc.mc().stop(); break;
            case "shader": {
                // shader PACK.zip or off, as a click on the Shaders page ends.
                var load = Class.forName("com.atw.rebrand.skin.Shaders").getDeclaredMethod("load", String.class);
                load.setAccessible(true);
                load.invoke(null, with.equals("off") ? "" : with);
                break;
            }
            case "pack": {
                // What draws, the pack Iris has in use, whether it gave up on it, and whether the window is in front: macOS halves the frames of one that is not.
                var engine = Class.forName("com.atw.rebrand.skin.GameShaders").getDeclaredConstructor();
                engine.setAccessible(true);
                Object shaders = engine.newInstance();
                StringBuilder words = new StringBuilder();
                for (String ask : new String[]{"renderer", "present", "pack", "works"}) {
                    var method = shaders.getClass().getMethod(ask);
                    method.setAccessible(true);
                    words.append(ask).append('=').append(method.invoke(shaders)).append(' ');
                }
                say("pack " + words + "front=" + Mc.mc().isWindowActive());
                break;
            }
            case "looks":
            case "pick": {
                // With the Shaders page open (tab 3). looks: what it offers. pick ID: as a click on that look.
                Class<?> pages = Class.forName("com.atw.rebrand.skin.Shaders");
                var held = pages.getDeclaredField("LINK");
                held.setAccessible(true);
                Object link = held.get(null);
                if (what.equals("pick")) {
                    var use = link.getClass().getDeclaredMethod("use", String.class);
                    use.setAccessible(true);
                    use.invoke(link, with);
                    break;
                }
                var state = link.getClass().getDeclaredMethod("state");
                state.setAccessible(true);
                Object now = state.invoke(link);
                StringBuilder all = new StringBuilder(now == null ? "none yet" : "");
                if (now != null) {
                    var list = now.getClass().getDeclaredMethod("rows");
                    list.setAccessible(true);
                    for (Object row : (List<?>) list.invoke(now)) for (String part : new String[]{"name", "note", "active"}) {
                        var field = row.getClass().getDeclaredField(part);
                        field.setAccessible(true);
                        all.append(part.equals("name") ? "; " : " ").append(field.get(row));
                    }
                    for (String part : new String[]{"offer", "level", "status"}) {
                        var get = now.getClass().getDeclaredMethod(part);
                        get.setAccessible(true);
                        all.append(" | ").append(get.invoke(now));
                    }
                }
                say("looks " + all);
                break;
            }
            //#if MC >= 260300
            case "full":
                // full on|off: full screen, by the option that F11 changes too.
                Mc.mc().options.fullscreen().set(with.equals("on"));
                say("full " + Mc.mc().options.fullscreen().get());
                break;
            //#endif
            case "heap":
                System.gc();
                say("heap " + (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() >> 20) + " MB after tidying");
                break;
            case "worldscale": {
                // worldscale PERCENT [METALFX|BILINEAR] [OFF|LOW|HIGH]: Pure Metal draws the world smaller and scales it up. Not saved. Alone: what is in use.
                String[] w = with.split(" ");
                Class<?> scale = Class.forName("io.github.imcinq.puremetal.scale.ScaleConfig");
                if (w.length > 1) {
                    Object way = null;
                    for (Object each : scale.getMethod("upscaler").getReturnType().getEnumConstants()) if (each.toString().equals(w[1])) way = each;
                    scale.getMethod("setUpscaler", way.getClass()).invoke(null, way);
                }
                if (w.length > 2) {
                    // Without a public way to set it for one session, straight into the field.
                    var sharp = scale.getDeclaredField("sharpening");
                    sharp.setAccessible(true);
                    for (Object each : sharp.getType().getEnumConstants()) if (each.toString().equals(w[2])) sharp.set(null, each);
                }
                if (!with.isEmpty()) scale.getMethod("setScaleTransient", int.class).invoke(null, Integer.parseInt(w[0]));
                say("worldscale " + scale.getMethod("scale").invoke(null) + " " + scale.getMethod("effectiveUpscaler").invoke(null) + " " + scale.getMethod("sharpening").invoke(null));
                break;
            }
            case "ownlook": {
                // ownlook OFF|LOW|MEDIUM|HIGH: Pure Metal's own looks.
                Class<?> looks = Class.forName("io.github.imcinq.puremetal.visual.Shaders");
                for (var set : looks.getMethods()) if (set.getName().equals("setPreset") && set.getParameterCount() == 1) {
                    for (Object each : set.getParameterTypes()[0].getEnumConstants()) if (each.toString().equalsIgnoreCase(with)) set.invoke(null, each);
                }
                say("ownlook " + looks.getMethod("preset").invoke(null));
                break;
            }
            case "options": {
                // The page of one of our mods, with the Mods page open.
                Pages.mod(with);
                for (var mod : com.atw.modern.ModList.ALL) if (mod.name.equals(with)) for (var row : mod.rows) say("option " + row.name + " = " + row.get.get());
                break;
            }
            case "mod": say("mod " + with + " " + Pages.mod(with)); break;
            case "words": say("words " + Pages.words()); break;
            case "modlist": say("modlist " + Pages.list()); break;
            case "lunarmod": {
                // lunarmod ID on: switches one of Lunar's mods.
                String[] w = with.split(" ");
                for (var mod : com.atw.modern.link.LunarMods.all()) if (mod.id.equalsIgnoreCase(w[0])) mod.turn(w[1].equals("on"));
                break;
            }
            case "enter": {
                // Opens the first world and says yes to whatever is asked before an older one is upgraded, until the player stands in it.
                int tries = with.isEmpty() ? 0 : Integer.parseInt(with);
                if (me != null && Mc.mc().level != null && Mc.screen() == null) {
                    say("entered after " + tries);
                    break;
                }
                if (tries > 600) throw new IllegalStateException("no world");
                steps.addFirst("enter " + (tries + 1));
                wait = 10;
                Screen now = Mc.screen();
                if (now instanceof AtwScreen && Mc.mc().level == null && tries > 2) Mc.open(new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(now));
                else if (now instanceof net.minecraft.client.gui.screens.worldselection.SelectWorldScreen) {
                    if (tries % 20 == 0) step("openworld", "");
                } else if (now != null && !(now instanceof AtwScreen)) {
                    for (String label : buttons()) if (!label.isEmpty() && !label.matches("(?i)cancel|back|no") && press(label)) break;
                }
                break;
            }
            case "openworld": {
                for (GuiEventListener child : Mc.screen().children()) if (child instanceof net.minecraft.client.gui.screens.worldselection.WorldSelectionList) {
                    Object first = ((net.minecraft.client.gui.screens.worldselection.WorldSelectionList) child).children().get(0);
                    if (!(first instanceof net.minecraft.client.gui.screens.worldselection.WorldSelectionList.WorldListEntry)) {
                        // The list is still being read.
                        steps.addFirst(what);
                        wait = 5;
                        return;
                    }
                    ((net.minecraft.client.gui.screens.worldselection.WorldSelectionList.WorldListEntry) first).joinWorld();
                    say("openworld");
                    return;
                }
                break;
            }
            //#if MC == 260401
            case "sunsides": com.atw.modern.shaders.SunSides.wanted = with.equals("on"); break;
            //#endif
            //#if MC == 260401
            case "film": Film.begin(with); wait = 1; break;
            case "spots": com.atw.modern.shaders.Spot.wanted = with.equals("on"); break;
            case "fullwords": com.atw.modern.shaders.FullSize.wanted = with.equals("on"); break;
            //#endif
            //#if MC >= 260300
            case "offscreen": {
                // offscreen on|off: nothing goes to the window, so that a hidden desktop or a driver's limit does not set the pace.
                for (String name : new String[]{"surfaceIsInvalid", "windowSurfaceNeedsReconfiguring"}) {
                    var field = net.minecraft.client.Minecraft.class.getDeclaredField(name);
                    field.setAccessible(true);
                    field.setBoolean(Mc.mc(), with.equals("on") == name.equals("surfaceIsInvalid"));
                }
                break;
            }
            //#endif
            //#if MC >= 11900
            case "unlimit":
                Mc.mc().options.framerateLimit().set(260);
                Mc.mc().options.enableVsync().set(false);
                //#if MC >= 12102
                // Else 30 frames a second after a minute without a key. Lunar's own file of options wins over options.txt, so it is said here.
                Mc.mc().options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
                //#endif
                break;
            //#else
            case "unlimit": Mc.mc().options.framerateLimit = 260; Mc.mc().options.enableVsync = false; break;
            //#endif
            //#if MC >= 12000
            case "fps": {
                // The mean of the game's own counter over the given seconds.
                fpsLeft = Integer.parseInt(with);
                fpsSum = fpsCount = 0;
                wait = 20;
                break;
            }
            //#endif
            default: say("unknown " + what);
        }
    }

    private static void inside(Object from, int depth) throws Exception {
        for (Class<?> type = from.getClass(); type != null && type.getName().startsWith("com.moonsworth"); type = type.getSuperclass()) {
            say("  ".repeat(depth) + "class " + type.getName() + " implements " + java.util.Arrays.stream(type.getInterfaces()).map(Class::getName).toList());
            for (var f : type.getDeclaredFields()) {
                f.setAccessible(true);
                Object value = java.lang.reflect.Modifier.isStatic(f.getModifiers()) ? "static" : f.get(from);
                String text = String.valueOf(value);
                say("  ".repeat(depth) + "  " + f.getName() + " = " + (value == null ? "null" : value.getClass().getName()) + " " + text.substring(0, Math.min(90, text.length())));
                if (depth < 1 && value != null && value.getClass().getName().startsWith("com.moonsworth") && value != from) inside(value, depth + 1);
            }
        }
    }

    private static double number(String words, int index, double otherwise) {
        String[] w = words.split(" ");
        return index < w.length && !w[index].isEmpty() ? Double.parseDouble(w[index]) : otherwise;
    }

    private static KeyMapping key(String name) {
        var o = Mc.mc().options;
        return name.equals("use") ? o.keyUse : name.equals("forward") ? o.keyUp : name.equals("attack") ? o.keyAttack : name.equals("list") ? o.keyPlayerList : o.keyJump;
    }

    /** The game's own picture into screenshots. Without a name it gets the time. */
    static void picture(String name, java.util.function.Consumer<String> then) {
        net.minecraft.client.Screenshot.grab(Mc.mc().gameDirectory, name == null ? null : name + ".png",
                //#if MC < 11700
                Mc.mc().getWindow().getWidth(), Mc.mc().getWindow().getHeight(),
                //#endif
                //#if MC >= 260200
                Mc.mc().gameRenderer.mainRenderTarget(),
                //#else
                Mc.mc().getMainRenderTarget(),
                //#endif
                //#if MC >= 12106
                1,
                //#endif
                said -> then.accept(said.getString()));
    }

    static void turn(LocalPlayer me, float yaw, float pitch) {
        //#if MC >= 11700
        me.setYRot(yaw);
        me.setXRot(pitch);
        //#else
        me.yRot = yaw;
        me.xRot = pitch;
        //#endif
        me.yRotO = yaw;
        me.xRotO = pitch;
    }

    private static void server(String line) {
        var server = Mc.mc().getSingleplayerServer();
        server.execute(() -> {
            //#if MC >= 11900
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), line);
            //#else
            server.getCommands().performCommand(server.createCommandSourceStack(), line);
            //#endif
        });
    }

    private static void chat(String line) {
        //#if MC >= 11903
        Mc.mc().getConnection().sendCommand(line);
        //#elif MC >= 11900
        Mc.mc().player.commandSigned(line, null);
        //#else
        Mc.mc().player.chat("/" + line);
        //#endif
    }

    /** fake NAME dx dy dz [invisible]: a player only this client knows, beside us. */
    private void fake(String[] w) { fake(w, new GameProfile(UUID.nameUUIDFromBytes(w[0].getBytes()), w[0])); }

    private void fake(String[] w, GameProfile who) {
        LocalPlayer me = Mc.mc().player;
        //#if MC >= 11900 && MC < 11903
        RemotePlayer p = new RemotePlayer(Mc.mc().level, who, null);
        //#else
        RemotePlayer p = new RemotePlayer(Mc.mc().level, who);
        //#endif
        double x = me.getX() + Double.parseDouble(w[1]), y = me.getY() + Double.parseDouble(w[2]), z = me.getZ() + Double.parseDouble(w[3]);
        p.setPos(x, y, z);
        p.xo = p.xOld = x;
        p.yo = p.yOld = y;
        p.zo = p.zOld = z;
        p.setInvisible(w.length > 4);
        //#if MC >= 12002
        p.setId(-1000 - fakes.size());
        Mc.mc().level.addEntity(p);
        //#else
        Mc.mc().level.addPlayer(-1000 - fakes.size(), p);
        //#endif
        fakes.add(p);
        say("fake " + w[0]);
    }

    static boolean listing;

    private void fighters(int many) throws Exception {
        var link = Mc.mc().getConnection();
        for (int i = fakes.size(); i < many; i++) {
            String name = "Rival" + i;
            GameProfile who = new GameProfile(rival(name), name);
            //#if MC >= 11903
            var info = new net.minecraft.client.multiplayer.PlayerInfo(who, false);
            link.getListedOnlinePlayers().add(info);
            //#elif MC >= 11900
            var update = new net.minecraft.network.protocol.game.ClientboundPlayerInfoPacket.PlayerUpdate(who, 40, net.minecraft.world.level.GameType.SURVIVAL, null, null);
            var info = new net.minecraft.client.multiplayer.PlayerInfo(update, null, false);
            //#elif MC >= 11700
            var info = new net.minecraft.client.multiplayer.PlayerInfo(new net.minecraft.network.protocol.game.ClientboundPlayerInfoPacket.PlayerUpdate(who, 40, net.minecraft.world.level.GameType.SURVIVAL, null));
            //#else
            var packet = new net.minecraft.network.protocol.game.ClientboundPlayerInfoPacket();
            var info = new net.minecraft.client.multiplayer.PlayerInfo(packet.new PlayerUpdate(who, 40, net.minecraft.world.level.GameType.SURVIVAL, null));
            //#endif
            register(link, rival(name), info);
            fake(new String[]{name, String.valueOf(i % 8 * 2 - 7), "0", String.valueOf(5 + i / 8 * 1.4)}, who);
            RemotePlayer p = fakes.get(i);
            //#if MC >= 11900
            p.syncPacketPositionCodec(p.getX(), p.getY(), p.getZ());
            //#else
            p.setPacketCoordinates(p.getX(), p.getY(), p.getZ());
            //#endif
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_LEGGINGS));
            p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_BOOTS));
        }
    }

    private void activity() {
        var me = Mc.mc().player;
        if (me == null) {
            traffic = effects = 0;
            return;
        }
        int tick = sequence++;
        for (int i = 0; i < traffic; i++) {
            int id = (tick * traffic + i) % fakes.size();
            var p = fakes.get(id);
            me.connection.handleMoveEntity(new net.minecraft.network.protocol.game.ClientboundMoveEntityPacket.Rot(
                    p.getId(), (byte) (128 + (tick + id) % 31 - 15), (byte) 0, true));
            if (id % 5 == 1) p.hurtTime = 8;
            if (id % 7 == 3) p.setShiftKeyDown(tick % 40 < 20);
            //#if MC >= 260300
            if ((tick + id) % 4 == 0) p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            //#else
            if ((tick + id) % 4 == 0) p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            //#endif
        }
        for (int i = 0; i < effects; i++) {
            int n = tick * effects + i;
            Mc.mc().particleEngine.createParticle(net.minecraft.core.particles.ParticleTypes.CRIT,
                    me.getX() + (n % 43 - 21) * .21, me.getY() + .4 + n * 17 % 41 * .065, me.getZ() + 5.5 + n * 31 % 97 * .09, 0, .12, 0);
        }
    }

    static void register(net.minecraft.client.multiplayer.ClientPacketListener link, UUID id, net.minecraft.client.multiplayer.PlayerInfo info) throws Exception {
        for (Class<?> type = link.getClass(); type != Object.class; type = type.getSuperclass()) for (java.lang.reflect.Field field : type.getDeclaredFields()) if (field.getType() == java.util.Map.class && !java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
            field.setAccessible(true);
            java.util.Map<Object, Object> map = (java.util.Map<Object, Object>) field.get(link);
            if (map != null && !map.isEmpty() && map.values().iterator().next() instanceof net.minecraft.client.multiplayer.PlayerInfo) {
                if (info == null) map.remove(id); else map.put(id, info);
                return;
            }
        }
        throw new IllegalStateException("missing player list");
    }

    /** The players of the connect server's crowd (scripts/tests/connect/server.py), with ids as real accounts have them: all in the player list, 12 in front of us. */
    private void marked(int many) throws Exception {
        net.minecraft.client.multiplayer.ClientPacketListener link = Mc.mc().getConnection();
        for (int i = 0; i < many; i++) {
            GameProfile who = new GameProfile(rival("Rival" + i), "Rival" + i);
            //#if MC >= 11903
            net.minecraft.client.multiplayer.PlayerInfo info = new net.minecraft.client.multiplayer.PlayerInfo(who, false);
            link.getListedOnlinePlayers().add(info);
            register(link, rival("Rival" + i), info);
            //#endif
            if (i < 12) fake(new String[] {"Rival" + i, String.valueOf((i % 6 - 2.5) * 2.2), "0", String.valueOf(5 + i / 6 * 3)}, who);
        }
        say("marked " + link.getOnlinePlayers().size());
    }

    private static UUID rival(String name) {
        UUID id = UUID.nameUUIDFromBytes(name.getBytes());
        return new UUID(id.getMostSignificantBits() & ~0xF000L | 0x4000L, id.getLeastSignificantBits());
    }

    /** Puts players into what Lunar keeps of its icons, as its service would. */
    private static void onLunar(String[] names) throws Exception {
        java.lang.reflect.Method services = Class.forName("com.atw.modern.link.LunarMods").getDeclaredMethod("services", java.util.function.Consumer.class);
        java.lang.reflect.Method question = Class.forName("com.atw.modern.link.LunarIcons").getDeclaredMethod("question", Class.class);
        services.setAccessible(true);
        question.setAccessible(true);
        java.util.function.Consumer<Object> each = service -> {
            try {
                if (service == null || question.invoke(null, service.getClass()) == null) return;
                Class<?> icon = null;
                for (java.lang.reflect.Method method : service.getClass().getDeclaredMethods()) if (method.getParameterCount() == 1 && method.getParameterTypes()[0] == UUID.class && !method.getReturnType().isPrimitive() && method.getReturnType() != Object.class) icon = method.getReturnType();
                Object made = null;
                for (java.lang.reflect.Constructor<?> maker : icon.getDeclaredConstructors()) if (maker.getParameterCount() == 3) { maker.setAccessible(true); made = maker.newInstance(0xFFFFFFFF, 0, null); }
                for (java.lang.reflect.Field field : service.getClass().getDeclaredFields()) {
                    field.setAccessible(true);
                    Object cache = field.get(service);
                    if (cache == null) continue;
                    java.lang.reflect.Method put = null;
                    for (Class<?> type : field.getType().getInterfaces().length == 0 ? new Class<?>[] {field.getType()} : field.getType().getInterfaces()) for (java.lang.reflect.Method method : type.getMethods()) if (method.getName().equals("put") && method.getParameterCount() == 2) put = method;
                    if (put != null) for (String name : names) put.invoke(cache, rival(name), made);
                    if (put != null) say("onlunar " + names.length + " as " + icon.getSimpleName());
                }
            } catch (ReflectiveOperationException wrong) { say("ERROR onlunar " + wrong); }
        };
        services.invoke(null, each);
    }

    /** Players only this client sees, in rows in front of us, as in a full lobby. */
    private void crowd(int many) {
        for (int i = 0; i < many; i++) fake(new String[] {"Rival" + i, String.valueOf((i % 16 - 7.5) * 1.3), "0", String.valueOf(5 + i / 16 * 2.2)});
    }

    private static void fly(LocalPlayer me) {
        //#if MC >= 11700
        me.getAbilities().flying = true;
        //#else
        me.abilities.flying = true;
        //#endif
        me.onUpdateAbilities();
    }

    private static String renderer() {
        //#if MC >= 12105
        return com.mojang.blaze3d.systems.RenderSystem.getDevice().getClass().getName();
        //#else
        return org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER);
        //#endif
    }

    private static List<String> buttons() {
        List<String> out = new ArrayList<>();
        Screen screen = Mc.screen();
        if (screen != null) for (GuiEventListener child : screen.children()) if (child instanceof AbstractButton) out.add(((AbstractButton) child).getMessage().getString());
        return out;
    }

    /** row LABEL@TEXT: presses the button of the pack row that starts with TEXT. */
    private static boolean pressRow(String what) {
        return false;
    }

    private static void open(String what) throws ReflectiveOperationException {
        Screen from = Mc.screen();
        if (what.equals("serverlist")) {
            // Lunar shows its own page to an account that is not signed in, so this goes past it.
            Screen list = new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(from);
            //#if MC >= 260200
            Object holder = Mc.mc().gui;
            //#else
            Object holder = Mc.mc();
            //#endif
            for (var field : holder.getClass().getDeclaredFields()) if (field.getType() == Screen.class) {
                field.setAccessible(true);
                field.set(holder, list);
                break;
            }
            //#if MC >= 12111
            list.init(com.atw.modern.game.Canvas.width(), com.atw.modern.game.Canvas.height());
            //#else
            list.init(Mc.mc(), com.atw.modern.game.Canvas.width(), com.atw.modern.game.Canvas.height());
            //#endif
            return;
        }
        Mc.open(what.equals("title") ? new net.minecraft.client.gui.screens.TitleScreen() : what.equals("worlds") ? new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(from)
                : what.equals("servers") ? new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(from)
                : what.equals("inventory") ? new net.minecraft.client.gui.screens.inventory.InventoryScreen(Mc.mc().player)
                : what.equals("safety") ? new net.minecraft.client.gui.screens.multiplayer.SafetyScreen(from)
                : what.equals("confirm") ? new net.minecraft.client.gui.screens.ConfirmScreen(yes -> Mc.open(from), Mc.words("Delete this world?"), Mc.words("It will be gone for a long time."))
                : com.atw.modern.game.GamePages.options(from));
    }

    private static boolean press(String label) {
        Screen screen = Mc.screen();
        return screen != null && Menus.pressLabel(screen, label);
    }
}
