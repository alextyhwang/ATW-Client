//#only MC >= 12000
package com.atw.modern.test;

import com.atw.modern.game.Mc;
import java.util.Map;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** Says when the screen changes and when the game stands still, from a thread of its own. For scripts/tests/connect. */
final class Watch extends Thread {
    private static volatile long tick;

    private Watch() {
        super("ATW test watch");
        setDaemon(true);
    }

    static void tick() {
        if (tick == 0) new Watch().start();
        tick = System.currentTimeMillis();
    }

    private static void say(String line) {
        System.out.println("[ATWTEST] WATCH " + System.currentTimeMillis() + " " + line);
    }

    @Override
    public void run() {
        String last = "";
        boolean still = false;
        while (true) try {
            sleep(20);
            Screen on = Mc.screen();
            String name = on == null ? Mc.mc().level == null ? "nothing" : "world" : names(on) + words(on) + " @" + Integer.toHexString(System.identityHashCode(on));
            if (!name.equals(last)) say(last = name);
            long pause = System.currentTimeMillis() - tick;
            if (pause > 400 && !still) {
                still = true;
                StringBuilder where = new StringBuilder("STILL");
                for (Map.Entry<Thread, StackTraceElement[]> one : getAllStackTraces().entrySet())
                    if (one.getKey().getName().equals("Render thread")) for (StackTraceElement e : one.getValue()) if (where.length() < 900) where.append(" < ").append(e.getClassName().replaceAll(".*\\.", "")).append('.').append(e.getMethodName());
                say(where.toString());
            }
            if (pause < 200 && still) {
                still = false;
                say("MOVES");
            }
        } catch (Throwable next) { }
    }

    /** The runtime name is not Minecraft's own before 26.1. */
    private static String names(Screen on) {
        return on instanceof ConnectScreen ? "ConnectScreen" : on instanceof JoinMultiplayerScreen ? "JoinMultiplayerScreen" : on instanceof TitleScreen ? "TitleScreen"
                : on instanceof net.minecraft.client.gui.screens.DisconnectedScreen ? "DisconnectedScreen" : on.getClass().getSimpleName();
    }

    /** The reason on the Disconnected screen. */
    private static String words(Screen on) {
        StringBuilder words = new StringBuilder();
        if (on instanceof net.minecraft.client.gui.screens.DisconnectedScreen)
            for (GuiEventListener part : on.children()) if (part instanceof AbstractWidget) words.append(" \"").append(((AbstractWidget) part).getMessage().getString()).append('"');
        return words.toString();
    }

    /** Stands in for the server list, which Lunar only shows with an account. */
    static final class Before extends Screen {
        Before() { super(com.atw.modern.game.Mc.words("Server list (test)")); }
    }

    static void connect(String address) {
        ServerData server =
            //#if MC >= 12002
            new ServerData("t", address, ServerData.Type.OTHER);
            //#else
            new ServerData("t", address, false);
            //#endif
        ConnectScreen.startConnecting(new Before(), Mc.mc(), ServerAddress.parseString(address), server, false
            //#if MC >= 12005
            , null
            //#endif
        );
    }

    /** Esc or a click on Cancel, through the screen's own input methods as Minecraft calls them. */
    static void cancel(boolean esc) {
        System.out.println("[ATWTEST] NOW " + System.currentTimeMillis());
        Screen on = Mc.screen();
        if (esc) {
            int key = com.atw.modern.game.Keys.toGame(256);
            //#if MC >= 260400
            on.keyPressed(new net.minecraft.client.input.KeyEvent(key, 0, 0, false));
            //#elif MC >= 12109
            on.keyPressed(new net.minecraft.client.input.KeyEvent(key, 0, 0));
            //#else
            on.keyPressed(key, 0, 0);
            //#endif
            return;
        }
        for (GuiEventListener part : on.children()) if (part instanceof net.minecraft.client.gui.components.Button) {
            AbstractWidget w = (AbstractWidget) part;
            //#if MC >= 12109
            on.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(Mc.x(w) + 5, Mc.y(w) + 5, new net.minecraft.client.input.MouseButtonInfo(com.atw.modern.game.Keys.mouseToGame(0), 0)), false);
            //#else
            on.mouseClicked(Mc.x(w) + 5, Mc.y(w) + 5, 0);
            //#endif
            return;
        }
        System.out.println("[ATWTEST] ERROR no Cancel button");
    }

    /** Where the widgets are, in pixels of the window. */
    static void buttons() {
        double g = com.atw.modern.game.Canvas.scale();
        for (GuiEventListener part : Mc.screen().children()) if (part instanceof AbstractWidget) {
            AbstractWidget w = (AbstractWidget) part;
            System.out.println("[ATWTEST] button " + (int) ((Mc.x(w) + w.getWidth() / 2) * g) + "," + (int) ((Mc.y(w) + w.getHeight() / 2) * g) + " " + w.getMessage().getString());
        }
        System.out.println("[ATWTEST] size " + g);
        try { areas(); } catch (ReflectiveOperationException changed) { System.out.println("[ATWTEST] ERROR places " + changed); }
    }

    /** What the last frame of one of our pages can be clicked on, in pixels of the window: a real click there has to do something. */
    private static void areas() throws ReflectiveOperationException {
        var all = Class.forName("com.atw.rebrand.skin.Page").getDeclaredField("AREAS");
        all.setAccessible(true);
        for (Object area : java.util.List.copyOf((java.util.List<?>) all.get(null))) {
            StringBuilder where = new StringBuilder("[ATWTEST] area");
            for (String side : new String[] {"left", "top", "right", "bottom"}) {
                var part = area.getClass().getDeclaredField(side);
                part.setAccessible(true);
                where.append(' ').append(Math.round(part.getFloat(area)));
            }
            System.out.println(where);
        }
    }
}
