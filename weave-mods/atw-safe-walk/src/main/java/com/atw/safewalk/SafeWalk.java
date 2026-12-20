package com.atw.safewalk;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.ChatComponentText;
import net.weavemc.api.ModInitializer;
import net.weavemc.api.command.Command;
import net.weavemc.api.command.CommandBus;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.KeyboardEvent;
import org.lwjgl.input.Keyboard;

import java.util.Locale;

public final class SafeWalk implements ModInitializer {
    private static boolean enabled;

    @Override
    public void init() {
        CommandBus.register(new Command("safewalk") {
            @Override
            public void execute(String[] args) {
                String action = args.length == 1 ? "toggle" : args.length == 2 ? args[1] : "";
                Minecraft.getMinecraft().addScheduledTask(() -> apply(action));
            }
        });
        EventBus.subscribe(KeyboardEvent.class, event -> {
            if (event.getKeyCode() != Keyboard.KEY_K || !event.getKeyState() || Keyboard.isRepeatEvent()) return;
            Minecraft game = Minecraft.getMinecraft();
            if (game.currentScreen == null && game.inGameHasFocus && game.thePlayer != null) apply("toggle");
        });
    }

    static void apply(String action) {
        EntityPlayerSP player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        switch (action.toLowerCase(Locale.ROOT)) {
            case "toggle" -> enabled = !enabled;
            case "on" -> enabled = true;
            case "off" -> enabled = false;
            case "status" -> { }
            default -> {
                player.addChatMessage(new ChatComponentText("Usage: /safewalk [on|off|toggle|status]"));
                return;
            }
        }
        player.addChatMessage(new ChatComponentText("Safe Walk " + (enabled ? "\u00a7aON" : "\u00a7cOFF")));
    }

    // Called on the existing onGround path only. Keep the vanilla result for every
    // other entity, including the integrated server's copy of the player.
    public static boolean guardEdge(boolean sneaking, Object entity, double verticalMotion) {
        if (sneaking || !enabled || verticalMotion > 0 || !(entity instanceof EntityPlayerSP player)) {
            return sneaking;
        }
        return player == Minecraft.getMinecraft().thePlayer && !player.capabilities.isFlying
                && !player.isRiding() && !player.isSpectator();
    }
}
