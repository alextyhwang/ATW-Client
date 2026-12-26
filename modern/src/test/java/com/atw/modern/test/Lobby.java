//#only MC >= 260200 || MC == 12111
package com.atw.modern.test;

import com.atw.modern.game.Mc;
import com.atw.modern.game.Pixels;
import com.mojang.authlib.GameProfile;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
//#if MC >= 260200
import net.minecraft.world.entity.EntityTypes;
//#else
import net.minecraft.world.entity.EntityType;
//#endif
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
//#if MC >= 260200
import net.minecraft.world.scores.TeamColor;
//#endif
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/**
 * Plays the lobby of 1.8.9 (scripts/benchmarks/lobby_scene.py wrote it down) in a world on this computer: the same players at the same places in the same tick, and the
 * camera's same way. The ground is set by the game's own server; whoever is there exists only in this client, so nothing goes over a network.
 * Steps: lobby hold on|off, lobby build FILE, lobby enter, lobby round NAME [ticks], lobby side a|b STEP, lobby mix even|odd|off, lobby frames FOLDER, lobby at SECOND, lobby show on|off, lobby outlines on|off, lobby record start|FILE.
 */
final class Lobby {
    private static final int ROUND = 400, PLAYER = -1000, STAND = -3000, FRAME = -5000, HEIGHT = 200;
    private static final String[] PARTS = {"stand", "turn", "walk", "fight", "list"};
    private static final List<List<String[]>> TICKS = new ArrayList<>();
    private static final List<String[]> FIRST = new ArrayList<>();
    private static final Map<Integer, String[]> PEOPLE = new HashMap<>();
    private static final Map<Integer, RemotePlayer> HERE = new HashMap<>();
    private static final Map<Integer, ArmorStand> STANDS = new HashMap<>();
    private static final Map<Integer, String> SIDE = new HashMap<>();
    private static final List<List<String>> MIX = List.of(new ArrayList<>(), new ArrayList<>());
    private static volatile boolean built;
    private static boolean on, mixing;
    private static int tick, turned, mixed = -1, side;
    private static long began;

    // One round's frames: where in the round, how long, whether a tick was in it, which variant.
    private static final int MOST = 200_000;
    private static final long[] AT = new long[MOST];
    private static final int[] PLACE = new int[MOST];
    private static final byte[] KIND = new byte[MOST];
    private static int count;
    private static String name;
    private static boolean ticked;
    private static Path folder;
    private static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static long[] before;

    private Lobby() {}

    private static void say(String line) { System.out.println("[ATWTEST] " + line); }

    /** False: ask again in the next tick. */
    static boolean step(String with) throws Exception {
        String[] w = with.split(" ", 2);
        switch (w[0]) {
            case "build": read(Path.of(w[1])); build(); return true;
            case "enter": if (!built) return false; enter(); return true;
            case "frames": folder = Path.of(w[1]); return true;
            case "side": MIX.get(w[1].charAt(0) - 'a').add(w[1].substring(2)); return true;
            case "mix": mixing = !w[1].equals("off"); turned = w[1].equals("even") ? 0 : 1; mixed = -1; return true;
            case "set": case "outlines": apply(with); return true;
            case "record": record(w[1]); return true;
            case "show": Bench.unseen = w[1].equals("off"); return true;
            case "round":
                if (name != null) return false;
                if (began == 0 || at() < 1 || at() > 1.5) return false;
                count = 0;
                before = used();
                if (w[1].endsWith(" ticks")) TickLooks.start();
                name = w[1].split(" ")[0];
                say("ROUND " + name);
                return true;
            case "hold": hold(w[1].equals("on")); return true;
            case "end": return name == null;
            case "at": { double t = at() - Double.parseDouble(w[1]); return t >= 0 && t < .2; }
            default: throw new IllegalArgumentException(with);
        }
    }

    /** What a variant may switch in the middle of a round: "set CLASS FIELD VALUE", or "outlines on|off" for the players behind walls. */
    private static void apply(String step) throws Exception {
        if (step.startsWith("set ")) set(step.substring(4));
        else if (step.startsWith("outlines ")) com.atw.modern.Config.get().chams = step.endsWith("on");
        else throw new IllegalArgumentException(step);
    }

    /** Java's own recorder, from inside, because the launcher passes only -D arguments on: "start", then the file. */
    private static void record(String with) throws Exception {
        boolean start = with.equals("start");
        String[] words = start ? new String[]{"name=lobby", "settings=profile"} : new String[]{"name=lobby", "filename=" + with};
        say("recorder: " + ManagementFactory.getPlatformMBeanServer().invoke(new javax.management.ObjectName("com.sun.management:type=DiagnosticCommand"), start ? "jfrStart" : "jfrStop", new Object[]{words}, new String[]{String[].class.getName()}).toString().replaceAll("\\s+", " "));
    }

    /** A switch of a mod: set CLASS FIELD VALUE. */
    private static void set(String with) throws Exception {
        String[] w = with.split(" ");
        Field field = Class.forName(w[0]).getDeclaredField(w[1]);
        field.setAccessible(true);
        Class<?> kind = field.getType();
        field.set(null, kind == boolean.class ? (Object) Boolean.valueOf(w[2]) : kind == int.class ? (Object) Integer.valueOf(w[2]) : kind == float.class ? (Object) Float.valueOf(w[2]) : kind == double.class ? (Object) Double.valueOf(w[2]) : w[2]);
    }

    private static void read(Path file) throws Exception {
        List<String[]> into = FIRST;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String[] w = line.split("\t", -1);
            if (w[0].equals("tick")) TICKS.add(into = new ArrayList<>());
            else if (w[0].equals("player")) PEOPLE.put(Integer.parseInt(w[1]), w);
            else into.add(w);
        }
        if (TICKS.size() != ROUND) throw new IllegalStateException(TICKS.size() + " ticks");
    }

    private static void build() {
        var server = Mc.mc().getSingleplayerServer();
        server.execute(() -> {
            long start = System.nanoTime();
            var source = server.createCommandSourceStack().withSuppressedOutput();
            int many = 0;
            for (String[] w : FIRST) if (w[0].equals("do")) { server.getCommands().performPrefixedCommand(source, w[1]); many++; }
            say("lobby built, " + many + " commands in " + (System.nanoTime() - start) / 1_000_000 + " ms");
            built = true;
        });
    }

    // ---- Who is there ----

    private static double d(String s) { return Double.parseDouble(s); }
    private static float f(String s) { return Float.parseFloat(s); }
    private static int i(String s) { return Integer.parseInt(s); }
    private static Component words(String s) { return Component.literal(s); }

    private static void enter() throws Exception {
        ClientLevel level = Mc.mc().level;
        for (String[] w : FIRST) switch (w[0]) {
            case "here": comes(w); break;
            case "stand": stand(level, w); break;
            case "frame": frame(level, w); break;
            case "side": SIDE.put(i(w[1]), w[2]); break;
            default: break;
        }
        Scoreboard scores = level.getScoreboard();
        Objective board = scores.addObjective("SBoard", ObjectiveCriteria.DUMMY, words("\u00a7e\u00a7lLOBBY"), ObjectiveCriteria.RenderType.INTEGER, false, null);
        for (var line : SIDE.entrySet()) {
            String key = "\u00a7" + Integer.toHexString(line.getKey()) + "\u00a7r";
            PlayerTeam team = scores.addPlayerTeam("team_" + line.getKey());
            team.setPlayerPrefix(words(line.getValue()));
            scores.addPlayerToTeam(key, team);
            scores.getOrCreatePlayerScore(ScoreHolder.forNameOnly(key), board).set(SIDE.size() - line.getKey());
        }
        scores.setDisplayObjective(DisplaySlot.SIDEBAR, board);
        say("lobby entered, " + HERE.size() + " players, " + STANDS.size() + " armor stands");
        tick = 0;
        on = true;
        began = System.nanoTime();
    }

    private static ItemStack item(String text) {
        boolean glows = text.endsWith("!");
        String[] w = (glows ? text.substring(0, text.length() - 1) : text).split("\\*");
        ItemStack made = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(w[0])));
        if (glows) made.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        if (w.length > 1) made.set(DataComponents.DYED_COLOR, new DyedItemColor(i(w[1])));
        return made;
    }

    private static void wear(LivingEntity who, String[] w, int from) {
        for (int i = from; i < w.length; i++) who.setItemSlot(EquipmentSlot.byName(w[i].substring(0, w[i].indexOf('='))), item(w[i].substring(w[i].indexOf('=') + 1)));
    }

    private static void put(Entity who, String[] w, int from) {
        who.snapTo(d(w[from]), d(w[from + 1]), d(w[from + 2]), f(w[from + 3]), w.length > from + 4 && !(who instanceof ArmorStand) ? f(w[from + 4]) : 0);
        who.setYHeadRot(f(w[from + 3]));
        who.setYBodyRot(f(w[from + 3]));
        who.setOldPosAndRot();
    }

    private static final Map<Integer, PlayerSkin> SKINS = new HashMap<>();

    private static void comes(String[] w) throws Exception {
        int number = i(w[1]);
        String[] p = PEOPLE.get(number);
        ClientLevel level = Mc.mc().level;
        GameProfile who = new GameProfile(UUID.fromString(p[3]), p[2]);
        PlayerInfo info = new PlayerInfo(who, false);
        PlayerSkin skin = SKINS.computeIfAbsent(number, Lobby::skin);
        // By its type: 1.21.11 has other names while it runs.
        Field look = java.util.Arrays.stream(PlayerInfo.class.getDeclaredFields()).filter(field -> field.getType() == java.util.function.Supplier.class).findFirst().orElseThrow();
        look.setAccessible(true);
        look.set(info, (java.util.function.Supplier<PlayerSkin>) () -> skin);
        Driver.register(Mc.mc().getConnection(), who.id(), info);
        Mc.mc().getConnection().getListedOnlinePlayers().add(info);
        PlayerTeam team = level.getScoreboard().addPlayerTeam("p" + (9 - number % 6) + p[2]);
        team.setPlayerPrefix(words(p[4]));
        team.setPlayerSuffix(words(p[5]));
        // Since 1.13 a name has its team's color and not that of the prefix.
        //#if MC >= 260200
        team.setColor(java.util.Optional.of(TeamColor.valueOf(p[6].toUpperCase(Locale.ROOT))));
        //#else
        team.setColor(net.minecraft.ChatFormatting.valueOf(p[6].toUpperCase(Locale.ROOT)));
        //#endif
        level.getScoreboard().addPlayerToTeam(p[2], team);
        RemotePlayer made = new RemotePlayer(level, who);
        made.setId(PLAYER - number);
        put(made, w, 2);
        wear(made, p, 7);
        level.addEntity(made);
        HERE.put(number, made);
    }

    private static void goes(int number) throws Exception {
        ClientLevel level = Mc.mc().level;
        RemotePlayer gone = HERE.remove(number);
        if (gone == null) return;
        level.removeEntity(gone.getId(), Entity.RemovalReason.DISCARDED);
        PlayerTeam team = level.getScoreboard().getPlayersTeam(PEOPLE.get(number)[2]);
        if (team != null) level.getScoreboard().removePlayerTeam(team);
        var link = Mc.mc().getConnection();
        link.getListedOnlinePlayers().remove(link.getPlayerInfo(gone.getUUID()));
        Driver.register(link, gone.getUUID(), null);
    }

    /** The skins of 1.8.9's test mod (com.atw.measure.Lobby), number by number. */
    private static PlayerSkin skin(int number) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Random dice = new Random(number);
        int[][] parts = {{0, 0, 32, 16, 0}, {32, 0, 32, 16, 1}, {0, 16, 16, 16, 0}, {16, 16, 24, 16, 0}, {40, 16, 24, 16, 0}, {0, 32, 64, 16, 1}, {0, 48, 16, 16, 1}, {16, 48, 32, 16, 0}, {48, 48, 16, 16, 1}};
        for (int[] part : parts) {
            int color = dice.nextInt(0x1000000);
            for (int x = part[0]; x < part[0] + part[2]; x++) for (int y = part[1]; y < part[1] + part[3]; y++) {
                int light = dice.nextInt(40) - 20, out = 0;
                for (int shift = 0; shift < 24; shift += 8) out |= Math.max(0, Math.min(255, (color >> shift & 255) + light)) << shift;
                image.setRGB(x, y, part[4] == 1 && (x / 2 + y / 3 + number) % 3 != 0 ? 0 : 0xFF000000 | out);
            }
        }
        Identifier id = (Identifier) Pixels.of("lobby" + number, image).id;
        return PlayerSkin.insecure(new ClientAsset.ResourceTexture(id, id), null, null, number % 2 == 0 ? PlayerModelType.WIDE : PlayerModelType.SLIM);
    }

    private static void stand(ClientLevel level, String[] w) {
        boolean figure = w[7].equals("1");
        //#if MC >= 260200
        ArmorStand made = new ArmorStand(EntityTypes.ARMOR_STAND, level);
        //#else
        ArmorStand made = new ArmorStand(EntityType.ARMOR_STAND, level);
        //#endif
        made.setId(STAND - i(w[1]));
        put(made, w, 2);
        made.setCustomName(words(w[6]));
        made.setCustomNameVisible(true);
        made.setNoGravity(true);
        made.setInvisible(!figure);
        made.getEntityData().set(ArmorStand.DATA_CLIENT_FLAGS, (byte) (figure ? 4 | 8 : 1 | 16));
        wear(made, w, 8);
        level.addEntity(made);
        STANDS.put(i(w[1]), made);
    }

    private static void frame(ClientLevel level, String[] w) {
        //#if MC >= 260200
        ItemFrame made = new ItemFrame(EntityTypes.ITEM_FRAME, level, new BlockPos(i(w[2]), i(w[3]), i(w[4])), Direction.NORTH);
        //#else
        ItemFrame made = new ItemFrame(EntityType.ITEM_FRAME, level, new BlockPos(i(w[2]), i(w[3]), i(w[4])), Direction.NORTH);
        //#endif
        made.setId(FRAME - i(w[1]));
        if (w[5].startsWith("map:")) {
            int number = i(w[5].substring(4));
            MapItemSavedData picture = MapItemSavedData.createForClient((byte) 0, false, level.dimension());
            for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) picture.colors[y * 128 + x] = (byte) (4 + ((x >> 3) * 5 + (y >> 3) * 3 + number * 7 + (x * y >> 7)) % 136);
            level.overrideMapData(new MapId(number), picture);
            ItemStack map = new ItemStack(net.minecraft.world.item.Items.FILLED_MAP);
            map.set(DataComponents.MAP_ID, new MapId(number));
            made.setItem(map, false);
        } else made.setItem(item(w[5]), false);
        level.addEntity(made);
    }

    // ---- What happens ----

    static void tick() {
        ticked = true;
        if (!on || held != 0 || Mc.mc().level == null) return;
        if (tick == 0) began = System.nanoTime();
        for (String[] w : TICKS.get(tick)) try { happens(w); } catch (Exception wrong) { say("ERROR " + String.join(" ", w) + ": " + wrong); on = false; return; }
        tick = (tick + 1) % ROUND;
//#if MC >= 260300
        if (part() == 3 && tick % 3 == 0) Mc.mc().player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
//#else
        if (part() == 3 && tick % 3 == 0) Mc.mc().player.swing(InteractionHand.MAIN_HAND, false);
//#endif
        if (mixing) {
            int now = (int) (at() * 2) + turned & 1;
            if (now != mixed) {
                side = mixed = now;
                for (String step : MIX.get(now)) try { apply(step); } catch (Exception wrong) { say("ERROR " + step + ": " + wrong); }
            }
        }
    }

    private static void happens(String[] w) throws Exception {
        ClientLevel level = Mc.mc().level;
        Scoreboard scores = level.getScoreboard();
        //#if MC >= 260200
        var hud = Mc.mc().gui.hud;
        //#else
        var hud = Mc.mc().gui;
        //#endif
        switch (w[0]) {
            case "move": case "place": {
                RemotePlayer who = HERE.get(i(w[1]));
                who.moveOrInterpolateTo(new Vec3(d(w[2]), d(w[3]), d(w[4])), f(w[5]), f(w[6]));
                //#if MC >= 260400
                who.lerpHeadTo(f(w[5]));
                //#else
                who.lerpHeadTo(f(w[5]), 3);
                //#endif
                break;
            }
//#if MC >= 260300
            case "swing": HERE.get(i(w[1])).swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false); break;
//#else
            case "swing": HERE.get(i(w[1])).swing(InteractionHand.MAIN_HAND, false); break;
//#endif
            case "comes": comes(w); break;
            case "goes": goes(i(w[1])); break;
            case "turn": STANDS.get(i(w[1])).moveOrInterpolateTo(f(w[2]), 0); break;
            case "rename": STANDS.get(i(w[1])).setCustomName(words(w[2])); break;
            case "title": scores.getObjective("SBoard").setDisplayName(words(w[1])); break;
            case "line": scores.getPlayerTeam("team_" + w[1]).setPlayerSuffix(words(w[2])); break;
            case "around": hud.getTabList().setHeader(words(w[1])); hud.getTabList().setFooter(words(w[2])); break;
            //#if MC >= 260200
            case "chat": hud.getChat().addServerSystemMessage(words(w[1] + w[2])); break;
            //#else
            case "chat": hud.getChat().addMessage(words(w[1] + w[2])); break;
            //#endif
            case "bar": hud.setOverlayMessage(words(w[1]), false); break;
            case "block": level.setBlock(new BlockPos(i(w[1]), i(w[2]), i(w[3])), BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(w[4])).defaultBlockState(), 19); break;
            case "ground": level.setSectionRangeDirty(i(w[1]), HEIGHT - 16 >> 4, i(w[2]), i(w[1]), HEIGHT + 32 >> 4, i(w[2])); break;
            case "sparks": {
                ParticleOptions kind = w[1].equals("dust") ? net.minecraft.core.particles.DustParticleOptions.REDSTONE : (ParticleOptions) BuiltInRegistries.PARTICLE_TYPE.getValue(Identifier.withDefaultNamespace(w[1]));
                Random dice = new Random(tick);
                for (int n = 0; n < 8; n++) level.addParticle(kind, d(w[2]) + dice.nextGaussian() * .5, d(w[3]) + dice.nextGaussian() * .6, d(w[4]) + dice.nextGaussian() * .5, dice.nextGaussian() * .02, dice.nextGaussian() * .02, dice.nextGaussian() * .02);
                break;
            }
            case "hit": {
                RemotePlayer who = HERE.get(i(w[1]));
                who.animateHurt(0);
                for (int n = 0; n < 16; n++) level.addParticle(ParticleTypes.CRIT, who.getRandomX(1), who.getRandomY(), who.getRandomZ(1), 0, .1, 0);
                break;
            }
            case "hurt": Mc.mc().player.animateHurt(0); break;
            // Pings, hearts and sounds cost a number each, and the health comes from this world's own server.
            default: break;
        }
    }

    // ---- The camera and the frames ----

    private static double at() { return ((held != 0 ? held : System.nanoTime()) - began) / 1e9; }

    /** Since when nobody and nothing moves, 0 while it does: the round's clock, everybody in it and the camera, for two pictures of the same moment. The step "pause only" stops the game's own clock. */
    private static long held;

    private static void hold(boolean on) {
        long now = System.nanoTime();
        if (!on && held != 0) began += now - held;
        held = on ? now : 0;
    }

    static String place() { return PARTS[Math.max(0, part())]; }

    private static int part() { return began == 0 ? -1 : (int) Math.min(4, at() / 4); }

    /** At the end of each frame, from Bench. The way is that of com.atw.measure.Lobby for 1.8.9. */
    static void frame() {
        LocalPlayer me = Mc.mc().player;
        if (!on || me == null) return;
        note();
        double t = at(), z = -11, yaw = 0, pitch = 4;
        int part = part();
        double inside = t - part * 4;
        if (part == 0) yaw = 12 * Math.sin(inside * Math.PI / 2);
        else if (part == 1) yaw = 90 * inside;
        else if (part == 2) { z = -11 + 5.5 * inside; yaw = 10 * Math.sin(inside * Math.PI); }
        else { z = 11; yaw = 180 + (part == 3 ? 25 * Math.sin(inside * 3) : 8 * Math.sin(inside * Math.PI / 2)); pitch = part == 3 ? 8 : 4; }
        Mc.flying(me);
        me.setDeltaMovement(0, 0, 0);
        me.setPos(.5, HEIGHT, z);
        me.setOldPosAndRot();
        Driver.turn(me, (float) yaw, (float) pitch);
        Driver.listing = part == 4;
    }

    private static void note() {
        if (name == null) { ticked = false; return; }
        long now = System.nanoTime();
        PLACE[count] = (int) (at() * 1e6);
        KIND[count] = (byte) ((ticked ? 1 : 0) | side << 1);
        AT[count++] = now;
        ticked = false;
        if (at() < 19.9 && count < MOST) return;
        int frames = count - 1;
        long[] took = new long[frames];
        StringBuilder all = new StringBuilder(frames * 20).append("# ").append(began).append('\n');
        for (int i = 0; i < frames; i++) {
            took[i] = AT[i + 1] - AT[i];
            all.append(PLACE[i + 1]).append(' ').append(took[i]).append(' ').append(KIND[i + 1] & 1).append(' ').append(KIND[i + 1] >> 1).append('\n');
        }
        try { Files.writeString(folder.resolve("steps.txt." + name + ".frames"), all); TickLooks.stop(folder.resolve("steps.txt." + name + ".ticks")); } catch (java.io.IOException | InterruptedException full) { say("ERROR " + full); }
        StringBuilder parts = new StringBuilder("PARTS ").append(name);
        for (int p = 0; p < PARTS.length; p++) {
            long sum = 0;
            int many = 0;
            for (int i = 0; i < frames; i++) if (Math.min(4, PLACE[i + 1] / 4_000_000) == p) { sum += took[i]; many++; }
            if (many > 0) parts.append(String.format(Locale.ROOT, " %s=%.0f/%.3fms", PARTS[p], many * 1e9 / sum, sum / 1e6 / many));
        }
        Arrays.sort(took);
        long[] now2 = used();
        for (int i = 0; i < now2.length; i++) now2[i] -= before[i];
        say(String.format(Locale.ROOT, "BENCH %s fps=%.1f low1=%.1f low01=%.1f longest=%.2f p50=%.3f frames=%d made=%.1fKB cpu=%.3f gc=%dx%dms compiler=%dms draws=%.0f", name, frames * 1e9 / (AT[frames] - AT[0]), low(took, 100), low(took, 1000), took[frames - 1] / 1e6, took[frames / 2] / 1e6, frames,
                now2[0] / 1024.0 / frames, now2[1] / 1e6 / frames, now2[2], now2[3], now2[4], now2[5] / (double) frames));
        say(parts.toString());
        name = null;
    }

    /** Garbage and processor time of this thread, the collector's stops and their milliseconds, the compiler's milliseconds. */
    private static long[] used() {
        long stops = 0, stood = 0;
        for (var one : ManagementFactory.getGarbageCollectorMXBeans()) if (!one.getName().contains("Cycles")) { stops += Math.max(0, one.getCollectionCount()); stood += Math.max(0, one.getCollectionTime()); }
        return new long[]{THREADS.getThreadAllocatedBytes(Thread.currentThread().threadId()), THREADS.getCurrentThreadCpuTime(), stops, stood, ManagementFactory.getCompilationMXBean().getTotalCompilationTime(), Bench.draws};
    }

    private static double low(long[] sorted, int share) {
        int worst = Math.max(1, sorted.length / share);
        long slow = 0;
        for (int i = sorted.length - worst; i < sorted.length; i++) slow += sorted[i];
        return worst * 1e9 / slow;
    }
}
