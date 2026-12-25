package com.atw.drive;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.weavemc.api.ModInitializer;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.TickEvent;

/** The steps of scripts/tests/connect for 1.8.9, from the file in -Datw.selftest. A mod of its own (Gradle: driverJar), never shipped. */
public final class ConnectDrive implements ModInitializer {
    private final Path file = Paths.get(System.getProperty("atw.selftest", "none"));
    private final Deque<String> steps = new ArrayDeque<>();
    private volatile long lastTick;
    private int wait;

    private static void say(String line) { System.out.println("[ATWTEST] " + line); }

    @Override public void init() {
        if (System.getProperty("atw.selftest") == null) return;
        EventBus.subscribe(TickEvent.Post.class, event -> tick());
        Thread watch = new Thread(this::watch, "ATW test watch");
        watch.setDaemon(true);
        watch.start();
    }

    private void tick() {
        if (lastTick == 0) say("ready");
        lastTick = System.currentTimeMillis();
        if (wait > 0) { wait--; return; }
        if (steps.isEmpty()) try {
            if (!Files.exists(file)) return;
            steps.addAll(Files.readAllLines(file));
            Files.delete(file);
        } catch (java.io.IOException busy) { return; }
        while (!steps.isEmpty() && wait == 0) {
            String[] step = steps.poll().trim().split(" ", 2);
            try { Steps.step(this, step[0], step.length > 1 ? step[1] : ""); }
            catch (Throwable error) { say("ERROR " + step[0] + ": " + error); }
        }
    }

    /** Says when the screen changes and when the game stands still. */
    private void watch() {
        String last = "";
        boolean still = false;
        while (true) try {
            Thread.sleep(20);
            if (lastTick == 0) continue;
            String name = Steps.screen();
            long now = System.currentTimeMillis(), pause = now - lastTick;
            if (!name.equals(last)) say("WATCH " + now + " " + (last = name));
            if (pause > 400 != still && (still || pause > 400)) say("WATCH " + now + ((still = !still) ? " STILL" : " MOVES"));
        } catch (Throwable next) { }
    }

    /** Stands in for the server list, which Lunar only shows with an account. */
    public static final class Before extends GuiScreen {
        @Override public void drawScreen(int x, int y, float part) {
            drawDefaultBackground();
            drawCenteredString(fontRendererObj, "Server list (test)", width / 2, 20, -1);
        }
    }

    /** Apart from the entry class: Java checks that one at the start, and would load these screens before Weave has its hooks. */
    static final class Steps {
        static void step(ConnectDrive drive, String what, String with) throws Exception {
            Minecraft mc = Minecraft.getMinecraft();
            switch (what) {
                case "wait": drive.wait = Integer.parseInt(with); break;
                case "prop": System.setProperty(with.split(" ")[0], with.split(" ")[1]); break;
                case "connect": mc.displayGuiScreen(new GuiConnecting(new Before(), mc, new ServerData("t", with, false))); break;
                case "cancel": cancel(mc.currentScreen, with.equals("esc")); break;
                case "world": mc.launchIntegratedServer(with, with, new WorldSettings(4242, WorldSettings.GameType.CREATIVE, true, false, WorldType.FLAT)); break;
                case "lan": {
                    IntegratedServer host = mc.getIntegratedServer();
                    host.setOnlineMode(false);
                    say("lan " + host.shareToLAN(WorldSettings.GameType.CREATIVE, false));
                    break;
                }
                case "quit": mc.shutdown(); break;
                case "mark": say("MARK " + with); break;
                case "screen": say("screen " + screen()); break;
                case "places": places(mc); break;
                case "close": mc.displayGuiScreen(null); break;
                case "title": mc.displayGuiScreen(new net.minecraft.client.gui.GuiMainMenu()); break;
                case "leave": mc.theWorld.sendQuittingDisconnectingPacket(); mc.loadWorld(null); mc.displayGuiScreen(new net.minecraft.client.gui.GuiMainMenu()); break;
                case "server": mc.getIntegratedServer().addScheduledTask(() -> mc.getIntegratedServer().getCommandManager().executeCommand(mc.getIntegratedServer(), with)); break;
                case "slot": say("slot " + mc.thePlayer.inventory.currentItem); break;
                case "loadpacks": mc.refreshResources(); break;
                case "scale": mc.gameSettings.guiScale = Integer.parseInt(with); break;
                case "snap": net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, with + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer()); say("snap " + with); break;
                case "state": {
                    Runtime java = Runtime.getRuntime();
                    say("state fps " + Minecraft.getDebugFPS() + " window " + mc.displayWidth + "x" + mc.displayHeight + " full " + mc.isFullScreen() + " scale " + mc.gameSettings.guiScale + " used " + (java.totalMemory() - java.freeMemory() >> 20) + " MB"
                            + (mc.thePlayer == null ? "" : " at " + Math.round(mc.thePlayer.posX) + " " + Math.round(mc.thePlayer.posY) + " " + Math.round(mc.thePlayer.posZ) + " in " + mc.thePlayer.dimension + " health " + mc.thePlayer.getHealth()));
                    break;
                }
                // call CLASS METHOD: one of our pages, such as com.atw.rebrand.skin.ModsWindow showPacks
                case "call": { Method method = Class.forName(with.split(" ")[0]).getDeclaredMethod(with.split(" ")[1]); method.setAccessible(true); method.invoke(null); break; }
                case "find": {
                    // find WORDS: types into the search of the Settings tab.
                    Field box = Class.forName("com.atw.rebrand.skin.SettingsPage").getDeclaredField("search");
                    box.setAccessible(true);
                    Method set = Class.forName("com.atw.rebrand.skin.TextBox").getDeclaredMethod("set", String.class);
                    set.setAccessible(true);
                    set.invoke(box.get(null), with);
                    break;
                }
                case "playerlist": net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindPlayerList.getKeyCode(), with.equals("on")); break;
                case "person": mc.gameSettings.thirdPersonView = Integer.parseInt(with); break;
                case "marks": Class.forName("com.atw.rebrand.skin.Theme").getMethod("marks", boolean.class).invoke(null, with.equals("on")); break;
                case "timelist": timeList(mc, Integer.parseInt(with)); break;
                case "onlunar": onLunar(with.split(" ")); break;
                default: say("unknown " + what);
            }
        }

        /** How long the player list takes to draw, without a limit of frames in the way: the middle of many. */
        private static void timeList(Minecraft mc, int times) {
            net.minecraft.client.gui.GuiPlayerTabOverlay list = mc.ingameGUI.getTabList();
            int width = new net.minecraft.client.gui.ScaledResolution(mc).getScaledWidth();
            long[] took = new long[times];
            mc.entityRenderer.setupOverlayRendering();
            org.lwjgl.opengl.GL11.glFinish();
            for (int i = 0; i < times; i++) {
                long begun = System.nanoTime();
                list.renderPlayerlist(width, mc.theWorld.getScoreboard(), null);
                if (i % 8 == 7) org.lwjgl.opengl.GL11.glFinish();
                took[i] = System.nanoTime() - begun;
            }
            long all = java.util.Arrays.stream(took).sum();
            java.util.Arrays.sort(took);
            say("list " + took[times / 2] / 1000 + " us in the middle, " + all / times / 1000 + " us each");
        }

        /** Puts players into Lunar's own table of icons, as its service would. A name must have been drawn before. */
        @SuppressWarnings("unchecked")
        private static void onLunar(String[] names) throws Exception {
            Field kept = Class.forName("com.atw.rebrand.marks.NameMarks").getDeclaredField("table"), unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
            kept.setAccessible(true);
            unsafe.setAccessible(true);
            java.util.Map<Object, Object> table = (java.util.Map<Object, Object>) kept.get(null);
            if (table == null) { say("ERROR Lunar's table is not known yet"); return; }
            Class<?> entry = Class.forName(((String) Class.forName("com.atw.rebrand.hook.LunarNames").getField("ICON_ENTRY").get(null)).replace('/', '.'), true, table.getClass().getClassLoader() == null ? Minecraft.class.getClassLoader() : table.getClass().getClassLoader());
            for (String name : names) for (net.minecraft.client.network.NetworkPlayerInfo each : Minecraft.getMinecraft().getNetHandler().getPlayerInfoMap())
                if (each.getGameProfile().getName().equals(name)) table.put(each.getGameProfile().getId(), ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(entry));
            say("onlunar " + table.size());
        }

        /** Minecraft's buttons, and what the last frame of one of our pages can be clicked on, in pixels of the window: a real click there has to do something. */
        private static void places(Minecraft mc) throws Exception {
            if (mc.currentScreen == null) return;
            int scale = new net.minecraft.client.gui.ScaledResolution(mc).getScaleFactor();
            for (Field field : GuiScreen.class.getDeclaredFields()) if (field.getType() == java.util.List.class) {
                field.setAccessible(true);
                for (Object one : (java.util.List<?>) field.get(mc.currentScreen)) if (one instanceof GuiButton) {
                    GuiButton button = (GuiButton) one;
                    say("button " + (button.xPosition + button.getButtonWidth() / 2) * scale + "," + (button.yPosition + 10) * scale + " " + button.displayString + (button.enabled && button.visible ? "" : " (off)"));
                }
            }
            Field all = Class.forName("com.atw.rebrand.skin.Page").getDeclaredField("AREAS");
            all.setAccessible(true);
            for (Object area : java.util.List.copyOf((java.util.List<?>) all.get(null))) {
                StringBuilder where = new StringBuilder("area");
                for (String side : new String[] {"left", "top", "right", "bottom"}) {
                    Field part = area.getClass().getDeclaredField(side);
                    part.setAccessible(true);
                    where.append(' ').append(Math.round(part.getFloat(area)));
                }
                say(where.toString());
            }
        }

        /** Through the screen's own input methods, as Minecraft calls them. */
        private static void cancel(GuiScreen screen, boolean esc) throws Exception {
            say("NOW " + System.currentTimeMillis());
            if (esc) { method("keyTyped", char.class, int.class).invoke(screen, (char) 27, 1); return; }
            for (Field field : GuiScreen.class.getDeclaredFields()) {
                if (field.getType() != java.util.List.class) continue;
                field.setAccessible(true);
                for (Object one : (java.util.List<?>) field.get(screen))
                    if (one instanceof GuiButton && ((GuiButton) one).id == 0) {
                        GuiButton button = (GuiButton) one;
                        method("mouseClicked", int.class, int.class, int.class).invoke(screen, button.xPosition + 5, button.yPosition + 5, 0);
                        return;
                    }
            }
            say("ERROR no Cancel button");
        }

        private static Method method(String name, Class<?>... types) throws Exception {
            Method method = GuiScreen.class.getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method;
        }

        /** Named as the newer versions name them. */
        static String screen() throws Exception {
            Minecraft mc = Minecraft.getMinecraft();
            GuiScreen on = mc.currentScreen;
            if (on == null) return mc.theWorld == null ? "nothing" : "world";
            StringBuilder words = new StringBuilder(on instanceof GuiConnecting ? "ConnectScreen" : on instanceof GuiDisconnected ? "DisconnectedScreen" : on.getClass().getSimpleName());
            if (on instanceof GuiDisconnected) for (Field field : GuiDisconnected.class.getDeclaredFields()) if (field.getType() == IChatComponent.class) {
                field.setAccessible(true);
                words.append(" \"").append(((IChatComponent) field.get(on)).getUnformattedText()).append('"');
            }
            return words.append(" @").append(Integer.toHexString(System.identityHashCode(on))).toString();
        }
    }
}
