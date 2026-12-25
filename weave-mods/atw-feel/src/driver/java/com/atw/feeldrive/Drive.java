package com.atw.feeldrive;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.network.play.server.S0EPacketSpawnObject;
import net.minecraft.util.MathHelper;
import net.weavemc.api.ModInitializer;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.PacketEvent;
import net.weavemc.api.event.RenderWorldEvent;
import net.weavemc.api.event.TickEvent;
import org.lwjgl.opengl.Display;

/** Plays against the local test server: clicks through Windows' own messages, and writes down what was sent and shown when. */
public final class Drive implements ModInitializer {
    private final Path file = Paths.get(System.getProperty("atw.selftest", "none"));
    private final Deque<String> steps = new ArrayDeque<>();
    private int wait; private boolean said;
    static final Random random = new Random(42);
    /** What the running step does in every frame, and in every tick. */
    static volatile Runnable frame, tick, start;
    static final ConcurrentLinkedQueue<String> clicks = new ConcurrentLinkedQueue<>();
    static final ConcurrentLinkedQueue<long[]> log = new ConcurrentLinkedQueue<>();
    static final int PRESS = 0, SWING = 1, ATTACK = 2, FLASH = 3, SPAWN = 4, SHOWN = 5, AIMED = 6;
    static volatile boolean busy;

    /** driver/mac/window.m. The library belongs to the class that has its function. */
    static void load(String file) { System.load(file); }
    static native void window(int x, int y);

    static void say(String line) { System.out.println("[ATWTEST] " + line); }

    @Override public void init() {
        if (System.getProperty("atw.selftest") == null) return;
        EventBus.subscribe(TickEvent.Post.class, event -> tick());
        EventBus.subscribe(TickEvent.Pre.class, event -> { Runnable run = start; if (run != null) run.run(); });
        EventBus.subscribe(RenderWorldEvent.class, event -> { Steps.drawing(); Runnable run = frame; if (run != null) run.run(); pace(); });
        EventBus.subscribe(PacketEvent.Send.class, event -> sent(event.getPacket()));
        EventBus.subscribe(PacketEvent.Receive.class, event -> { Chunks.packet(event.getPacket()); if (event.getPacket() instanceof S0EPacketSpawnObject) log.add(new long[]{SPAWN, System.nanoTime()}); });
    }

    /** Frames as uneven as those of a slower computer: each takes a random time between the two, in ms. 0 is off. */
    static volatile double shortest, longest; private static long drawn; private static final Random uneven = new Random(7);
    private static void pace() {
        if (longest > 0) Steps.nap((drawn - System.nanoTime()) / 1e6 + shortest + uneven.nextDouble() * (longest - shortest));
        drawn = System.nanoTime();
    }

    private static void sent(Packet<?> packet) {
        if (packet instanceof net.minecraft.network.play.client.C0EPacketClickWindow && Steps.many()) clicks.add((System.nanoTime() / 1000000 % 100000) + ":" + ((net.minecraft.network.play.client.C0EPacketClickWindow) packet).getSlotId() + "/" + ((net.minecraft.network.play.client.C0EPacketClickWindow) packet).getMode());
        if (packet instanceof C0APacketAnimation) log.add(new long[]{SWING, System.nanoTime()});
        if (packet instanceof C02PacketUseEntity && ((C02PacketUseEntity) packet).getAction() == C02PacketUseEntity.Action.ATTACK) log.add(new long[]{ATTACK, System.nanoTime()});
    }

    private void tick() {
        if (!said) { said = true; say("ready"); }
        Runnable run = tick; if (run != null) run.run();
        if (busy) return;
        if (wait > 0) { wait--; return; }
        if (steps.isEmpty()) try {
            if (!Files.exists(file)) return;
            steps.addAll(Files.readAllLines(file));
            Files.delete(file);
        } catch (java.io.IOException locked) { return; }
        while (!steps.isEmpty() && wait == 0 && !busy) {
            String[] step = steps.poll().trim().split(" ", 2);
            try { Steps.step(this, step[0], step.length > 1 ? step[1] : ""); }
            catch (Throwable error) { say("ERROR " + step[0] + ": " + error); }
        }
    }

    /** Apart from the entry class: Java checks that one at the start, and would load these before Weave has its hooks. */
    static final class Steps {
        static final Minecraft mc = Minecraft.getMinecraft();
        static int reds; static long window; static DatagramSocket hand;

        static void step(Drive drive, String what, String with) throws Exception {
            String[] a = with.split(" ");
            switch (what) {
                case "wait": drive.wait = Integer.parseInt(with); break;
                case "connect": mc.displayGuiScreen(new GuiConnecting(new GuiMainMenu(), mc, new ServerData("t", with, false))); break;
                case "say": mc.thePlayer.sendChatMessage(with); break;
                case "limit": mc.gameSettings.limitFramerate = Integer.parseInt(with); mc.gameSettings.enableVsync = false; Display.setVSyncEnabled(false); break;
                case "close": mc.displayGuiScreen(null); mc.setIngameFocus(); break;
                case "state": say("state world=" + (mc.theWorld != null) + " screen=" + mc.currentScreen + " focus=" + mc.inGameHasFocus + " active=" + Display.isActive() + " fps=" + Minecraft.getDebugFPS()
                        + " rival=" + rival() + " me=" + (mc.thePlayer == null ? "" : mc.thePlayer.posX + "," + mc.thePlayer.posY + "," + mc.thePlayer.posZ) + " ping=" + com.atw.feel.Ping.ms()); break;
                case "hz": shortest = 1000 / Double.parseDouble(a[1]); longest = Double.parseDouble(a[0]) == 0 ? 0 : 1000 / Double.parseDouble(a[0]); break;
                case "control": control = with.equals("on"); if (!with.equals("on") && !with.equals("off")) { control(with); break; } hwnd(); button('C', control); break;
                case "crowd": crowd(Integer.parseInt(with)); break;
                case "go": Chunks.go(with); break;
                case "price": Chunks.price(a[0], Integer.parseInt(a[1]), java.util.Arrays.copyOfRange(a, 2, a.length)); break;
                case "view": mc.gameSettings.renderDistanceChunks = Integer.parseInt(with); break;
                case "air": Chunks.air(Integer.parseInt(with)); break;
                case "many": Chunks.many(Integer.parseInt(a[0]), with.substring(a[0].length() + 1)); break;
                case "slots": slots(); break;
                case "pages": pages(); break;
                case "rows": rows(); break;
                case "corner": hwnd(); apart(() -> { order('W', 0, 0); nap(900); say("corner pulled, game " + mc.displayWidth + "x" + mc.displayHeight + " window " + Display.getWidth() + "x" + Display.getHeight()); }); break;
                case "focus": hwnd(); button('F', true); break;
                case "turn": { int often = Integer.parseInt(with); hwnd(); apart(() -> {
                    float from = mc.thePlayer.rotationYaw; int left = skipped(); moving(-often); nap(3000); moving(0); nap(400);
                    say("turn " + often + " movements a second: " + (mc.thePlayer.rotationYaw - from) + " degrees, left out of the line " + (skipped() - left)); }); break; }
                case "move": moves = Integer.parseInt(with); break;
                case "particles": mc.gameSettings.particleSetting = Integer.parseInt(with); break;
                case "strike": strike(Integer.parseInt(a[0]), a.length > 1); break;
                case "potions": { Field of = net.minecraft.client.settings.GameSettings.class.getField("ofPotionParticles"); of.set(mc.gameSettings, Boolean.parseBoolean(with)); break; }
                case "count": count10(Integer.parseInt(with)); break;
                case "slot": mc.thePlayer.inventory.currentItem = Integer.parseInt(with); break;
                case "fight": fight(Double.parseDouble(a[0]), Double.parseDouble(a[1]), a.length > 2 ? Double.parseDouble(a[2]) : 0); break;
                case "sweep": sweep(Double.parseDouble(a[0]), Integer.parseInt(a[1])); break;
                case "place": place(Integer.parseInt(a[0]), Integer.parseInt(a[1])); break;
                case "use": use(Integer.parseInt(a[0]), Integer.parseInt(a[1])); break;
                case "displace": displace(Float.parseFloat(a[0]), Integer.parseInt(a[1])); break;
                case "mods": run(menu("ModsWindow"), "openMods", false); break;
                case "mod": {
                    for (Object mod : (List<?>) run(menu("AtwMod"), "all")) {
                        Field id = mod.getClass().getDeclaredField("id"); id.setAccessible(true);
                        if (id.get(mod).equals(with)) run(menu("AtwModPage"), "open", mod, run(menu("ModAbout"), "find", "atw", with, "1.8.9"));
                    }
                    break;
                }
                case "pic": net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, with + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer()); break;
                case "at": Drive.load(a[2]); Drive.window(Integer.parseInt(a[0]), Integer.parseInt(a[1])); break;
                case "where": say("window " + Display.getX() + "," + Display.getY() + " " + Display.getWidth() + "x" + Display.getHeight() + " game " + mc.displayWidth + "x" + mc.displayHeight); break;
                case "size": Display.setDisplayMode(new org.lwjgl.opengl.DisplayMode(Integer.parseInt(a[0]), Integer.parseInt(a[1]))); { Method resize = Minecraft.class.getDeclaredMethod("resize", int.class, int.class); resize.setAccessible(true); resize.invoke(mc, Integer.parseInt(a[0]), Integer.parseInt(a[1])); } break;
                case "fov": mc.gameSettings.fovSetting = Float.parseFloat(with); mc.gameSettings.viewBobbing = false; break;
                case "snap": snap(a[0], Integer.parseInt(a[1])); break;
                case "off": case "on": {
                    Field off = com.atw.feel.Feel.class.getDeclaredField("OFF"); off.setAccessible(true);
                    @SuppressWarnings("unchecked") java.util.Set<String> parts = (java.util.Set<String>) off.get(null);
                    for (String part : a) if (what.equals("off")) parts.add(part); else parts.remove(part);
                    say("off now: " + parts); break;
                }
                // Proof that the anticheat of the test server watches: hits without looking there, and hits after the movement of the tick.
                case "feel": say("feel " + feel()); break;
                case "mark": say("MARK " + with); break;
                case "quit": mc.shutdown(); break;
                default: say("unknown " + what);
            }
        }

        private static Class<?> menu(String name) throws Exception { return Class.forName("com.atw.rebrand.skin." + name); }
        private static Object run(Class<?> on, String name, Object... with) throws Exception {
            for (Method one : on.getDeclaredMethods()) if (one.getName().equals(name) && one.getParameterCount() == with.length && java.lang.reflect.Modifier.isStatic(one.getModifiers())) { one.setAccessible(true); return one.invoke(null, with); }
            throw new NoSuchMethodException(name);
        }

        static String feel() throws Exception {
            StringBuilder out = new StringBuilder("ping=" + com.atw.feel.Ping.show());
            for (Class<?> part : new Class<?>[]{com.atw.feel.Hits.class, com.atw.feel.Press.class, com.atw.feel.Count.class, com.atw.feel.Throws.class, com.atw.feel.Input.class})
                for (Field field : part.getFields()) out.append(' ').append(part.getSimpleName()).append('.').append(field.getName()).append('=').append(field.get(null));
            return out.toString();
        }

        static EntityOtherPlayerMP rival() {
            if (mc.theWorld == null) return null;
            for (EntityPlayer one : mc.theWorld.playerEntities) if (one instanceof EntityOtherPlayerMP && one.getName().equals("Rival")) return (EntityOtherPlayerMP) one;
            return null;
        }

        private static final boolean MAC = System.getProperty("os.name", "").startsWith("Mac");
        /** Control is held, as while sprinting. */
        static boolean control;

        static void hwnd() throws Exception {
            if (!System.getProperty("os.name", "").startsWith("Win")) {
                if (hand == null) { hand = new DatagramSocket(0, InetAddress.getLoopbackAddress()); hand.setSoTimeout(500); }
                return;
            }
            Method implementation = Display.class.getDeclaredMethod("getImplementation");
            implementation.setAccessible(true);
            Object display = implementation.invoke(null);
            Method handle = display.getClass().getDeclaredMethod("getHwnd");
            handle.setAccessible(true);
            window = (Long) handle.invoke(display);
            // A hidden desktop has a mouse without buttons: clicks arrive, but LWJGL does not remember that one is down.
            if (org.lwjgl.input.Mouse.getButtonCount() == 0) {
                set(org.lwjgl.input.Mouse.class, null, "buttons", ByteBuffer.allocateDirect(3)); set(org.lwjgl.input.Mouse.class, null, "buttonCount", 3);
                Field field = display.getClass().getDeclaredField("mouse"); field.setAccessible(true);
                Object mouse = field.get(display);
                set(mouse.getClass(), mouse, "button_states", new byte[3]); set(mouse.getClass(), mouse, "mouse_button_count", 3);
            }
            if (hand == null) { hand = new DatagramSocket(0, InetAddress.getLoopbackAddress()); hand.setSoTimeout(500); }
        }

        static void set(Class<?> type, Object on, String name, Object value) throws Exception { Field field = type.getDeclaredField(name); field.setAccessible(true); field.set(on, value); }

        /** A real message to the window, sent by tools of the test outside the game. On the Mac driver/mac/hand.c. */
        static void button(boolean left, boolean press) throws Exception { button(left ? 'L' : 'R', press); }
        static void button(char what, boolean press) throws Exception {
            // On the Mac these are clicks of the whole computer: only while the game has the mouse.
            if (MAC && press && what != 'F' && !(Display.isActive() && (org.lwjgl.input.Mouse.isGrabbed() || mc.currentScreen != null))) throw new IllegalStateException("the game does not have the mouse");
            ByteBuffer order = ByteBuffer.allocate(18).put((byte) what).put((byte) (press ? '1' : '0')).putLong(window).putInt(mc.currentScreen != null ? 0 : Display.getWidth() / 2).putInt(Display.getHeight() / 2);
            hand.send(new DatagramPacket(order.array(), 18, InetAddress.getLoopbackAddress(), 25577));
            DatagramPacket done = new DatagramPacket(new byte[8], 8);
            hand.receive(done);
            long at = ByteBuffer.wrap(done.getData()).getLong();
            if (at < 0) throw new IllegalStateException("the window did not take the click");
            if (what == 'C' || what == 'S' || what == 'F') return;
            if (press && aimed) log.add(new long[]{AIMED, at});
            if (press) log.add(new long[]{PRESS, at});
        }

        static boolean many() { return clicks.size() < 9; }
        /** The last frame had the other player under the crosshair. */
        static volatile boolean aimed;
        static boolean aimed() { return mc.objectMouseOver != null && mc.objectMouseOver.entityHit instanceof EntityOtherPlayerMP; }

        static void nap(double ms) {
            long end = System.nanoTime() + (long) (ms * 1e6);
            while (end - System.nanoTime() > 2_000_000) try { Thread.sleep(1); } catch (InterruptedException stop) { return; }
            while (System.nanoTime() < end) Thread.yield();
        }

        static float[] aim(Entity at) {
            EntityPlayerSP me = mc.thePlayer;
            double x = at.posX - me.posX, z = at.posZ - me.posZ, y = at.posY + 1.2 - me.posY - me.getEyeHeight();
            return new float[]{(float) (MathHelper.atan2(z, x) * 180 / Math.PI) - 90, (float) -(Math.atan2(y, Math.sqrt(x * x + z * z)) * 180 / Math.PI)};
        }
        static void look(float yaw, float pitch) {
            EntityPlayerSP me = mc.thePlayer;
            float turn = MathHelper.wrapAngleTo180_float(yaw - me.rotationYaw);
            me.rotationYaw += turn; me.prevRotationYaw = me.rotationYaw; me.rotationPitch = me.prevRotationPitch = pitch;
        }

        /** Runs on a thread of its own; the game goes on. */
        static void apart(Work work) throws Exception {
            hwnd();
            log.clear();
            synchronized (frames) { frames.clear(); } fullest = 0; filled = 0;
            reds = com.atw.feel.Hits.red;
            busy = true;
            Thread thread = new Thread(() -> {
                try { work.run(); } catch (Throwable error) { say("ERROR " + error); }
                frame = tick = null; busy = false;
            }, "ATW test hand");
            thread.setDaemon(true); thread.setPriority(Thread.MAX_PRIORITY); thread.start();
        }
        interface Work { void run() throws Exception; }

        static String times(List<Double> all) {
            if (all.isEmpty()) return "none";
            Collections.sort(all);
            double sum = 0; for (double one : all) sum += one;
            return String.format("n=%d mean=%.1f p10=%.1f p50=%.1f p90=%.1f", all.size(), sum / all.size(), all.get(all.size() / 10), all.get(all.size() / 2), all.get(all.size() * 9 / 10));
        }

        /** How often a second the mouse reports a movement while a fight goes on. Only on the Mac, by driver/mac/hand.c. */
        static int moves;
        private static void moving(int often) throws Exception {
            hand.send(new DatagramPacket(ByteBuffer.allocate(18).put((byte) 'M').put((byte) '1').putLong(window).putInt(often).putInt(0).array(), 18, InetAddress.getLoopbackAddress(), 25577));
            hand.receive(new DatagramPacket(new byte[8], 8));
        }

        private static void order(char what, int x, int y) throws Exception {
            hand.send(new DatagramPacket(ByteBuffer.allocate(18).put((byte) what).put((byte) '1').putLong(window).putInt(x).putInt(y).array(), 18, InetAddress.getLoopbackAddress(), 25577));
            DatagramPacket done = new DatagramPacket(new byte[8], 8); hand.receive(done);
            if (ByteBuffer.wrap(done.getData()).getLong() < 0) throw new IllegalStateException("something lies over the game there");
        }
        /** What came of a click, in ms, or 1000 if nothing did within that time. */
        private static double until(java.util.function.BooleanSupplier done, long from) {
            while (System.nanoTime() - from < 1_000_000_000L) { if (done.getAsBoolean()) return (System.nanoTime() - from) / 1e6; nap(.2); }
            return 1000;
        }
        private static long press() throws Exception {
            log.clear(); button(true, true);
            for (long[] one : log) if (one[0] == PRESS) return one[1];
            throw new IllegalStateException("no press");
        }
        private static String lost(List<Double> all) { int lost = 0; for (double one : all) if (one >= 1000) lost++; return times(all) + " never " + lost; }

        /** The inventory, with the mouse moving all the time: a stack taken and put back, moved with Shift, and spread over nine places. */
        static void slots() throws Exception {
            mc.displayGuiScreen(new net.minecraft.client.gui.inventory.GuiInventory(mc.thePlayer));
            final net.minecraft.client.gui.inventory.GuiInventory gui = (net.minecraft.client.gui.inventory.GuiInventory) mc.currentScreen;
            final java.util.function.IntFunction<net.minecraft.inventory.Slot> slot = i -> mc.thePlayer.inventoryContainer.getSlot(i);
            final int many = moves;
            apart(() -> {
                Field left = net.minecraft.client.gui.inventory.GuiContainer.class.getDeclaredField("guiLeft"), top = net.minecraft.client.gui.inventory.GuiContainer.class.getDeclaredField("guiTop"); left.setAccessible(true); top.setAccessible(true);
                clicks.clear(); nap(500);
                java.util.function.BiFunction<Character, Integer, Boolean> to = (what, i) -> { try {
                    // With a potion the game moves the inventory aside for a moment in each tick, so it is asked between two of them.
                    return mc.addScheduledTask(() -> { order(what, (left.getInt(gui) + slot.apply(i).xDisplayPosition + 8) * 10000 / gui.width, (top.getInt(gui) + slot.apply(i).yDisplayPosition + 8) * 10000 / gui.height); return true; }).get(); } catch (Exception error) { throw new IllegalStateException(error); } };
                // The wool may be anywhere: 9 to 35 are the rows, 36 to 44 the hand's.
                java.util.function.IntSupplier wool = () -> { for (int i = 9; i < 45; i++) if (slot.apply(i).getHasStack() && slot.apply(i).getStack().getItem() == net.minecraft.item.Item.getItemById(35) && slot.apply(i).getStack().stackSize == 64) return i; return -1; };
                List<Double> take = new ArrayList<>(), send = new ArrayList<>(); int right = 0, spread = 0;
                if (many > 0) moving(many);
                for (int i = 0; i < 6; i++) {
                    int at = wool.getAsInt(); if (at < 0) break;
                    to.apply('P', at); nap(120);
                    long from = press(); nap(50); button(true, false); take.add(until(() -> mc.thePlayer.inventory.getItemStack() != null, from));
                    if (take.get(take.size() - 1) >= 1000) say("  nothing taken from slot " + at + ": pointer " + org.lwjgl.input.Mouse.getX() + "," + (mc.displayHeight - 1 - org.lwjgl.input.Mouse.getY()) + ", the slot at " + (left.getInt(gui) + slot.apply(at).xDisplayPosition + 8) * mc.displayWidth / gui.width + "," + (top.getInt(gui) + slot.apply(at).yDisplayPosition + 8) * mc.displayHeight / gui.height
                            + ", screen " + (mc.currentScreen == gui) + ", in the slot " + slot.apply(at).getStack() + ", focus " + Display.isActive() + ", grabbed " + org.lwjgl.input.Mouse.isGrabbed());
                    nap(400);      // sooner it would be a double click
                    from = press(); nap(50); button(true, false); take.add(until(() -> mc.thePlayer.inventory.getItemStack() == null, from)); nap(300);
                }
                button('S', true); nap(150);
                for (int i = 0; i < 6; i++) {
                    int at = wool.getAsInt(); if (at < 0) break;
                    to.apply('P', at); nap(200);
                    long from = press(); nap(50); button(true, false); send.add(until(() -> !slot.apply(at).getHasStack(), from)); nap(250);
                }
                button('S', false); nap(300);
                for (int i = 0; i < 3; i++) {
                    if (many > 0) moving(many);
                    int at = wool.getAsInt(); if (at < 0) break;
                    to.apply('P', at); nap(150); button(true, true); nap(50); button(true, false); nap(700);
                    to.apply('P', 18); nap(150); button(true, true); nap(80); to.apply('D', 26); nap(420); button(true, false); nap(1200);
                    int good = 0; for (int k = 18; k < 27; k++) if (slot.apply(k).getHasStack() && slot.apply(k).getStack().stackSize == 7) good++;
                    right += good; spread++;
                    if (good < 9) { StringBuilder got = new StringBuilder(); for (int k = 9; k < 45; k++) got.append(slot.apply(k).getHasStack() ? slot.apply(k).getStack().stackSize : 0).append(k == 17 || k == 26 || k == 35 ? "/" : " "); say("  only " + good + ": " + got + "held " + mc.thePlayer.inventory.getItemStack()); }
                    // Back into one stack, without movements in the way: the one that is left goes down, a double click takes all of a kind.
                    moving(0); nap(300);
                    for (int k : new int[]{10, 26, 26, 11}) { to.apply('P', k); nap(k == 26 ? 30 : 400); button(true, true); nap(40); button(true, false); nap(k == 26 ? 60 : 500); }
                }
                if (many > 0) moving(0);
                for (int i = 0; i < take.size(); i++) if (take.get(i) > 150) say("  click " + i + (i % 2 == 0 ? ", take, " : ", put, ") + Math.round(take.get(i)) + " ms");
                long worst = 0; synchronized (frames) { for (int i = 1; i < frames.size(); i++) worst = Math.max(worst, frames.get(i) - frames.get(i - 1)); }
                say("  first clicks sent, ms:slot/kind " + clicks);
                say("  longest frame " + worst / 1000000 + " ms");
                say("slots, " + many + " movements a second | take or put " + lost(take));
                say("  with Shift " + lost(send));
                say("  spread over nine: " + right + " places right in " + spread + " tries");
                nap(200); mc.addScheduledTask(() -> mc.thePlayer.closeScreen());
            });
        }

        private static String settings() {
            StringBuilder all = new StringBuilder();
            for (Field one : net.minecraft.client.settings.GameSettings.class.getFields()) if (one.getType().isPrimitive() && !java.lang.reflect.Modifier.isStatic(one.getModifiers()))
                try { all.append(one.getName()).append('=').append(one.get(mc.gameSettings)).append(' '); } catch (IllegalAccessException error) { throw new IllegalStateException(error); }
            return all.toString();
        }
        private static String changed(String before, String after) {
            java.util.Set<String> now = new java.util.LinkedHashSet<>(java.util.Arrays.asList(after.split(" "))); now.removeAll(java.util.Arrays.asList(before.split(" "))); return now.toString();
        }

        private static String pointer() throws Exception {
            Field px = menu("Page").getDeclaredField("mouseX"), py = menu("Page").getDeclaredField("mouseY"); px.setAccessible(true); py.setAccessible(true);
            return "page " + px.get(null) + "," + py.get(null) + " mouse " + org.lwjgl.input.Mouse.getX() + "," + (mc.displayHeight - 1 - org.lwjgl.input.Mouse.getY()) + " down " + org.lwjgl.input.Mouse.isButtonDown(0);
        }

        /** Our Settings: the first switch and the first slider of the open group. */
        static void rows() throws Exception {
            run(menu("ModsWindow"), "openSettings", "Controls", null);
            final int many = moves;
            final Field areas = menu("Page").getDeclaredField("AREAS"), held = menu("SettingsPage").getDeclaredField("held"); areas.setAccessible(true); held.setAccessible(true);
            apart(() -> {
                nap(1200);
                final int[][] place = new int[2][]; final java.util.concurrent.CountDownLatch found = new java.util.concurrent.CountDownLatch(1);
                mc.addScheduledTask(() -> { try {
                    // By their shape, without pressing anything: a switch takes the whole row, a slider is lower and wide.
                    float row = 0;
                    for (int turn = 0; turn < 2; turn++) for (Object area : new ArrayList<Object>((List<?>) areas.get(null))) {
                        float[] edge = new float[4]; int k = 0;
                        for (String side : new String[]{"left", "top", "right", "bottom"}) { Method m = area.getClass().getDeclaredMethod(side); m.setAccessible(true); edge[k++] = (Float) m.invoke(area); }
                        float wide = edge[2] - edge[0], high = edge[3] - edge[1];
                        if (edge[0] < mc.displayWidth * .3f || high > mc.displayHeight * .15f || wide < high * 4) continue;
                        if (turn == 0) { row = Math.max(row, high); continue; }
                        int[] middle = {(int) ((edge[0] + edge[2]) / 2 * 10000 / mc.displayWidth), (int) ((edge[1] + edge[3]) / 2 * 10000 / mc.displayHeight), (int) (edge[0] * 10000 / mc.displayWidth), (int) (edge[2] * 10000 / mc.displayWidth)};
                        int kind = high > row * .9f ? 0 : high > row * .6f ? 1 : 2;
                        if (kind < 2 && place[kind] == null) place[kind] = middle;
                    }
                } catch (Exception error) { say("ERROR rows " + error); } found.countDown(); });
                found.await(); nap(300);
                List<Double> flip = new ArrayList<>(), grab = new ArrayList<>(); StringBuilder ends = new StringBuilder(); String name = "";
                if (many > 0) moving(many);
                for (int i = 0; i < 12 && place[0] != null; i++) {
                    order('P', place[0][0], place[0][1]); nap(120); String was = settings();
                    if (i == 0) say("  switch at " + java.util.Arrays.toString(place[0]) + ", " + pointer());
                    long from = press(); nap(50); button(true, false); flip.add(until(() -> !was.equals(settings()), from)); name = changed(was, settings()); nap(150);
                }
                for (int i = 0; i < 4 && place[1] != null; i++) {
                    int wide = place[1][3] - place[1][2]; String was = settings();
                    order('P', place[1][2] + wide / 4, place[1][1]); nap(150);
                    if (i == 0) say("  asked for " + (place[1][2] + wide / 4) * mc.displayWidth / 10000 + "," + place[1][1] * mc.displayHeight / 10000 + ", " + pointer());
                    long from = press(); grab.add(until(() -> { try { return held.get(null) != null; } catch (IllegalAccessException error) { return false; } }, from));
                    if (i == 0 && grab.get(0) >= 1000) {
                        say("slider " + java.util.Arrays.toString(place[1]) + " " + pointer());
                        for (Object area : new ArrayList<Object>((List<?>) areas.get(null))) if (area.toString().contains("SettingsPage")) say("  " + area.toString().replaceAll("action=.*", ""));
                    }
                    order('D', place[1][2] + wide * 3 / 4, place[1][1]); nap(450); button(true, false); nap(250); ends.append(i == 0 ? changed(was, settings()) : was.equals(settings()) ? " same" : " " + changed(was, settings()));
                }
                if (many > 0) moving(0);
                say("rows, " + many + " movements a second | switch " + name + " " + lost(flip));
                say("  slider held " + lost(grab) + " | ends at " + ends);
                nap(200); mc.addScheduledTask(() -> mc.displayGuiScreen(null));
            });
        }

        /** Our Settings: two groups in turns, and the bar of the list pulled down by hand. */
        static void pages() throws Exception {
            run(menu("ModsWindow"), "openMods", true);
            final int many = moves;
            final Class<?> settings = menu("SettingsPage"), page = menu("Page"), scroll = menu("Scroll");
            final Field areas = page.getDeclaredField("AREAS"), group = settings.getDeclaredField("group"), list = settings.getDeclaredField("SCROLL"), at = scroll.getDeclaredField("at");
            for (Field one : new Field[]{areas, group, list, at}) one.setAccessible(true);
            final Method pulled = scroll.getDeclaredMethod("dragging"); pulled.setAccessible(true);
            apart(() -> {
                nap(1500);
                final int[][] place = new int[3][]; final java.util.concurrent.CountDownLatch found = new java.util.concurrent.CountDownLatch(1);
                mc.addScheduledTask(() -> { try {
                    String before = null;
                    for (Object area : new ArrayList<Object>((List<?>) areas.get(null))) {
                        float[] edge = new float[4]; int k = 0; Method act = null;
                        for (String side : new String[]{"left", "top", "right", "bottom"}) { Method m = area.getClass().getDeclaredMethod(side); m.setAccessible(true); edge[k++] = (Float) m.invoke(area); }
                        Method action = area.getClass().getDeclaredMethod("action"); action.setAccessible(true); Object does = action.invoke(area);
                        int[] middle = {(int) ((edge[0] + edge[2]) / 2 * 10000 / mc.displayWidth), (int) ((edge[1] + edge[3]) / 2 * 10000 / mc.displayHeight), (int) (edge[1] * 10000 / mc.displayHeight), (int) (edge[3] * 10000 / mc.displayHeight)};
                        String name = does.getClass().getName(); boolean sidebar = name.contains("SettingsSide");
                        if (sidebar && middle[0] < 4000) { String was = String.valueOf(group.get(null)); act = does.getClass().getMethod("run", int.class); act.setAccessible(true); act.invoke(does, 0);
                            if (!was.equals(String.valueOf(group.get(null)))) { if (place[0] == null) place[0] = middle; else if (place[1] == null) place[1] = middle; } }
                        if (name.contains("Scroll") && middle[0] > 6000) place[2] = middle;
                    }
                } catch (Exception error) { say("ERROR pages " + error); } found.countDown(); });
                found.await();
                if (place[0] == null || place[1] == null) { say("ERROR no groups found"); return; }
                List<Double> click = new ArrayList<>(), pull = new ArrayList<>(); StringBuilder ends = new StringBuilder();
                if (many > 0) moving(many);
                for (int i = 0; i < 16; i++) {
                    order('P', place[i % 2][0], place[i % 2][1]); nap(150); Object was = group.get(null);
                    long from = press(); nap(50); button(true, false);
                    click.add(until(() -> { try { return !was.equals(group.get(null)); } catch (IllegalAccessException error) { return false; } }, from)); nap(200);
                }
                for (int i = 0; i < 4 && place[2] != null; i++) {
                    if (many > 0) moving(many);
                    int high = place[2][3] - place[2][2];
                    order('P', place[2][0], place[2][2] + high / 4); nap(150);
                    long from = press();
                    pull.add(until(() -> { try { return (Boolean) pulled.invoke(list.get(null)); } catch (ReflectiveOperationException error) { return false; } }, from));
                    order('D', place[2][0], place[2][2] + high * 3 / 4); nap(500); ends.append(' ').append(Math.round(at.getFloat(list.get(null)))); button(true, false); nap(400);
                }
                if (many > 0) moving(0);
                say("pages, " + many + " movements a second | group chosen " + lost(click));
                say("  bar of the list held " + lost(pull) + " | list at" + ends);
                nap(200); mc.addScheduledTask(() -> mc.displayGuiScreen(null));
            });
        }

        /** When each frame began to be drawn: the one before it was finished and handed to the system by then. And how full LWJGL's line is. */
        private static final List<Long> frames = new ArrayList<>();
        private static int fullest; private static long filled; private static java.nio.Buffer line, handed;
        static void drawing() {
            if (!busy) return;
            synchronized (frames) { frames.add(System.nanoTime()); }
            if (MAC) try {
                if (line == null) {
                    Method implementation = Display.class.getDeclaredMethod("getImplementation"); implementation.setAccessible(true);
                    Object display = implementation.invoke(null); Field mouse = display.getClass().getDeclaredField("mouse"); mouse.setAccessible(true);
                    Class<?> queue = mouse.get(display).getClass().getSuperclass(); Field bytes = queue.getDeclaredField("queue"); bytes.setAccessible(true); line = (java.nio.Buffer) bytes.get(mouse.get(display));
                }
                Field read = org.lwjgl.input.Mouse.class.getDeclaredField("readBuffer"); read.setAccessible(true); handed = (java.nio.Buffer) read.get(null);
                int now = line.position() / 22 + handed.remaining() / 22; fullest = Math.max(fullest, now); filled += now;
            } catch (ReflectiveOperationException error) { say("ERROR line " + error); }
        }

        /** Players only this client sees, in rows behind the other one, as heavy to draw as a lobby. */
        private static final List<EntityOtherPlayerMP> crowd = new ArrayList<>();
        static void crowd(int many) {
            for (EntityOtherPlayerMP one : crowd) mc.theWorld.removeEntityFromWorld(one.getEntityId());
            crowd.clear();
            net.minecraft.item.Item[] armor = {net.minecraft.init.Items.diamond_boots, net.minecraft.init.Items.diamond_leggings, net.minecraft.init.Items.diamond_chestplate, net.minecraft.init.Items.diamond_helmet};
            for (int i = 0; i < many; i++) {
                EntityOtherPlayerMP one = new EntityOtherPlayerMP(mc.theWorld, new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(("Crowd" + i).getBytes()), "Crowd" + i));
                one.setPositionAndRotation(mc.thePlayer.posX + (i % 10 - 4.5) * 1.6, mc.thePlayer.posY, mc.thePlayer.posZ + 9 + i / 10 * 2, 180, 0);
                if (i % 2 == 0) for (int k = 0; k < 4; k++) one.setCurrentItemOrArmor(k + 1, new ItemStack(armor[k]));
                mc.theWorld.addEntityToWorld(-5000 - i, one); crowd.add(one);
            }
        }

        /** Follows the other player with an unsteady hand and clicks. hold: how long the button is down, in ms; 0 is half of the time. */
        static void fight(double cps, double seconds, double hold) throws Exception {
            final EntityOtherPlayerMP rival = rival();
            final int[] flash = {0};
            final long start = System.nanoTime();
            frame = () -> {
                float[] to = aim(rival);
                double t = (System.nanoTime() - start) / 1e9;
                look(to[0] + (float) (13 * Math.sin(t * 5.1) + 4 * Math.sin(t * 13)), to[1] + (float) (3 * Math.sin(t * 3)));
                if (rival.hurtTime > flash[0]) log.add(new long[]{FLASH, System.nanoTime()});
                flash[0] = rival.hurtTime;
                aimed = aimed();
            };
            String before = feel();
            apart(() -> {
                nap(300);
                if (moves > 0) moving(moves);
                int before2 = skipped();
                long end = System.nanoTime() + (long) (seconds * 1e9);
                while (System.nanoTime() < end) {
                    double gap = Math.max(45, 1000 / cps + random.nextGaussian() * 120 / cps);
                    double down = hold > 0 ? hold : gap * .5; button(true, true); nap(down); button(true, false); nap(gap - down);
                }
                int out = skipped() - before2;
                if (moves > 0) moving(0);
                nap(500);
                if (moves > 0) say("moves " + moves + " a second asked for, left out of the line " + Math.round(out / seconds) + " a second");
                report("fight " + cps + (hold > 0 ? " held " + hold : "") + " limit " + mc.gameSettings.limitFramerate + " fps " + Minecraft.getDebugFPS());
                say("before " + before); say("after  " + feel());
            });
        }

        /** Not there before the update after 1.0.2. */
        private static int skipped() { try { return Class.forName("com.atw.feel.Moves").getField("skipped").getInt(null); } catch (ReflectiveOperationException older) { return 0; } }

        static void report(String name) {
            List<Long> press = new ArrayList<>(), swing = new ArrayList<>(), attack = new ArrayList<>(), flash = new ArrayList<>();
            for (long[] one : log) (one[0] == PRESS ? press : one[0] == SWING ? swing : one[0] == ATTACK ? attack : one[0] == FLASH ? flash : new ArrayList<Long>()).add(one[1]);
            List<Double> toSwing = new ArrayList<>(), toFlash = new ArrayList<>(), sinceAttack = new ArrayList<>();
            int next = 0;
            for (long at : press) { while (next < swing.size() && swing.get(next) < at) next++; if (next < swing.size() && swing.get(next) - at < 600e6) toSwing.add((swing.get(next++) - at) / 1e6); }
            // The attack behind a flash: one of this very moment if the client showed it, else the last one that can have been answered by now.
            double least = Math.max(20, com.atw.feel.Ping.ms() * .9); int early = 0;
            for (long at : flash) {
                long made = 0;
                for (long one : attack) if (one <= at && at - one < 30e6) made = one;
                if (made != 0 && early < com.atw.feel.Hits.red - reds) early++; else made = 0;
                if (made == 0) for (long one : attack) if (at - one > least * 1e6 && at - one < 400e6) made = one;
                if (made == 0) continue;
                sinceAttack.add((at - made) / 1e6);
                long pressed = 0; for (long p : press) if (p <= made) pressed = p;
                toFlash.add((at - pressed) / 1e6);
            }
            name += " | shown at once " + early;
            say(name + " | presses " + press.size() + " swings " + swing.size() + " attacks " + attack.size() + " flashes " + flash.size());
            List<Double> toAttack = new ArrayList<>(); int clicked = 0; List<Long> on = new ArrayList<>(); for (long[] one : log) if (one[0] == AIMED) on.add(one[1]);
            // Every click made on the player, and the first hit sent after it that no earlier click can claim.
            int from = 0;
            for (long at : on) {
                clicked++;
                while (from < attack.size() && attack.get(from) < at) from++;
                if (from < attack.size() && attack.get(from) - at < 600e6) toAttack.add((attack.get(from++) - at) / 1e6);
            }
            say("  clicks on the player " + clicked + ", sent as a hit " + toAttack.size() + " | press to hit sent " + times(toAttack));
            List<Long> drawn; synchronized (frames) { drawn = new ArrayList<>(frames); }
            List<Double> toPicture = new ArrayList<>(); int s = 0, f = 0;
            for (long at : press) {
                while (s < swing.size() && swing.get(s) < at) s++;
                if (s == swing.size()) break;
                if (swing.get(s) - at >= 600e6) continue;
                while (f < drawn.size() && drawn.get(f) < swing.get(s)) f++;
                if (f + 1 < drawn.size()) toPicture.add((drawn.get(f + 1) - at) / 1e6);
                s++;
            }
            double length = drawn.size() < 2 ? 1 : (drawn.get(drawn.size() - 1) - drawn.get(0)) / 1e9;
            say(String.format("  %.0f FPS | events in line: mean %.0f, most %d", drawn.size() / length, filled / (double) Math.max(1, drawn.size()), fullest));
            say("  press to finished picture of the swing " + times(toPicture));
            say("  press to swing " + times(toSwing)); say("  press to flash " + times(toFlash)); say("  attack to flash " + times(sinceAttack));
        }

        private static int sparks() {
            int found = 0;
            try {
                Field layers = net.minecraft.client.particle.EffectRenderer.class.getDeclaredField("fxLayers"); layers.setAccessible(true);
                for (Object[] some : (Object[][]) layers.get(mc.effectRenderer)) for (Object list : some) for (Object one : (Iterable<?>) list) if (one instanceof net.minecraft.client.particle.EntityCrit2FX) found++;
            } catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
            return found;
        }

        /** All particles by kind that are there in this many seconds, the most at once. */
        static void count10(int seconds) throws Exception {
            final java.util.Map<String, Integer> most = new java.util.TreeMap<>();
            Field layers = net.minecraft.client.particle.EffectRenderer.class.getDeclaredField("fxLayers"); layers.setAccessible(true);
            frame = () -> {
                java.util.Map<String, Integer> now = new java.util.TreeMap<>();
                try { for (Object[] some : (Object[][]) layers.get(mc.effectRenderer)) for (Object list : some) for (Object one : (Iterable<?>) list) now.merge(one.getClass().getSimpleName(), 1, Integer::sum); }
                catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
                now.forEach((kind, many) -> most.merge(kind, many, Math::max));
            };
            apart(() -> { nap(seconds * 1000.0); EntityOtherPlayerMP r = rival(); say("particles=" + mc.gameSettings.particleSetting + " invisible=" + r.isInvisible() + " " + Math.round(mc.thePlayer.getDistanceToEntity(r)) + " blocks away: " + most); });
        }

        /** Single hits with time between them: how many crit and sharpness particles there are and when the first is on screen. jump: falling, so that they are crits. */
        static void strike(int times, boolean jump) throws Exception {
            final EntityOtherPlayerMP rival = rival();
            final int[] seen = {0}; final long[] first = {0};
            frame = () -> {
                float[] to = aim(rival); look(to[0], to[1]); aimed = aimed();
                int now = sparks(); if (now > 0 && first[0] == 0) first[0] = System.nanoTime(); seen[0] = Math.max(seen[0], now);
            };
            if (jump) tick = () -> KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), busy);
            apart(() -> {
                List<Double> after = new ArrayList<>(), many = new ArrayList<>();
                nap(500);
                for (int i = 0; i < times; i++) {
                    if (jump) while (mc.thePlayer.onGround || mc.thePlayer.motionY > -.12) nap(1);
                    seen[0] = 0; first[0] = 0; long at = System.nanoTime();
                    button(true, true); nap(60); button(true, false); nap(340);
                    many.add((double) seen[0]); if (first[0] != 0) after.add((first[0] - at) / 1e6);
                    nap(1100);
                }
                if (jump) mc.addScheduledTask(() -> KeyBinding.setKeyBindState(mc.gameSettings.keyBindJump.getKeyCode(), false));
                say("strike particles=" + mc.gameSettings.particleSetting + (jump ? " falling" : "") + " | hits sent " + count(ATTACK) + ", blocking " + mc.thePlayer.isBlocking() + " | most particles after a hit " + times(many) + " | first on screen after " + times(after));
            });
        }

        /** The crosshair runs over the other player, the click comes while it is on them. */
        static void sweep(double speed, int times) throws Exception {
            final EntityOtherPlayerMP rival = rival();
            final long[] zero = {System.nanoTime()};
            final double[] way = {1};
            frame = () -> { float[] to = aim(rival); double off = way[0] * (speed * (System.nanoTime() - zero[0]) / 1e9); look(to[0] + (float) Math.max(-60, Math.min(60, off)), to[1]); };
            String before = feel();
            apart(() -> {
                int hit = 0;
                for (int i = 0; i < times; i++) {
                    way[0] = i % 2 == 0 ? 1 : -1;
                    zero[0] = System.nanoTime() + (long) (60 / speed * 1e9 > 4e8 ? 4e8 : 60 / speed * 1e9);
                    // Up to 10 degrees beside the middle: still on a player 2.2 blocks away, who is 21 degrees wide.
                    double off = random.nextDouble() * 20 - 10;
                    nap((zero[0] - System.nanoTime()) / 1e6 + off / speed * 1000);
                    int was = count(ATTACK);
                    button(true, true); nap(70); button(true, false);
                    if (count(ATTACK) > was) hit++;
                    nap(560);
                }
                say("sweep " + speed + " deg/s: " + hit + " of " + times + " clicks made on the player were sent as a hit");
                say("before " + before); say("after  " + feel());
            });
        }
        static int count(int what) { int n = 0; for (long[] one : log) if (one[0] == what) n++; return n; }

        /** Blocks on the ground all around, one every so many ms. Writes down every change of the number in the hand. */
        static void place(int times, int every) throws Exception {
            final int[] last = {-1}, up = {0}; final StringBuilder seen = new StringBuilder(); final int[] spot = {0};
            frame = () -> {
                look(spot[0] * 24 % 360, spot[0] / 15 % 2 == 0 ? 48 : 38);
                ItemStack stack = mc.thePlayer.inventory.getCurrentItem(); int now = stack == null ? 0 : stack.stackSize;
                if (now != last[0]) { if (last[0] >= 0 && now > last[0]) up[0]++; seen.append(now).append(' '); last[0] = now; }
            };
            String before = feel();
            apart(() -> {
                nap(200);
                for (int i = 0; i < times; i++) { spot[0] = i; nap(every * .4); button(false, true); nap(every * .2); button(false, false); nap(every * .4); }
                nap(700);
                say("place " + times + " every " + every + " ms: the number went up " + up[0] + " times: " + seen);
                say("before " + before); say("after  " + feel());
            });
        }

        /** Throws or shoots, and says when the first picture and when the server's own came. */
        static void use(int times, int hold) throws Exception {
            final float yaw = mc.thePlayer.rotationYaw;
            frame = () -> look(yaw, -12);
            String before = feel();
            apart(() -> {
                List<Double> own = new ArrayList<>(), picture = new ArrayList<>();
                for (int i = 0; i < times; i++) {
                    int thrown = com.atw.feel.Throws.thrown, spawned = count(SPAWN); long at = System.nanoTime();
                    button(false, true); if (hold > 0) { nap(hold); at = System.nanoTime(); button(false, false); }
                    boolean a = false, b = false;
                    while (System.nanoTime() - at < 700e6) {
                        if (!a && com.atw.feel.Throws.thrown > thrown) { a = true; picture.add((System.nanoTime() - at) / 1e6); }
                        if (!b && count(SPAWN) > spawned) { b = true; own.add((System.nanoTime() - at) / 1e6); }
                        nap(1);
                    }
                    if (hold == 0) button(false, false);
                    nap(500);
                }
                say("use " + times + ": picture after " + times(picture) + " | server's own after " + times(own));
                say("before " + before); say("after  " + feel());
            });
        }

        static void control(String how) throws Exception {
            final EntityOtherPlayerMP rival = rival();
            final int[] n = {0};
            frame = () -> { float[] to = aim(rival); look(to[0] + (how.equals("late") ? 0 : how.equals("look") ? 90 + n[0] % 7 : n[0] % 3), to[1]); };
            Runnable hit = () -> { mc.thePlayer.swingItem(); mc.getNetHandler().addToSendQueue(new C02PacketUseEntity(rival, C02PacketUseEntity.Action.ATTACK)); };
            // "late": after the movement packet of the tick. The others at the right moment, where Minecraft itself hits.
            if (how.equals("late")) tick = () -> { if (++n[0] % 12 == 0) hit.run(); }; else start = () -> { if (++n[0] % 12 == 0) hit.run(); };
            apart(() -> { nap(7000); start = null; say("control " + how + ": attacks " + count(ATTACK) + " from " + mc.thePlayer.getDistanceToEntity(rival) + " blocks"); });
        }

        static void keys(boolean forward, boolean back) {
            mc.addScheduledTask(() -> {
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindForward.getKeyCode(), forward); KeyBinding.setKeyBindState(mc.gameSettings.keyBindBack.getKeyCode(), back);
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindSprint.getKeyCode(), forward);
            });
        }

        /** The game's own pictures of one throw: before the server can have answered, and after. */
        static void snap(String name, int hold) throws Exception {
            final float yaw = mc.thePlayer.rotationYaw;
            frame = () -> look(yaw + 25, -8);
            apart(() -> {
                nap(300);
                button(false, true); nap(Math.max(hold, 60)); button(false, false);
                long from = System.nanoTime();
                for (int at : new int[]{40, 120, 200, 280, 360, 460}) {
                    nap(at - (System.nanoTime() - from) / 1e6);
                    mc.addScheduledTask(() -> {
                        StringBuilder all = new StringBuilder(name + at + " in the world:");
                        for (Entity one : mc.theWorld.loadedEntityList) if (!(one instanceof EntityPlayer)) all.append(String.format(" %s %.1f away%s", one.getClass().getSimpleName(), mc.thePlayer.getDistanceToEntity(one), com.atw.feel.Throws.hidden(one) ? " hidden" : ""));
                        say(all.toString());
                    });
                    mc.addScheduledTask(() -> net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, name + at + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer()));
                }
                nap(500);
                say("snap " + name + " spawned " + count(SPAWN) + " " + feel());
            });
        }

        /** Knockback displacement: sprinting, looking away for some ticks, back and a hit within one tick. */
        static void displace(float angle, int times) throws Exception {
            final EntityOtherPlayerMP rival = rival();
            final boolean[] away = {false};
            frame = () -> { float[] to = aim(rival); look(to[0] + (away[0] ? angle : 0), to[1]); };
            apart(() -> {
                for (int i = 0; i < times; i++) {
                    keys(false, true);
                    for (int t = 0; t < 60 && mc.thePlayer.getDistanceToEntity(rival) < 5.2; t++) nap(25);
                    keys(false, false); nap(450);
                    keys(true, false);
                    for (int t = 0; t < 80 && mc.thePlayer.getDistanceToEntity(rival) > 3.1; t++) nap(10);
                    away[0] = angle != 0; nap(110);
                    away[0] = false; nap(8);
                    button(true, true); nap(50); button(true, false); keys(false, false); nap(500);
                }
                say("displace " + angle + ": attacks " + count(ATTACK) + " of " + times);
            });
        }
    }
}
