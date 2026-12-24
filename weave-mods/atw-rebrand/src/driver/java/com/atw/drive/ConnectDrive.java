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
                default: say("unknown " + what);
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
