package scenes;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Reads steps from a file, one line each: builds a scene, places the camera and saves the picture. */
public final class Scenes implements ClientModInitializer {
    public static int width, height;
    /** x y z yaw pitch field-of-view, or null for the player's own view. */
    public static double[] camera;
    private static final Path FILE = Path.of(System.getProperty("scenes.steps")), OUT = Path.of(System.getProperty("scenes.shots"));
    private static final Deque<String> STEPS = new ArrayDeque<>();
    private static long until;
    private static int frames, settled;
    private static boolean busy;
    /** The film that is running: camera places, the encoder's input, and the shaders' clock in nanoseconds (0 = the real one). */
    private static List<double[]> film;
    private static java.io.OutputStream out;
    private static Process encoder;
    private static int filmed, still, stills;
    public static long clock;
    private static long clockStep, behind;

    /** The shaders' clock. It never jumps, or Complementary turns black for good: after a film it goes on from the film's end. */
    public static long time(long real) {
        return clock > 0 ? clock : real - behind;
    }


    @Override
    public void onInitializeClient() {
        say("ready");
    }

    private static void say(String line) {
        System.out.println("[SCENE] " + line);
    }

    public static void frame() {
        if (busy) return;
        if (film != null) { film(); return; }
        if (frames > 0) { frames--; return; }
        if (System.currentTimeMillis() < until) return;
        if (STEPS.isEmpty()) {
            try {
                if (!Files.exists(FILE)) return;
                STEPS.addAll(Files.readAllLines(FILE));
                Files.delete(FILE);
            } catch (Exception later) { return; }
        }
        String step = STEPS.poll();
        if (step == null || (step = step.trim()).isEmpty() || step.startsWith("#")) return;
        String[] w = step.split(" ", 2);
        try {
            step(w[0], w.length > 1 ? w[1].trim() : "");
        } catch (Throwable t) {
            say("ERROR " + step + ": " + t);
            t.printStackTrace(System.out);
        }
    }

    private static void step(String what, String with) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        String[] w = with.split(" +");
        switch (what) {
            case "say": say(with); break;
            case "wait": until = System.currentTimeMillis() + (long) (Double.parseDouble(with) * 1000); break;
            case "frames": frames = Integer.parseInt(with); break;
            case "size":
                width = Integer.parseInt(w[0]);
                height = Integer.parseInt(w[1]);
                break;
            case "new": {
                // new NAME SEED: a normal world with commands.
                var settings = new LevelSettings(w[0], GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.EASY, false, false), true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(w[0], settings, new WorldOptions(Long.parseLong(w[1]), true, false), WorldPresets::createNormalWorldDimensions, mc.gui.screen());
                break;
            }
            case "open": mc.createWorldOpenFlows().openWorld(with, () -> say("ERROR world did not open")); break;
            case "inworld": if (Files.exists(FILE)) say("ERROR not in a world, but new steps are here"); else if (mc.player == null || mc.gui.screen() != null && !mc.gui.screen().isPauseScreen()) again("inworld", 0.5); else say("in world"); break;
            case "clean": if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); mc.gui.setScreen(null); break;
            case "screen": say("screen " + mc.gui.screen()); break;
            case "press": {
                // press WORDS: the button that says so, such as the question before an old world is changed.
                for (var child : mc.gui.screen() == null ? List.<net.minecraft.client.gui.components.events.GuiEventListener>of() : mc.gui.screen().children()) {
                    if (!(child instanceof net.minecraft.client.gui.components.AbstractWidget widget)) continue;
                    say("on the screen: " + widget.getMessage().getString());
                    if (!widget.getMessage().getString().contains(with)) continue;
                    if (widget instanceof net.minecraft.client.gui.components.Checkbox || widget instanceof net.minecraft.client.gui.components.AbstractButton) {
                        ((net.minecraft.client.gui.components.AbstractButton) widget).onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0, false));
                        say("pressed " + with);
                    }
                    break;
                }
                break;
            }
            case "distance": mc.options.renderDistance().set(Integer.parseInt(with)); break;
            case "cam": {
                // cam x y z yaw pitch fov: the player comes along, so the world around the camera is loaded.
                double[] c = new double[6];
                c[5] = 70;
                for (int i = 0; i < w.length; i++) c[i] = Double.parseDouble(w[i]);
                camera = c;
                server(String.format(Locale.ROOT, "execute in %s run tp @a %.3f %.3f %.3f %.2f %.2f", mc.level.dimension().identifier(), c[0], c[1] - 1.62, c[2], c[3], c[4]));
                settled = 0;
                break;
            }
            case "place": {
                // place x y z yaw pitch roll fov: the camera alone; the player stays where they are.
                double[] c = new double[7];
                for (int i = 0; i < w.length; i++) c[i] = Double.parseDouble(w[i]);
                camera = new double[] {c[0], c[1], c[2], c[3], c[4], c[6], c[5]};
                settled = 0;
                break;
            }
            case "film": {
                // film PLACES OUT RATE STILLS ENCODER...: every line of PLACES is a picture, drawn STILLS times first so nothing lags behind.
                film = new ArrayList<>();
                for (String line : Files.readAllLines(Path.of(w[0]))) {
                    String[] n = line.trim().split(" +");
                    double[] c = new double[7];
                    for (int i = 0; i < 7; i++) c[i] = Double.parseDouble(n[i]);
                    film.add(new double[] {c[0], c[1], c[2], c[3], c[4], c[6], c[5]});
                }
                stills = Integer.parseInt(w[3]);
                clockStep = Math.round(1e9 / Double.parseDouble(w[2]));
                filmRate = Double.parseDouble(w[2]);
                SWIMMERS.clear();
                breath = 1;
                clock = time(System.nanoTime());
                List<String> command = new ArrayList<>(List.of("ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgba", "-s", width + "x" + height, "-r", w[2], "-i", "-"));
                for (int i = 4; i < w.length; i++) command.add(w[i]);
                command.add(w[1]);
                command.set(0, System.getProperty("scenes.ffmpeg", "ffmpeg"));
                encoder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.INHERIT).start();
                out = encoder.getOutputStream();
                filmed = 0;
                still = 0;
                camera = film.get(0);
                break;
            }
            case "clock":
                // clock SECONDS: until the shaders have counted that far, so what they move is at a known place.
                if (net.irisshaders.iris.uniforms.SystemTimeUniforms.TIMER.getFrameTimeCounter() < Double.parseDouble(with)) again("clock " + with, 0);
                break;
            case "alive":
                // alive on, off, or loop SECONDS LEAD: every animal is where it was put after LEAD, and there again after SECONDS more.
                round = w[0].equals("loop") ? Double.parseDouble(w[1]) : 0;
                lead = round > 0 ? Double.parseDouble(w[2]) : 0;
                alive = round > 0 || with.equals("on");
                break;
            case "free": camera = null; break;
            case "settle":
                // Until all visible land has been drawn, for a while without a break.
                if (mc.levelRenderer.hasRenderedAllSections()) settled++; else settled = 0;
                if (settled < Integer.parseInt(with)) { STEPS.addFirst("settle " + with); frames = 1; } else settled = 0;
                break;
            case "pack": {
                // pack NAME key=value ...: with these options over the pack's own defaults; "pack off" for none.
                Path dir = mc.gameDirectory.toPath();
                boolean off = with.equals("off");
                String name = with.split(" \\| ")[0].trim();
                String[] options = with.contains(" | ") ? with.split(" \\| ")[1].split(" +") : new String[0];
                Files.createDirectories(dir.resolve("config"));
                Files.writeString(dir.resolve("config/iris.properties"), "enableShaders=" + !off + "\nshaderPack=" + (off ? "" : name) + "\nmaxShadowRenderDistance=32\ndisableUpdateMessage=true\n");
                if (!off) Files.writeString(dir.resolve("shaderpacks").resolve(name + ".txt"), String.join("\n", options) + "\n");
                net.irisshaders.iris.Iris.reload();
                say("pack " + net.irisshaders.iris.Iris.getCurrentPackName() + " fallback " + net.irisshaders.iris.Iris.isFallback() + " " + net.irisshaders.iris.Iris.getStoredError().map(Object::toString).orElse(""));
                break;
            }
            case "shot": {
                Path to = OUT.resolve(with + ".png");
                Files.createDirectories(to.getParent());
                busy = true;
                Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
                    try (image) {
                        image.writeToFile(to);
                        say("shot " + with + " " + image.getWidth() + "x" + image.getHeight());
                    } catch (Exception e) {
                        say("ERROR shot " + e);
                    }
                    busy = false;
                });
                break;
            }
            case "where": say(String.format(Locale.ROOT, "where %.1f %.1f %.1f in %s", mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.level.dimension().identifier())); break;
            case "top": say("top " + with + " " + mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Integer.parseInt(w[0]), Integer.parseInt(w[1]))); break;
            case "heights": heights(mc.level, Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2]), Integer.parseInt(w[3])); break;
            case "rooms": rooms(mc.level, mc.player.blockPosition(), with); break;
            case "blocks": blocks(mc.level, mc.player.blockPosition(), w[0], Integer.parseInt(w[1])); break;
            case "wake":
                // Creakings with their eyes lit; armadillos stay as they are.
                for (var e : mc.level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.monster.creaking.Creaking creaking) creaking.setIsActive(true);
                break;
            case "find": find(mc.level, mc.player.blockPosition(), w[0], Integer.parseInt(w[1])); break;
            case "stamp": stamp(Path.of(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2]), Integer.parseInt(w[3])); break;
            case "save": save(Path.of(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2]), Integer.parseInt(w[3]), Integer.parseInt(w[4]), Integer.parseInt(w[5]), Integer.parseInt(w[6])); break;
            case "peaks": peaks(Integer.parseInt(w[0]), Integer.parseInt(w[1]), Integer.parseInt(w[2]), Integer.parseInt(w[3])); break;
            case "quit": mc.stop(); break;
            default: server(what + (with.isEmpty() ? "" : " " + with));
        }
    }

    /** The game's own clock while a film is made: water, bubbles and animals move by the film's time as well. */
    public static long millis(long real) {
        return time(real * 1_000_000L) / 1_000_000L;
    }

    private static final java.util.Map<Integer, double[]> SWIMMERS = new java.util.HashMap<>();
    private static final java.util.Random RANDOM = new java.util.Random(5);
    private static double breath;

    /** The player comes along with the camera. On land animals turn their heads. Under water they swim, and there are bubbles, specks and now and then a breath. */
    private static void live() {
        Minecraft mc = Minecraft.getInstance();
        double[] c = camera;
        double now = filmed / filmRate - lead, once = round > 0 ? 2 * Math.PI / round : 0;
        var me = mc.player;
        me.setPos(c[0], c[1] - me.getEyeHeight(), c[2]);
        me.xo = me.xOld = c[0]; me.yo = me.yOld = c[1] - me.getEyeHeight(); me.zo = me.zOld = c[2];
        me.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        for (var e : mc.level.entitiesForRendering()) {
            String kind = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
            boolean fish = kind.contains("fish"), slow = kind.contains("nautilus") || kind.contains("squid") || kind.contains("turtle");
            if (!fish && !slow) {
                // On land they stay where they are and look around, each in its own time. A flight ends with every head as the menu's round begins.
                if (e instanceof net.minecraft.world.entity.Mob m && e != me) {
                    double pace = round > 0 ? once : 2 * Math.PI / 24, at = round > 0 ? now : now - (film.size() - 1) / filmRate, mine = own(e), twice = 1 + (e.getBlockX() & 1);
                    float turn = (float) (26 * Math.sin(twice * pace * at + mine) + 8 * Math.sin(3 * pace * at + 2 * mine)), nod = (float) (7 * Math.sin(2 * pace * at + 3 * mine));
                    float stands = STANDS.computeIfAbsent(e.getUUID(), id -> m.getYRot());
                    m.setYRot(stands);
                    m.yRotO = m.yBodyRot = m.yBodyRotO = stands;
                    m.yHeadRot = m.yHeadRotO = stands + turn;
                    m.setXRot(nod);
                    m.xRotO = nod;
                }
                continue;
            }
            // Where it was put, and when the camera comes closest: then it is there.
            double[] at = SWIMMERS.computeIfAbsent(e.getId(), id -> {
                int best = 0;
                double near = 1e9;
                for (int i = 0; i < film.size(); i += 8) {
                    double[] f = film.get(i);
                    double d = (f[0] - e.getX()) * (f[0] - e.getX()) + (f[1] - e.getY()) * (f[1] - e.getY()) + (f[2] - e.getZ()) * (f[2] - e.getZ());
                    if (d < near) { near = d; best = i; }
                }
                return new double[] {e.getX(), e.getY(), e.getZ(), e.getYRot(), best / filmRate};
            });
            double t = now - at[4], yaw = Math.toRadians(at[3]), x = at[0], y = at[1], z = at[2], turn = 0, own = e.getId() * 1.7;
            if (round > 0) {
                double a = once * now + own;
                if (fish) {
                    double r = 0.55 + 0.15 * Math.cos(own);
                    x += r * (Math.cos(a) - Math.cos(own));
                    z += r * (Math.sin(a) - Math.sin(own));
                    y += 0.15 * (Math.sin(2 * once * now + own) - Math.sin(own));
                    turn = Math.toDegrees(Math.atan2(Math.sin(a), Math.cos(a)));
                } else {
                    double way = 0.16 * (Math.sin(a) - Math.sin(own));
                    x += -Math.sin(yaw) * way;
                    z += Math.cos(yaw) * way;
                    y += 0.06 * (Math.sin(2 * once * now + own) - Math.sin(own));
                }
            } else if (fish) {
                // A loose round, each with its own pace.
                double w = 0.55 + 0.1 * Math.sin(own), r = 1.5 + 0.4 * Math.cos(own);
                x += r * (Math.cos(w * t + own) - Math.cos(own));
                z += r * (Math.sin(w * t + own) - Math.sin(own));
                y += 0.25 * Math.sin(0.9 * t + own);
                turn = Math.toDegrees(Math.atan2(-(-Math.sin(w * t + own)), Math.cos(w * t + own)));
            } else {
                // Nautiluses swim backwards in small pushes.
                double way = 0.42 * t + 0.10 * Math.sin(1.9 * t + own);
                x += -Math.sin(yaw) * way;
                z += Math.cos(yaw) * way;
                y += 0.18 * Math.sin(0.8 * t + own);
            }
            e.setPos(x, y, z);
            e.xo = e.xOld = x; e.yo = e.yOld = y; e.zo = e.zOld = z;
            if (fish && e instanceof net.minecraft.world.entity.LivingEntity l) {
                l.setYRot((float) turn); l.yRotO = (float) turn; l.yBodyRot = l.yBodyRotO = l.yHeadRot = l.yHeadRotO = (float) turn;
            }
        }
        if (round > 0 || !me.isUnderWater()) return;      // the game's menu draws its own specks
        // Fine specks in the water, more than the game makes by itself.
        if (filmed % Math.max(1, (int) (filmRate / 20)) == 0) for (int i = 0; i < 14; i++) {
            double far = 1.5 + RANDOM.nextDouble() * 9, turn = Math.toRadians(c[3] + (RANDOM.nextDouble() - 0.5) * 110), up = (RANDOM.nextDouble() - 0.5) * far;
            var at = net.minecraft.core.BlockPos.containing(c[0] - Math.sin(turn) * far, c[1] + up, c[2] + Math.cos(turn) * far);
            if (mc.level.getFluidState(at).isSource()) mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.UNDERWATER, c[0] - Math.sin(turn) * far, c[1] + up, c[2] + Math.cos(turn) * far, 0, 0, 0);
        }
        if (now >= breath) {
            breath = now + 3.1 + RANDOM.nextDouble() * 1.6;
            double yaw = Math.toRadians(c[3]), side = RANDOM.nextBoolean() ? 0.55 : -0.55;
            for (int i = 0; i < 9; i++) {
                double f = 1.5 + RANDOM.nextDouble() * 0.7, s = side + (RANDOM.nextDouble() - 0.5) * 0.5;
                mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.BUBBLE, c[0] - Math.sin(yaw) * f - Math.cos(yaw) * s, c[1] - 0.95 + RANDOM.nextDouble() * 0.45,
                        c[2] + Math.cos(yaw) * f - Math.sin(yaw) * s, 0, 0.05 + RANDOM.nextDouble() * 0.08, 0);
            }
        }
    }
    private static double own(net.minecraft.world.entity.Entity e) {
        return e.getX() * 0.7 + e.getZ() * 1.3;      // where it stands: its number is another one in every session
    }

    private static double filmRate = 240;
    private static final java.util.Map<java.util.UUID, Float> STANDS = new java.util.HashMap<>();
    private static boolean alive;
    public static boolean alive() { return alive; }
    /** Seconds after which a loop begins again, or 0. */
    private static double round, lead;

    private static void film() {
        if (still++ < stills) return;
        still = 0;
        busy = true;
        Screenshot.takeScreenshot(Minecraft.getInstance().gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                int[] pixels = image.getPixelsABGR();
                java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocate(pixels.length * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                bytes.asIntBuffer().put(pixels);
                out.write(bytes.array());
                clock += clockStep;
                if (++filmed < film.size()) {
                    camera = film.get(filmed);
                    if (alive) live();
                }
                else {
                    out.close();
                    say("film " + filmed + " encoder " + encoder.waitFor());
                    film = null;
                    behind = System.nanoTime() - clock;
                    clock = 0;
                }
            } catch (Exception e) {
                say("ERROR film " + e);
                film = null;
                behind = System.nanoTime() - clock;
                clock = 0;
            }
            busy = false;
        });
    }

    private static void again(String step, double seconds) {
        STEPS.addFirst(step);
        until = System.currentTimeMillis() + (long) (seconds * 1000);
    }

    /** Anything else is a command; the server answers on the log. The next step waits for it. */
    private static void server(String line) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        busy = true;
        server.execute(() -> {
            try {
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), line);
            } finally {
                busy = false;
            }
        });
    }

    /** stamp FILE X Y Z: a built scene from build.py: palette lines, an empty line, then sizes and one byte per block (y, z, x), 0 for "leave it". */
    private static void stamp(Path file, int x0, int y0, int z0) throws Exception {
        var server = Minecraft.getInstance().getSingleplayerServer();
        List<net.minecraft.world.level.block.state.BlockState> palette = new ArrayList<>();
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new java.util.zip.GZIPInputStream(Files.newInputStream(file))));
        palette.add(null);
        for (int left = in.readInt(); left > 0; left--) palette.add(net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK, in.readUTF(), false).blockState());
        int sx = in.readInt(), sy = in.readInt(), sz = in.readInt();
        byte[] cells = in.readAllBytes();
        busy = true;
        server.execute(() -> {
            try {
                var level = server.getPlayerList().getPlayers().get(0).level();
                var at = new BlockPos.MutableBlockPos();
                int set = 0;
                for (int i = 0; i < sx * sy * sz; i++) {
                    if (cells[i] == 0) continue;
                    at.set(x0 + i % sx, y0 + i / (sx * sz), z0 + i / sx % sz);
                    level.setBlock(at, palette.get(cells[i] & 255), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                    set++;
                }
                say("stamp " + file.getFileName() + " " + set);
            } catch (Throwable t) {
                say("ERROR stamp " + t);
            } finally {
                busy = false;
            }
        });
    }

    /** save FILE X Y Z SX SY SZ: the land there, for planning a way through it: like a stamp's file, with two bytes per block. */
    private static void save(Path file, int x0, int y0, int z0, int sx, int sy, int sz) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        busy = true;
        server.execute(() -> {
            try {
                var level = server.getPlayerList().getPlayers().get(0).level();
                var ids = new java.util.LinkedHashMap<net.minecraft.world.level.block.state.BlockState, Integer>();
                var cells = java.nio.ByteBuffer.allocate(sx * sy * sz * 2);
                var at = new BlockPos.MutableBlockPos();
                for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) for (int x = 0; x < sx; x++)
                    cells.putShort((short) (int) ids.computeIfAbsent(level.getBlockState(at.set(x0 + x, y0 + y, z0 + z)), key -> ids.size()));
                try (var out = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(Files.newOutputStream(file)))) {
                    out.writeInt(ids.size());
                    for (var state : ids.keySet()) out.writeUTF(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(state));
                    for (int n : new int[] {x0, y0, z0, sx, sy, sz}) out.writeInt(n);
                    out.write(cells.array());
                }
                say("save " + file.getFileName() + " kinds " + ids.size());
            } catch (Throwable t) {
                say("ERROR save " + t);
            } finally {
                busy = false;
            }
        });
    }

    /** peaks X Z RADIUS STEP: the highest land there, from the world generator alone, without making the land. */
    private static void peaks(int x0, int z0, int radius, int step) {
        var level = Minecraft.getInstance().getSingleplayerServer().overworld();
        var generator = level.getChunkSource().getGenerator();
        var random = level.getChunkSource().randomState();
        int side = 2 * radius / step;
        List<int[]> found = java.util.stream.IntStream.range(0, side * side).parallel().mapToObj(i -> {
            int x = x0 - radius + i % side * step, z = z0 - radius + i / side * step;
            return new int[] {x, z, generator.getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random)};
        }).sorted((a, b) -> b[2] - a[2]).toList();
        List<int[]> shown = new ArrayList<>();
        for (int[] f : found) {
            if (shown.size() == 12) break;
            if (shown.stream().anyMatch(o -> Math.abs(o[0] - f[0]) + Math.abs(o[1] - f[1]) < 300)) continue;
            shown.add(f);
            say("peak " + f[0] + " " + f[1] + " height " + f[2]);
        }
    }

    /** find NAME RADIUS: the box that holds all blocks whose name contains NAME. */
    private static void find(Level level, BlockPos around, String name, int radius) {
        int[] box = {1 << 30, 1 << 30, 1 << 30, -(1 << 30), -(1 << 30), -(1 << 30)};
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(around.offset(-radius, -radius, -radius), around.offset(radius, radius, radius))) {
            if (level.isOutsideBuildHeight(p) || !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).getPath().contains(name)) continue;
            box = new int[] {Math.min(box[0], p.getX()), Math.min(box[1], p.getY()), Math.min(box[2], p.getZ()), Math.max(box[3], p.getX()), Math.max(box[4], p.getY()), Math.max(box[5], p.getZ())};
            if (n++ < 4) say("find " + name + " " + p.toShortString() + " " + level.getBlockState(p));
        }
        say("find " + name + " x" + n + " box " + java.util.Arrays.toString(box));
    }

    /** heights X Z RADIUS STEP: land height on a grid, to find peaks, shores and cliffs. */
    private static void heights(Level level, int x, int z, int radius, int step) {
        for (int dz = -radius; dz <= radius; dz += step) {
            StringBuilder row = new StringBuilder(String.format("z%6d:", z + dz));
            for (int dx = -radius; dx <= radius; dx += step) row.append(String.format("%4d", level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz)));
            say(row.toString());
        }
    }

    /** rooms RADIUS Y1 Y2 [BIOME]: the largest open places under ground with the direction that sees farthest. */
    private static void rooms(Level level, BlockPos around, String with) {
        String[] w = with.split(" +");
        int radius = Integer.parseInt(w[0]), low = Integer.parseInt(w[1]), high = Integer.parseInt(w[2]);
        record Room(double open, BlockPos at, int yaw, int far, String biome) {}
        List<Room> found = new ArrayList<>();
        for (int x = -radius; x <= radius; x += 6) for (int z = -radius; z <= radius; z += 6) for (int y = low; y <= high; y += 5) {
            BlockPos at = new BlockPos(around.getX() + x, y, around.getZ() + z);
            if (!level.hasChunkAt(at) || !level.getBlockState(at).isAir()) continue;
            if (y > level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()) - 8) continue;
            Holder<Biome> biome = level.getBiome(at);
            String name = biome.unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
            if (w.length > 3 && !name.equals(w[3])) continue;
            double sum = 0;
            int best = 0, yaw = 0;
            for (int a = 0; a < 360; a += 30) for (int p = -20; p <= 20; p += 20) {
                double dx = -Math.sin(Math.toRadians(a)) * Math.cos(Math.toRadians(p)), dz = Math.cos(Math.toRadians(a)) * Math.cos(Math.toRadians(p)), dy = -Math.sin(Math.toRadians(p));
                int d = 1;
                while (d < 80 && !level.getBlockState(BlockPos.containing(at.getX() + .5 + dx * d, at.getY() + .5 + dy * d, at.getZ() + .5 + dz * d)).isSolidRender()) d++;
                sum += d;
                if (p == 0 && d > best) { best = d; yaw = a; }
            }
            found.add(new Room(sum / 36, at, yaw, best, name));
        }
        found.sort((a, b) -> Double.compare(b.open, a.open));
        List<Room> shown = new ArrayList<>();
        for (Room r : found) {
            if (shown.size() == 10) break;
            if (shown.stream().anyMatch(s -> s.at.distSqr(r.at) < 24 * 24)) continue;
            shown.add(r);
            say(String.format(Locale.ROOT, "room %s open %.1f far %d at yaw %d %s", r.at.toShortString(), r.open, r.far, r.yaw, r.biome));
        }
        say("rooms " + found.size());
    }

    /** blocks NAME RADIUS: where blocks whose name contains NAME lie, counted in cubes of 8. */
    private static void blocks(Level level, BlockPos around, String name, int radius) {
        var count = new java.util.HashMap<BlockPos, Integer>();
        for (BlockPos p : BlockPos.betweenClosed(around.offset(-radius, -radius, -radius), around.offset(radius, radius, radius))) {
            if (level.isOutsideBuildHeight(p) || level.getBlockState(p).isAir()) continue;
            if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).getPath().contains(name)) count.merge(new BlockPos(p.getX() >> 3 << 3, p.getY() >> 3 << 3, p.getZ() >> 3 << 3), 1, Integer::sum);
        }
        count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(12).forEach(e -> say("blocks " + name + " " + e.getKey().toShortString() + " x" + e.getValue()));
        say("blocks " + name + " cubes " + count.size());
    }
}
