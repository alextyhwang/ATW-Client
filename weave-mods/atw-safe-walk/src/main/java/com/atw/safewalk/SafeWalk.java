package com.atw.safewalk;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.util.ChatComponentText;
import net.weavemc.api.ModInitializer;
import net.weavemc.api.command.Command;
import net.weavemc.api.command.CommandBus;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.KeyboardEvent;
import net.weavemc.api.event.PacketEvent;
import org.lwjgl.input.Keyboard;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public final class SafeWalk implements ModInitializer {
    private static boolean enabled;
    // The receive event can run on Netty. Publish only the counter for the active interval.
    private static volatile AtomicInteger positionUpdates;

    @Override
    public void init() {
        SafeWalkSettings.load();
        EventBus.subscribe(PacketEvent.Receive.class, SafeWalk::observePosition);
        CommandBus.register(new Command("safewalk") {
            @Override
            public void execute(String[] args) {
                String action = args.length == 1 ? "toggle" : args.length == 2 ? args[1] : "";
                Minecraft.getMinecraft().addScheduledTask(() -> apply(action));
            }
        });
        EventBus.subscribe(KeyboardEvent.class, event -> {
            if (event.getKeyCode() != SafeWalkSettings.key || event.getKeyCode() == Keyboard.KEY_NONE || !event.getKeyState() || Keyboard.isRepeatEvent()) return;
            Minecraft game = Minecraft.getMinecraft();
            if (game.currentScreen == null && game.inGameHasFocus && game.thePlayer != null) apply("toggle");
        });
    }

    static void observePosition(PacketEvent.Receive event) {
        if (!(event.getPacket() instanceof S08PacketPlayerPosLook) || event.isCancelled()) return;
        AtomicInteger interval = positionUpdates;
        if (interval != null) System.out.println("[Safe Walk] Server position/look #" + interval.incrementAndGet());
    }

    static void apply(String action) {
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        switch (action.toLowerCase(Locale.ROOT)) {
            case "toggle" -> turn(!enabled);
            case "on" -> turn(true);
            case "off" -> turn(false);
            case "status" -> { }
            default -> {
                player.addChatMessage(new ChatComponentText("Usage: /safewalk [on|off|toggle|status]"));
                return;
            }
        }
        boolean status = "status".equalsIgnoreCase(action);
        if (positionUpdates == null) countAgain();
        String detail = status ? "\u00a77 | Server position/look updates: " + positionUpdates.get() : "";
        player.addChatMessage(new ChatComponentText("Safe Walk " + (enabled ? "\u00a7aON" : "\u00a7cOFF") + detail));
    }

    static boolean enabled() { return enabled; }

    /** Every explicit choice starts a new count of server corrections. */
    static void turn(boolean on) {
        enabled = on;
        countAgain();
    }

    private static void countAgain() {
        positionUpdates = new AtomicInteger();
        System.out.println("[Safe Walk] Monitoring server position/look updates, enabled=" + enabled);
    }

    /** Server position updates since the last change. */
    static int updates() {
        AtomicInteger interval = positionUpdates;
        return interval == null ? 0 : interval.get();
    }

    // Vanilla has already combined the ground, sneak and player checks here.
    public static boolean guardEdge(boolean vanillaGuard, Object entity, double verticalMotion) {
        if (vanillaGuard || !enabled || verticalMotion > 0 || !(entity instanceof EntityPlayerSP player)) {
            return vanillaGuard;
        }
        return player.onGround && player == Minecraft.getMinecraft().thePlayer && !player.capabilities.isFlying
                && !player.isRiding() && !player.isSpectator();
    }
}
