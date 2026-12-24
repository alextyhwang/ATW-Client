package com.atw.rebrand.connect;

import com.atw.rebrand.ATWRebrand;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ConnectTimeoutException;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CancellationException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerAddress;
import net.minecraft.client.network.NetHandlerLoginClient;
import net.minecraft.network.INetHandler;
import net.minecraft.network.NetworkManager;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;

/**
 * Lets the player leave "Connecting to the server" at any moment. Minecraft waits for its network thread when Cancel is
 * pressed, and that thread may be waiting for the account servers; Lunar drops the button press until the connection is up,
 * because Minecraft would otherwise join a server that was cancelled. Here a cancelled attempt is dead, so neither is needed.
 * ConnectHook puts these calls into the game.
 */
public final class Connecting {
    /** The attempt of a connecting screen and, once there is one, of its NetworkManager. */
    private static final Map<Object, Attempt> ATTEMPTS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Attempt> MINE = new ThreadLocal<>();
    private static Attempt current;
    /** The address as typed, while its SRV entry still has to be looked up. Client thread only. */
    private static String later;
    private static boolean opening;
    private static final Map<Attempt, String> TYPED = Collections.synchronizedMap(new WeakHashMap<>());

    private Connecting() {}

    /** Where the connector thread should go. */
    public static final class Target {
        public final String host;
        public final int port;
        Target(String host, int port) { this.host = host; this.port = port; }
    }

    // On the client thread, while the screen is made.

    /** Reads an address without asking a name server, which would hold up the game. The connector thread asks in {@link #begin}. */
    public static ServerAddress address(String typed) {
        later = null;
        opening = true;
        try { return ServerAddress.fromString(typed); }
        finally {
            if (later != null) later = typed;
            opening = false;
        }
    }

    /** At the start of the SRV lookup: the answer to go on with for now, or null to look it up. */
    public static String[] unasked(String host) {
        if (!opening || !Minecraft.getMinecraft().isCallingFromMinecraftThread()) return null;
        later = host;
        return new String[] {host, "25565"};
    }

    public static void started(GuiConnecting screen) {
        if (current != null) current.end();
        current = new Attempt();
        if (later != null) TYPED.put(current, later);
        later = null;
        ATTEMPTS.put(screen, current);
    }

    /** Cancel and Back lead to the server list also when the launcher or the Reconnect button began the attempt. */
    public static GuiScreen parent(GuiScreen before) {
        if (before != null && !(before instanceof GuiMainMenu) && !(before instanceof GuiConnecting) && !(before instanceof GuiDisconnected)) return before;
        return new GuiMultiplayer(before instanceof GuiMainMenu ? before : new GuiMainMenu());
    }

    // On the connector thread.

    /** Null when the attempt was given up before it began. */
    public static Target begin(GuiConnecting screen, String host, int port) {
        Attempt attempt = ATTEMPTS.get(screen);
        if (attempt == null) return new Target(host, port);
        MINE.set(attempt);
        String typed = TYPED.remove(attempt);
        if (typed != null && !attempt.over()) {
            ServerAddress found = ServerAddress.fromString(typed);
            if (!found.getIP().equals(host) || found.getPort() != port) ATWRebrand.log("Server address: " + found.getIP() + ", " + found.getPort());
            host = found.getIP();
            port = found.getPort();
        }
        attempt.progress();
        return attempt.over() ? null : new Target(host, port);
    }

    /** Waits for the connection only as long as somebody wants it. */
    public static ChannelFuture await(ChannelFuture future) {
        Attempt attempt = MINE.get();
        if (attempt == null) return future.syncUninterruptibly();
        attempt.progress();
        Channel channel = future.channel();
        attempt.opened(() -> cut(channel));
        while (!future.awaitUninterruptibly(50)) if (attempt.over()) break;
        if (attempt.over()) {
            // It may have come up in the same moment.
            cut(channel);
            throw new CancellationException("Cancelled");
        }
        future.syncUninterruptibly();
        channel.pipeline().addFirst("atw_pulse", new Pulse(attempt));
        attempt.progress();
        return future;
    }

    /**
     * Closes the socket itself first. The proper close waits its turn on the network thread, and that one may be busy for a minute
     * with the account servers; until then the server would think we are still coming.
     */
    private static void cut(Channel channel) {
        channel.unsafe().closeForcibly();
        channel.close();
    }

    /** False when the attempt was given up while the connection came up. */
    public static boolean connected(GuiConnecting screen, NetworkManager manager) {
        Attempt attempt = ATTEMPTS.get(screen);
        if (attempt == null) return true;
        ATTEMPTS.put(manager, attempt);
        return !attempt.over();
    }

    /** Shows why it failed, unless the player has left by the time the game gets to it. */
    public static boolean failed(GuiConnecting screen, GuiScreen before, Throwable error, String host, int port) {
        Attempt attempt = ATTEMPTS.get(screen);
        if (attempt == null) return false;
        if (attempt.over()) return true;
        ATWRebrand.log("Could not connect: " + error);
        IChatComponent reason = timedOut(error) ? new ChatComponentTranslation("disconnect.timeout")
                : new ChatComponentTranslation("disconnect.genericReason", error instanceof UnknownHostException ? "Unknown host" : plain(error.toString(), host, port));
        Minecraft.getMinecraft().addScheduledTask(() -> { if (attempt.end()) show(before, reason); });
        return true;
    }

    /** The system gives up on a silent address with an error of its own, only in words. */
    static boolean timedOut(Throwable error) {
        return error instanceof ConnectTimeoutException || error instanceof java.net.ConnectException && String.valueOf(error.getMessage()).contains("timed out");
    }

    /** Without the address, which would only repeat what the player typed. */
    static String plain(String text, String host, int port) {
        return text.replaceAll("\\S*/[0-9a-fA-F.:%\\[\\]]+:" + port, "").replace(host + ":" + port, "").trim();
    }

    // On the client thread, while the screen is open.

    /** True when Minecraft should skip its own check this time. */
    public static boolean tick(GuiConnecting screen, GuiScreen before, NetworkManager manager) {
        Attempt attempt = ATTEMPTS.get(screen);
        if (attempt == null) return false;
        INetHandler handler = manager == null ? null : manager.getNetHandler();
        if (handler != null && !(handler instanceof NetHandlerLoginClient)) attempt.accepted();
        if (attempt.state() == Attempt.State.TIMED_OUT) {
            attempt.end();
            show(before, new ChatComponentTranslation("disconnect.timeout"));
            return true;
        }
        // Until its handler is set, a connection that broke at once would be reported to nobody, and the screen would stay for good.
        return attempt.over() || manager != null && handler == null;
    }

    public static boolean pressed(GuiConnecting screen, GuiScreen before, GuiButton button) { return button.id == 0 && leave(screen, before); }

    public static boolean typed(GuiConnecting screen, GuiScreen before, int key) { return key == org.lwjgl.input.Keyboard.KEY_ESCAPE && leave(screen, before); }

    private static boolean leave(GuiConnecting screen, GuiScreen before) {
        Attempt attempt = ATTEMPTS.get(screen);
        if (attempt == null) return false;
        attempt.end();
        Minecraft.getMinecraft().displayGuiScreen(before);
        return true;
    }

    /** One quiet line below Minecraft's, after a while without an answer. */
    public static void draw(GuiConnecting screen) {
        Attempt attempt = ATTEMPTS.get(screen);
        if (attempt != null && attempt.state() == Attempt.State.SLOW)
            screen.drawCenteredString(Minecraft.getMinecraft().fontRendererObj, "The server has not answered yet.", screen.width / 2, screen.height / 2 - 34, 0xA0A0A0);
    }

    /** A world arrives. False when nobody wants it any more. */
    public static boolean joined(NetworkManager manager) {
        Attempt attempt = ATTEMPTS.remove(manager);
        return attempt == null || attempt.joined();
    }

    private static void show(GuiScreen before, IChatComponent reason) {
        Minecraft.getMinecraft().displayGuiScreen(new GuiDisconnected(before, "connect.failed", reason));
    }
}
