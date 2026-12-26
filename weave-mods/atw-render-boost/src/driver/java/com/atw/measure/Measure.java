package com.atw.measure;

import com.mojang.authlib.GameProfile;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.BlockPos;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.weavemc.api.event.*;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

/**
 * Measures 1.8.9 by itself: does the steps of the file named by -Datw.measure, one in a line, writes what it finds beside it (.out), and ends. For
 * scripts/mac/classic_measure.py. Only ever in a throwaway package, with worlds on this computer.
 */
public final class Measure implements Runnable {
    private static Path plan, out;
    private static final Map<String, int[]> PICTURES = new HashMap<String, int[]>();
    private static final List<EntityOtherPlayerMP> CROWD = new ArrayList<EntityOtherPlayerMP>();
    private static Boolean regions;
    private final Deque<String> steps = new ArrayDeque<String>();
    private int wait, calm, built, still = -1;
    private long settling, watching, handed;
    private int hands, tries;
    private boolean pressed, fight;
    private double[] pin;
    private String picture;
    private boolean kinds;
    private double drift;
    private long drifted;
    private boolean ready;

    static Path plan() { return plan; }

    static void say(String line) {
        System.out.println("[ATWMEASURE] " + line);
        try { Files.write(out, Collections.singletonList(line), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND); }
        catch (IOException full) { /* It is in the log too. */ }
    }

    public Measure() {
        String file = System.getProperty("atw.measure");
        plan = Paths.get(file);
        out = Paths.get(file + ".out");
        EventBus.subscribe(RenderWorldEvent.class, e -> frame());
        EventBus.subscribe(RenderGameOverlayEvent.Post.class, e -> finished());
    }

    /** Once a tick, from Start. */
    @Override public void run() {
        Minecraft game = Minecraft.getMinecraft();
        if (!ready) {
            if (game.currentScreen == null && game.theWorld == null) return;
            ready = true;
            try { steps.addAll(Files.readAllLines(plan, StandardCharsets.UTF_8)); }
            catch (IOException none) { say("ERROR no plan"); }
            say("READY");
        }
        for (int i = 0; i < CROWD.size(); i++) {
            EntityOtherPlayerMP player = CROWD.get(i);
            player.ticksExisted = 100;
            // What a fight adds to a picture: red flashes and sneaking.
            player.hurtTime = fight && i % 5 == 1 ? 8 : 0;
            player.maxHurtTime = 10;
            player.setSneaking(fight && i % 7 == 3);
            if (kinds) { player.hurtTime = i % 8 == 4 ? 8 : 0; player.setSneaking(i % 8 == 3); player.setInvisible(i % 8 == 2); }
        }
        Lobby.tick(game);
        Frames.tick();
        Factors.tick();
        Events.tick();
        if (mixing) mix(game);
        if (picture != null || Frames.busy() || Flip.busy() || Factors.busy() || Events.busy() || ListClock.busy()) return;
        if (wait > 0) { wait--; return; }
        while (!steps.isEmpty() && wait == 0 && picture == null && !Frames.busy() && !Flip.busy() && !Factors.busy() && !Events.busy() && !ListClock.busy()) {
            String step = steps.poll().trim();
            if (step.isEmpty()) continue;
            String[] words = step.split(" ");
            try { step(game, words); }
            catch (Throwable error) { say("ERROR " + step + ": " + error); error.printStackTrace(); }
        }
    }

    private void step(Minecraft game, String[] w) throws Exception {
        EntityPlayerSP me = game.thePlayer;
        String rest = String.join(" ", Arrays.asList(w).subList(1, w.length));
        switch (w[0]) {
            case "wait": wait = Integer.parseInt(w[1]); break;
            case "world":
                game.launchIntegratedServer(w[1], w[1], new WorldSettings(Long.parseLong(w[2]), WorldSettings.GameType.CREATIVE, false, false, w.length > 3 ? WorldType.FLAT : WorldType.DEFAULT).enableCommands());
                break;
            case "server": MinecraftServer.getServer().addScheduledTask(() -> { MinecraftServer.getServer().getCommandManager().executeCommand(MinecraftServer.getServer(), rest); }); break;
            case "free":
                game.gameSettings.limitFramerate = 260;
                game.gameSettings.enableVsync = false;
                game.gameSettings.clouds = 0;
                game.gameSettings.viewBobbing = false;
                Display.setVSyncEnabled(false);
                break;
            case "pin":
                pin = new double[5];
                for (int i = 0; i < 5; i++) pin[i] = Double.parseDouble(w[i + 1]);
                break;
            case "settle": settle(w[1]); break;
            case "wall":
                for (int x = -9; x <= 9; x++) for (int y = -1; y < 4; y++) if (Math.floorMod(x, 4) < 2)
                    game.theWorld.setBlockState(new BlockPos(pin[0] + x, pin[1] + y, pin[2] + 3), Blocks.stone.getDefaultState());
                break;
            case "crowd": for (int i = 0; i < Integer.parseInt(w[1]); i++) player(game, i); say("crowd " + CROWD.size()); break;
            case "kinds": kinds(); break;
            case "outline": outline(w[1].equals("on")); break;
            case "ground": ground(game, w[1]); break;
            case "update": Class.forName("com.atw.renderboost.MacFrames").getField("lean").setBoolean(null, w[1].equals("lean")); break;
            case "engine": say("engine " + w[1] + " answered " + engine(w[1].equals("on") ? 1 : 0)); break;
            // connect 127.0.0.1:PORT, then "entered" until the lobby is there, then "round NAME" for one round of it.
            case "connect": Lobby.connect(game, w[1]); break;
            case "entered": if (!Lobby.round()) { steps.addFirst(step(w)); wait = 1; } break;
            case "round": if (Lobby.part() != 0 || Lobby.at() < 1 || Lobby.at() > 1.5) { steps.addFirst(step(w)); wait = 1; } else { say("ROUND " + w[1]); boolean only = w.length > 2 && w[2].equals("ticks"); if (only) Sampler.startTicks(); else if (w.length > 2) Sampler.start(Long.parseLong(w[2])); Frames.profile = w.length > 2 && !only ? Paths.get(plan + "." + w[1]) : null; Frames.begin(w[1], 19.9 - Lobby.at(), false); } break;
            case "at": { double t = Lobby.at() - Double.parseDouble(w[1]); if (t < 0 || t > .2) { steps.addFirst(step(w)); wait = 1; } break; }
            // Without showing frames, as hidden desktops hold that back: at most two wait for the graphics chip.
            case "show": Frames.hidden = w[1].equals("off"); break;
            case "side": mix.get(w[1].charAt(0) - 'a').add(rest.substring(2)); break;
            case "turns": turnLasts = Double.parseDouble(w[1]); break;
            case "mix": mixing = !w[1].equals("off"); parts = w[1].equals("parts"); turned = w[1].equals("even") ? 0 : 1; mixed = -1; break;
            // The next round notes what the chip does.
            case "chip": Chip.start(); break;
            // calls NAME FRAMES: who makes which OpenGL calls in the next frames. Needs -Datw.measure.calls=true, and the game is slow meanwhile.
            case "calls": Calls.start(w[1], Integer.parseInt(w[2]), plan); break;
            // events NAME SECONDS: what each frame held and how long it took, see Events.
            case "events": Events.begin(w[1], Double.parseDouble(w[2])); break;
            // factors NAME SECONDS CLASS.FIELD ...: many switches at random at once, see Factors.
            case "factors": Factors.begin(w[1], Double.parseDouble(w[2]), w, 3); break;
            // listclock NAME SECONDS: where the player list's time goes, see ListClock.
            case "listclock": ListClock.begin(w[1], Double.parseDouble(w[2])); break;
            // samelist NAME: the player list with ListIcons off and on, pixel by pixel and in time, after the next frame.
            case "samelist": Frames.window = () -> { try { Same.list(w[1]); } catch (Exception | LinkageError failed) { failed.printStackTrace(); say("ERROR samelist " + failed); } }; break;
            // samechat NAME: the chat both ways, after the next frame.
            case "samechat": Frames.window = () -> { try { Same.chat(w[1]); } catch (Exception | LinkageError failed) { say("ERROR samechat " + failed); } }; break;
            // same NAME FRAMES CLASS FIELD: our map painted with that switch off and on in the same frame.
            case "same": Same.start(w[1], Integer.parseInt(w[2]), w[3], w[4], plan); break;
            case "size":
                Display.setDisplayMode(new DisplayMode(Integer.parseInt(w[1]), Integer.parseInt(w[2])));
                java.lang.reflect.Method fit = Minecraft.class.getDeclaredMethod("resize", int.class, int.class);
                fit.setAccessible(true);
                fit.invoke(game, Display.getWidth(), Display.getHeight());
                say("SIZE " + game.displayWidth + "x" + game.displayHeight);
                break;
            case "late": Sampler.late(Long.parseLong(w[1]), Paths.get(plan + ".slow")); break;
            case "burn": Frames.burn = Double.parseDouble(w[1]); break;
            case "set": set(w[1], w[2], w[3]); break;
            case "limit": Frames.limit = Frames.Limit.valueOf(w[1].toUpperCase(Locale.ROOT)); break;
            case "front": try { front(); } catch (UnsatisfiedLinkError none) { say("front: no library"); } break;
            case "library": System.load(rest); break;
            case "bench": Frames.begin(w[1], Double.parseDouble(w[2]), w.length > 3); break;
            case "picture": picture = rest; still = 0; break;
            // Does OpenGL have the state the game believes it has? "check on", some seconds, "check off" tells.
            case "check": if (w[1].equals("on")) StateCheck.begin(); else if (w[1].equals("spoil")) StateCheck.spoil = true; else StateCheck.end(); break;
            // flip NAME SECONDS CLASS FIELD: a switch thrown at random, and what the chip needs with and without it.
            case "flip": Flip.begin(w[1], Double.parseDouble(w[2]), w[3], w[4]); break;
            case "blur": blurred(game, w.length > 1 ? w[1] : null); break;
            // What OpenGL complains about at the end of a frame. "errors" looks at another moment, when the game may have asked already.
            case "complaint": GL11.glGetError(); Frames.window = () -> say("COMPLAINT " + rest + " " + GL11.glGetError() + ", texture stack " + GL11.glGetInteger(GL11.GL_TEXTURE_STACK_DEPTH) + " of " + GL11.glGetInteger(GL11.GL_MAX_TEXTURE_STACK_DEPTH)); break;
            case "surface": Frames.window = () -> surface(game); break;
            case "info": info(game); break;
            case "fps": game.gameSettings.limitFramerate = Integer.parseInt(w[1]); break;
            case "value": { Field field = Class.forName(w[1]).getDeclaredField(w[2]); field.setAccessible(true); say("VALUE " + w[2] + " " + field.get(null)); break; }
            case "shaders": shaders(rest); break;
            case "passes": // passes NAME SECONDS [MILLISECONDS between two looks at the thread]: where the chip and the thread spend a frame
                Sampler.start(w.length > 3 ? Long.parseLong(w[3]) : 0);
                Frames.profile = Paths.get(plan + "." + w[1] + ".passes");
                Frames.begin(w[1], Double.parseDouble(w[2]), false);
                break;
            case "slow": Slow.on = w[1].equals("on"); break;
            case "bytes": GroundBytes.step(game, w); break;
            case "drift": drift = Double.parseDouble(w[1]); break;
            case "copy": { // copy FROM|TO, in the game's folder: another level of a pack, or what OptiFine made of it
                Path from = game.mcDataDir.toPath().resolve(rest.substring(0, rest.indexOf('|'))), to = game.mcDataDir.toPath().resolve(rest.substring(rest.indexOf('|') + 1));
                if (Files.isDirectory(from)) Files.move(from, to); else Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
                break;
            }
            case "dimension": {
                net.minecraft.server.management.ServerConfigurationManager all = MinecraftServer.getServer().getConfigurationManager();
                MinecraftServer.getServer().addScheduledTask(() -> all.transferPlayerToDimension(all.getPlayerList().get(0), Integer.parseInt(w[1])));
                break;
            }
            case "unpin": pin = null; break;
            case "play": game.displayGuiScreen(null); game.setIngameFocus(); break;
            case "active": // A click on the window's bar, until macOS sends the mouse and the keys here.
                if (Display.isActive()) { tries = 0; break; }
                if (++tries > 4) { say("ERROR the game does not become active"); tries = 0; break; }
                hand(game, new String[]{"hand", "click", String.valueOf(Display.getWidth() / Display.getPixelScaleFactor() / 2), "-14"});
                String handedStep = steps.poll();
                steps.addFirst("active");
                steps.addFirst("wait 6");
                steps.addFirst(handedStep);
                break;
            case "hand": hand(game, w); break;
            case "handed": if (!Files.exists(Paths.get(plan + ".hand" + w[1])) && System.nanoTime() < handed) { steps.addFirst("handed " + w[1]); wait = 1; } break;
            case "state": state(game, rest); break;
            case "scale": game.gameSettings.guiScale = Integer.parseInt(w[1]); break;
            case "fight": fight = w[1].equals("on"); break;
            case "fullscreen": game.toggleFullscreen(); break;
            case "resize": size(Integer.parseInt(w[1]), Integer.parseInt(w[2])); break;
            case "inventory": game.displayGuiScreen(new net.minecraft.client.gui.inventory.GuiInventory(me)); break;
            case "close": game.displayGuiScreen(null); break;
            // screen CLASS: any page of the game or of ours, by its class. With the page before it, or nothing.
            case "screen": {
                Object page = null;
                for (java.lang.reflect.Constructor<?> make : Class.forName(w[1]).getDeclaredConstructors()) {
                    Class<?>[] takes = make.getParameterTypes();
                    Object[] with = new Object[takes.length];
                    boolean fits = page == null;
                    for (int i = 0; i < takes.length && fits; i++) if (takes[i].isInstance(game.currentScreen)) with[i] = game.currentScreen; else if (takes[i].isInstance(game.gameSettings)) with[i] = game.gameSettings; else if (takes[i].isPrimitive()) fits = false;
                    if (!fits) continue;
                    make.setAccessible(true);
                    try { page = make.newInstance(with); } catch (java.lang.reflect.InvocationTargetException other) { /* The next one. */ }
                }
                if (page == null) say("ERROR no way to open " + w[1]); else game.displayGuiScreen((net.minecraft.client.gui.GuiScreen) page);
                break;
            }
            // Text in the first field of the open page, all of it selected.
            case "select": for (Class<?> type = game.currentScreen.getClass(); type != null; type = type.getSuperclass()) for (Field field : type.getDeclaredFields()) if (net.minecraft.client.gui.GuiTextField.class.isAssignableFrom(field.getType())) {
                field.setAccessible(true);
                net.minecraft.client.gui.GuiTextField text = (net.minecraft.client.gui.GuiTextField) field.get(game.currentScreen);
                text.setText(rest);
                text.setCursorPositionEnd();
                text.setSelectionPos(0);
            }
                break;
            case "debug": game.gameSettings.showDebugInfo = w[1].equals("on"); break;
            case "reload": { long from = System.nanoTime(); game.refreshResources(); say("RELOADED in " + (System.nanoTime() - from) / 1_000_000 + " ms"); break; }
            case "leave": game.theWorld.sendQuittingDisconnectingPacket(); game.loadWorld(null); game.displayGuiScreen(new net.minecraft.client.gui.GuiMainMenu()); CROWD.clear(); break;
            case "shoot": say("SHOT " + net.minecraft.util.ScreenShotHelper.saveScreenshot(game.mcDataDir, w[1] + ".png", game.displayWidth, game.displayHeight, game.getFramebuffer()).getUnformattedText()); break;
            case "alive": Alive.say(rest); break;
            case "vsync": Display.setVSyncEnabled(w[1].equals("on")); break;
            case "memory": { System.gc(); Runtime all = Runtime.getRuntime(); say("MEMORY java " + (all.totalMemory() - all.freeMemory() >> 20) + " MB"); break; }
            case "watch": watching = System.nanoTime() + Long.parseLong(w[1]) * 1_000_000_000L; wait = 20 * Integer.parseInt(w[1]); say("WATCHING from " + Display.getX() + "," + Display.getY()); break;
            case "errors": { int errors = 0; while (GL11.glGetError() != 0) errors++; say("ERRORS " + errors); break; }
            case "quit": say("DONE"); game.shutdown(); break;
            default: say("ERROR unknown " + w[0]);
        }
    }

    /** Two lists of steps that take turns every half second, and in the next round the other way round. With "parts" each further list has its turn after one of the first. */
    private final List<List<String>> mix = java.util.stream.Stream.generate(ArrayList<String>::new).limit(16).collect(java.util.stream.Collectors.toList());
    private boolean parts;
    /** Seconds of one turn. */
    private double turnLasts = .5;
    private int place = -1, passed;
    private boolean mixing;
    private int turned, mixed = -1;

    private void mix(Minecraft game) {
        double clock = Lobby.round() ? Lobby.at() : System.nanoTime() / 1e9;
        int now = (int) (clock / turnLasts) + turned & 1;
        if (parts) {
            int at = (int) (clock / turnLasts), sides = 0;
            for (List<String> side : mix) if (!side.isEmpty()) sides++;
            if (at != place) { place = at; passed++; }
            now = passed % 2 == 0 || sides < 2 ? 0 : 1 + passed / 2 % (sides - 1);
        }
        if (now == mixed) return;
        Frames.side = mixed = now;
        for (String step : mix.get(now)) try { step(game, step.split(" ")); } catch (Throwable error) { say("ERROR " + step + ": " + error); }
    }

    private static String step(String[] words) { return String.join(" ", words); }

    /** A switch of a mod: static fields that are no constants. */
    private static void set(String type, String name, String value) throws Exception {
        Field field = Class.forName(type).getDeclaredField(name);
        field.setAccessible(true);
        Class<?> kind = field.getType();
        field.set(null, kind == boolean.class ? (Object) Boolean.valueOf(value) : kind == int.class ? (Object) Integer.valueOf(value) : kind == long.class ? (Object) Long.valueOf(value)
                : kind == float.class ? (Object) Float.valueOf(value) : kind == double.class ? (Object) Double.valueOf(value) : value);
    }

    /**
     * Asks classic_measure.py for the real mouse and waits for it. Places are points of the window, or "design X Y" from the middle of our menus, or "tab N" of
     * the creative inventory.
     */
    private void hand(Minecraft game, String[] w) {
        StringBuilder order = new StringBuilder(w[1]);
        double scale = Display.getPixelScaleFactor(), wide = Display.getWidth() / scale, high = Display.getHeight() / scale;
        double[] at = null;
        if (w.length > 2 && w[2].equals("design")) {
            double size = Math.min(wide / 1440, high / 810);
            at = new double[]{wide / 2 + Double.parseDouble(w[3]) * size, high / 2 + Double.parseDouble(w[4]) * size};
        } else if (w.length > 2 && w[2].equals("tab")) {
            ScaledResolution gui = new ScaledResolution(game);
            double unit = gui.getScaleFactor() / scale;
            at = new double[]{((gui.getScaledWidth() - 195) / 2 + 28 * Integer.parseInt(w[3]) + 14) * unit, ((gui.getScaledHeight() - 136) / 2 - 14) * unit};
        } else if (w[1].equals("move") || w[1].equals("click") || w[1].equals("right")) at = w.length > 3 ? new double[]{Double.parseDouble(w[2]), Double.parseDouble(w[3])} : new double[]{wide / 2, high / 2};
        if (at == null) for (int i = 2; i < w.length; i++) order.append(' ').append(w[i]);
        // The bar above a window is 28 points high in Java's programs.
        else order.append(String.format(Locale.ROOT, " %.1f %.1f", Display.getX() + at[0], (Display.isFullscreen() ? 0 : Display.getY() + 28) + at[1]));
        handed = System.nanoTime() + 20_000_000_000L;
        say("HAND " + ++hands + " " + order);
        steps.addFirst("handed " + hands);
    }

    /** A pack by its file name, "off", or "?" for whether it draws: what a click on our Shaders page does in the end. */
    private static void shaders(String pack) throws Exception {
        Class<?> type = Class.forName("com.atw.rebrand.skin.GameShaders");
        java.lang.reflect.Constructor<?> make = type.getDeclaredConstructor();
        make.setAccessible(true);
        Object engine = make.newInstance();
        String asked = pack.equals("?") ? "works" : "use";
        for (Method method : type.getDeclaredMethods()) if (method.getName().equals(asked)) {
            method.setAccessible(true);
            Object answer = asked.equals("works") ? method.invoke(engine) : method.invoke(engine, pack.equals("off") ? "" : pack);
            say("SHADERS " + pack + (answer == null ? "" : " " + answer));
            return;
        }
    }

    private static Object field(Object of, String name) {
        for (Class<?> type = of.getClass(); type != null; type = type.getSuperclass()) try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        } catch (ReflectiveOperationException next) { /* In the class above, or nowhere. */ }
        return "-";
    }

    /** What the game made of the mouse. */
    private static void state(Minecraft game, String name) {
        Object screen = game.currentScreen;
        EntityPlayerSP me = game.thePlayer;
        say("STATE " + name + " screen=" + (screen == null ? "none" : screen.getClass().getSimpleName()) + " active=" + Display.isActive() + " caught=" + org.lwjgl.input.Mouse.isGrabbed()
                + " pointer=" + org.lwjgl.input.Mouse.getX() + "," + org.lwjgl.input.Mouse.getY() + " of " + Display.getWidth() + "x" + Display.getHeight()
                + (screen == null ? "" : " tab=" + field(screen, "selectedTabIndex") + " scrolled=" + field(screen, "currentScroll"))
                + (me == null ? "" : String.format(Locale.ROOT, " yaw=%.3f pitch=%.3f slot=%d target=%s", me.rotationYaw, me.rotationPitch, me.inventory.currentItem, game.objectMouseOver == null ? "-" : String.valueOf(game.objectMouseOver.getBlockPos()))));
    }

    /** Until hardly any ground is built anew for two seconds. */
    private void settle(String seconds) {
        int now = RenderChunk.renderChunksUpdated;
        if (settling == 0) { settling = System.nanoTime() + Long.parseLong(seconds) * 1_000_000_000L; calm = 0; built = now; }
        int more = now - built;
        built = now;
        // The counter starts again once a second.
        calm = Math.abs(more) <= 6 ? calm + 1 : 0;
        if (calm < 4 && System.nanoTime() < settling) { steps.addFirst("settle " + seconds); wait = 10; return; }
        if (calm < 4) say("NOT SETTLED " + more);
        settling = 0;
    }

    private void player(Minecraft game, int number) throws Exception {
        GameProfile who = new GameProfile(UUID.nameUUIDFromBytes(("P" + number).getBytes(StandardCharsets.UTF_8)), "P" + number);
        for (Field field : NetHandlerPlayClient.class.getDeclaredFields()) if (field.getType() == Map.class && !Modifier.isStatic(field.getModifiers())) {
            field.setAccessible(true);
            @SuppressWarnings("unchecked") Map<UUID, NetworkPlayerInfo> known = (Map<UUID, NetworkPlayerInfo>) field.get(game.getNetHandler());
            known.put(who.getId(), new NetworkPlayerInfo(who));
            break;
        }
        EntityOtherPlayerMP player = new EntityOtherPlayerMP(game.theWorld, who);
        double x = pin[0] + number % 8 * 2 - 7, y = pin[1], z = pin[2] + 5 + number / 8 * 2;
        player.setPositionAndRotation(x, y, z, 180, 0);
        player.prevPosX = player.lastTickPosX = x;
        player.prevPosY = player.lastTickPosY = y;
        player.prevPosZ = player.lastTickPosZ = z;
        player.prevRenderYawOffset = player.renderYawOffset = player.prevRotationYawHead = player.rotationYawHead = player.prevRotationYaw = 180;
        // Every second one in armor, as in a lobby.
        if (number % 2 == 0) {
            Item[] wears = {Items.diamond_sword, Items.diamond_boots, Items.diamond_leggings, Items.diamond_chestplate, Items.diamond_helmet};
            for (int i = 0; i < wears.length; i++) player.setCurrentItemOrArmor(i, new ItemStack(wears[i]));
        }
        game.theWorld.addEntityToWorld(-1000 - number, player);
        CROWD.add(player);
    }

    /** Of eight people one each: enchanted, unseen in armor, sneaking, hit, in dyed leather, with a block, with a bow, plain. */
    private void kinds() {
        kinds = true;
        Item[][] wears = {{Items.diamond_boots, Items.diamond_leggings, Items.diamond_chestplate, Items.diamond_helmet}, {Items.leather_boots, Items.leather_leggings, Items.leather_chestplate, Items.leather_helmet}};
        for (int i = 0; i < CROWD.size(); i++) {
            EntityOtherPlayerMP player = CROWD.get(i);
            int kind = i % 8;
            for (int slot = 0; slot < 5; slot++) player.setCurrentItemOrArmor(slot, null);
            if (kind == 0 || kind == 1 || kind == 2 || kind == 5) for (int slot = 0; slot < 4; slot++) {
                ItemStack worn = new ItemStack(wears[kind == 5 ? 1 : 0][slot]);
                if (kind == 5) ((net.minecraft.item.ItemArmor) worn.getItem()).setColor(worn, i % 16 == 5 ? 0xFF5555 : 0x5555FF);
                if (kind == 1) worn.addEnchantment(net.minecraft.enchantment.Enchantment.protection, 4);
                player.setCurrentItemOrArmor(slot + 1, worn);
            }
            ItemStack held = kind == 6 ? new ItemStack(Blocks.tnt) : kind == 7 ? new ItemStack(Items.bow) : kind == 5 ? null : new ItemStack(Items.diamond_sword);
            if (kind == 1) held.addEnchantment(net.minecraft.enchantment.Enchantment.sharpness, 5);
            player.setCurrentItemOrArmor(0, held);
        }
    }

    private static void outline(boolean on) throws Exception {
        Field field = Class.forName("com.atw.optimalzone.OverlaySettings").getDeclaredField("mod");
        field.setAccessible(true);
        Object mod = field.get(null);
        Method get = mod.getClass().getDeclaredMethod("config");
        get.setAccessible(true);
        Object config = get.invoke(mod);
        for (String name : new String[]{"outlines", "chams"}) {
            Field each = config.getClass().getDeclaredField(name);
            each.setAccessible(true);
            each.setBoolean(config, on);
        }
    }

    /** lists: what a Mac got from OptiFine with Render Regions switched on. vbo: a buffer for each piece. regions: OptiFine's large buffers. */
    private static void ground(Minecraft game, String how) throws Exception {
        Field possible = OpenGlHelper.class.getField("vboRegions");
        if (regions == null) regions = possible.getBoolean(null);
        if (how.equals("regions") && !regions) { say("SKIPPED regions: not possible in this start"); return; }
        game.gameSettings.getClass().getField("ofRenderRegions").setBoolean(game.gameSettings, !how.equals("vbo"));
        game.gameSettings.useVbo = true;
        Class.forName("com.atw.renderboost.terrain.RegionCopies").getField("honest").setBoolean(null, !how.equals("lists"));
        possible.setBoolean(null, how.equals("regions"));
        game.renderGlobal.loadRenderers();
        say("ground " + how + ", vertex buffers " + OpenGlHelper.useVbo());
    }

    static String seen() {
        try {
            Field field = Minecraft.getMinecraft().renderGlobal.getClass().getDeclaredField("countEntitiesRendered");
            field.setAccessible(true);
            return String.valueOf(field.getInt(Minecraft.getMinecraft().renderGlobal));
        } catch (ReflectiveOperationException other) { return "0"; }
    }

    private void frame() {
        boolean down = org.lwjgl.input.Mouse.isButtonDown(0);
        if (down && !pressed && System.nanoTime() < watching) {
            ScaledResolution gui = new ScaledResolution(Minecraft.getMinecraft());
            say("CLICK pixel " + org.lwjgl.input.Mouse.getX() + "," + org.lwjgl.input.Mouse.getY() + " of " + Display.getWidth() + "x" + Display.getHeight() + ", gui " + org.lwjgl.input.Mouse.getX() * gui.getScaledWidth() / Display.getWidth()
                    + "," + (gui.getScaledHeight() - org.lwjgl.input.Mouse.getY() * gui.getScaledHeight() / Display.getHeight() - 1));
        }
        pressed = down;
        EntityPlayerSP me = Minecraft.getMinecraft().thePlayer;
        if (pin != null && me != null) {
            double turn = Frames.busy() ? 25 * Math.sin(System.nanoTime() / 1e9 * 0.9) : 0;
            // Flight over new ground while it measures: so many blocks a second to the south.
            long now = System.nanoTime();
            if (drift != 0 && Frames.busy()) pin[2] += drift * Math.min(0.1, (now - drifted) / 1e9);
            drifted = now;
            me.capabilities.isFlying = true;
            me.motionX = me.motionY = me.motionZ = 0;
            me.setPosition(pin[0], pin[1], pin[2]);
            me.prevPosX = me.lastTickPosX = me.posX;
            me.prevPosY = me.lastTickPosY = me.posY;
            me.prevPosZ = me.lastTickPosZ = me.posZ;
            me.rotationYaw = me.prevRotationYaw = (float) (pin[3] + turn);
            me.rotationPitch = me.prevRotationPitch = (float) pin[4];
        }
        Frames.frame();
    }

    /** A frame with its HUD is done. For a picture the clock stands still, so that the same scene gives the same picture. */
    private void finished() {
        if (picture == null) return;
        Minecraft game = Minecraft.getMinecraft();
        try {
            clock(game, 0);
            if (still++ < 15) return;
            if (Frames.window != null) return;
            // Not now: Lunar draws the HUD into a picture of its own, and that is the one in hand here.
            Frames.window = () -> {
                String[] names = picture.split(" ");
                try { clock(game, 1); keep(game, names[0], names.length > 1 ? names[1] : null); }
                catch (Exception error) { say("ERROR picture " + error); }
                picture = null;
            };
        } catch (Exception error) { say("ERROR picture " + error); picture = null; }
    }

    private static void clock(Minecraft game, float speed) throws Exception {
        for (Field field : Minecraft.class.getDeclaredFields()) if (field.getType().getName().equals("net.minecraft.util.Timer")) {
            field.setAccessible(true);
            Object timer = field.get(game);
            timer.getClass().getField("timerSpeed").setFloat(timer, speed);
            if (speed == 0) for (String part : new String[]{"elapsedPartialTicks", "renderPartialTicks"}) timer.getClass().getField(part).setFloat(timer, 0);
        }
    }

    private static int[] read(int width, int height) {
        IntBuffer pixels = BufferUtils.createIntBuffer(width * height);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, pixels);
        int[] all = new int[width * height];
        pixels.get(all);
        for (int i = 0; i < all.length; i++) all[i] &= 0xFFFFFF;
        return all;
    }

    private static void keep(Minecraft game, String name, String like) throws IOException {
        Framebuffer from = game.getFramebuffer();
        int width = from.framebufferWidth, height = from.framebufferHeight;
        from.bindFramebuffer(false);
        int[] now = read(width, height);
        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, 0);
        PICTURES.put(name, now);
        write(now, width, height, name);
        Set<Integer> colors = new HashSet<Integer>();
        for (int i = 0; i < now.length; i += 7) colors.add(now[i]);
        // Black pictures are equal too. That is not what is asked here.
        say((colors.size() < 300 || Integer.parseInt(seen()) < 30 ? "EMPTY " : "PICTURE ") + name + " " + width + "x" + height + " colors=" + colors.size() + " drawn=" + seen());
        if (like == null) return;
        int[] was = PICTURES.get(like);
        if (was == null) {
            File file = new File(plan.toFile().getParentFile(), like + ".png");
            if (!file.isFile()) { say("ERROR no picture " + like); return; }
            BufferedImage old = ImageIO.read(file);
            if (old.getWidth() != width || old.getHeight() != height) { say("ERROR " + like + " has another size"); return; }
            was = new int[width * height];
            for (int y = 0; y < height; y++) old.getRGB(0, height - 1 - y, width, 1, was, y * width, width);
            for (int i = 0; i < was.length; i++) was[i] &= 0xFFFFFF;
        }
        // Without the HUD, whose numbers change.
        int any = 0, clear = 0, all = 0;
        for (int y = height * 18 / 100; y < height * 88 / 100; y++) for (int x = width * 27 / 100; x < width; x++) {
            int far = far(now[y * width + x], was[y * width + x]);
            all++;
            if (far > 0) any++;
            if (far > 24) clear++;
        }
        say("COMPARED " + name + " " + like + " other=" + any + " clearly=" + clear + " of=" + all);
    }

    private static void write(int[] pixels, int width, int height, String name) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) image.setRGB(0, height - 1 - y, width, 1, pixels, y * width, width);
        ImageIO.write(image, "png", new File(plan.toFile().getParentFile(), name + ".png"));
    }

    private static int far(int a, int b) {
        int far = 0;
        for (int shift = 0; shift < 24; shift += 8) far = Math.max(far, Math.abs((a >> shift & 255) - (b >> shift & 255)));
        return far;
    }

    /** Whether the window itself has all the pixels: its last ones have to be those of the game's own picture. */
    /** Four frames in a row as the window shows them, then blur with them. NAME: both results are saved. */
    private static void blurred(Minecraft game, String name) {
        List<int[]> seen = new ArrayList<int[]>();
        Frames.window = new Runnable() {
            @Override public void run() {
                try {
                    Framebuffer screen = game.getFramebuffer();
                    seen.add(pixels(screen, screen.framebufferTextureWidth, screen.framebufferTextureHeight));
                    if (seen.size() < 4) Frames.window = this; else blur(game, seen, name);
                } catch (Exception wrong) { say("ERROR blur " + wrong); }
            }
        };
    }

    /** The same pictures through the game's motion blur and through ours, from the same beginning: both results have to be equal in every bit. */
    private static void blur(Minecraft game, List<int[]> seen, String name) throws Exception {
        Class<?> ours = Class.forName("com.atw.renderboost.frame.MotionBlur");
        Field on = ours.getField("on"), kept = ours.getDeclaredField("last");
        kept.setAccessible(true);
        net.minecraft.client.shader.ShaderGroup group = (net.minecraft.client.shader.ShaderGroup) ours.getMethod("group").invoke(null);
        if (group == null) { say("BLUR not drawn by us"); return; }
        Framebuffer screen = game.getFramebuffer(), last = (Framebuffer) kept.get(null);
        int old = GL11.glGetError();
        int wide = screen.framebufferTextureWidth, high = screen.framebufferTextureHeight;
        int[] now = seen.get(3), was = pixels(last, wide, high);
        int[][] made = new int[4][];
        for (int way = 0; way < 2; way++) {
            on.setBoolean(null, way == 1);
            fill(last, was, wide, high);
            for (int[] moved : seen) {
                fill(screen, moved, wide, high);
                GL11.glMatrixMode(GL11.GL_TEXTURE);
                GL11.glPushMatrix();
                GL11.glLoadIdentity();
                group.loadShaderGroup(1);
                GL11.glPopMatrix();
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
            }
            made[way] = pixels(screen, wide, high);
            made[way + 2] = pixels(last, wide, high);
        }
        int wrong = 0, blurred = 0;
        for (int i = 0; i < now.length; i++) { if (made[0][i] != made[1][i] || made[2][i] != made[3][i]) wrong++; if (made[0][i] != now[i]) blurred++; }
        if (name != null) { write(made[0], wide, high, name + "-three"); write(made[1], wide, high, name + "-one"); fill(screen, now, wide, high); }
        say("BLUR " + wide + "x" + high + " different=" + wrong + " blurred=" + blurred + " of " + now.length + ", frames ours " + ours.getField("frames").get(null) + ", error before " + old + ", after " + GL11.glGetError());
        screen.bindFramebuffer(true);
    }

    private static int[] pixels(Framebuffer from, int wide, int high) {
        IntBuffer all = BufferUtils.createIntBuffer(wide * high);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, from.framebufferTexture);
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, all);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        int[] out = new int[wide * high];
        all.get(out);
        return out;
    }

    private static void fill(Framebuffer to, int[] with, int wide, int high) {
        IntBuffer all = BufferUtils.createIntBuffer(with.length);
        all.put(with).flip();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, to.framebufferTexture);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, wide, high, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, all);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
    }

    private static void surface(Minecraft game) {
        Framebuffer from = game.getFramebuffer();
        int width = from.framebufferWidth, height = from.framebufferHeight;
        from.bindFramebuffer(false);
        int[] picture = read(width, height);
        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, 0);
        GL11.glReadBuffer(GL11.GL_BACK);
        int[] shown = read(width, height);
        int same = 0;
        for (int i = 0; i < shown.length; i++) if (far(picture[i], shown[i]) <= 2) same++;
        try { write(shown, width, height, "window"); } catch (IOException full) { say("ERROR " + full); }
        say(String.format(Locale.ROOT, "SURFACE %dx%d same=%.1f%%", width, height, 100.0 * same / shown.length));
    }

    private static void info(Minecraft game) {
        ScaledResolution gui = new ScaledResolution(game);
        say("INFO game=" + game.displayWidth + "x" + game.displayHeight + " window=" + Display.getWidth() + "x" + Display.getHeight() + " asked=" + Display.getDisplayMode() + " desktop=" + Display.getDesktopDisplayMode()
                + " scale=" + Display.getPixelScaleFactor() + " wanted=" + game.gameSettings.guiScale + " gui=" + gui.getScaledWidth() + "x" + gui.getScaledHeight() + " x" + gui.getScaleFactor() + " gl=" + GL11.glGetString(GL11.GL_VERSION) + " on " + GL11.glGetString(GL11.GL_RENDERER)
                + " buffers=" + OpenGlHelper.useVbo() + " chunks=" + game.gameSettings.renderDistanceChunks);
        say("EXTENSIONS " + GL11.glGetString(GL11.GL_EXTENSIONS));
    }

    /** From scripts/mac/classic_measure.m. */
    private static native int engine(int on);

    private static native void front();

    /** As if somebody pulled at the window's corner. In points. */
    private static native void size(int width, int height);
}
