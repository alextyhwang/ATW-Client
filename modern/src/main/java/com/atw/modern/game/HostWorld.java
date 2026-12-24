package com.atw.modern.game;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.protocol.game.ServerboundChangeDifficultyPacket;
import net.minecraft.network.protocol.game.ServerboundLockDifficultyPacket;
import net.minecraft.util.HttpUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;

/** The player's own world: letting others on the same network in, and what counts in it. Minecraft has pages for this, which differ from version to version. */
public final class HostWorld {
    private static final int LOWEST = 1024, HIGHEST = 65535;
    /** What is chosen before the world is open. After that the world itself knows. */
    private static String port = "";
    private static boolean commands, common;
    private static GameType mode;
    private static IntegratedServer last;

    private HostWorld() {}

    private static IntegratedServer server() { return Mc.mc().getSingleplayerServer(); }

    /** Whether the player is in a world of their own. */
    public static boolean owner() { return Mc.mc().level != null && Mc.mc().hasSingleplayerServer() && server() != null; }

    public static boolean open() { return owner() && server().isPublished(); }

    private static boolean allowsCommands() {
        //#if MC >= 12005
        return server().getWorldData().isAllowCommands();
        //#else
        return server().getWorldData().getAllowCommands();
        //#endif
    }

    /** Another world starts with its own choices, as Minecraft's page does. */
    private static void fresh() {
        if (server() == last) return;
        last = server();
        port = "";
        mode = last == null ? null : last.getDefaultGameType();
        //#if MC >= 260300
        commands = false;
        //#else
        commands = last != null && allowsCommands();
        //#endif
        common = true;
    }

    // ---- Letting others in

    public static List<Setting> host() {
        List<Setting> rows = new ArrayList<>();
        if (!owner()) return rows;
        fresh();
        rows.add(new Setting(Setting.Kind.TEXT, "host.port", "Port") {
            @Override public String value() { return open() ? String.valueOf(server().getPort()) : port; }

            @Override public String note() { return problem(); }

            @Override public String hint() { return "Any free port"; }

            @Override public String text() { return "Leave it empty and the game takes a free one. Others need it when the world is not in their list."; }

            @Override public boolean usable() { return !open(); }

            @Override public void write(String words) { port = words.trim(); }
        });
        //#if MC >= 260300
        rows.add(toggle("host.commands", "Others can use commands", () -> allowsCommands() ? I18n.get("options.worldOptions.guest.command_access.tooltip") : "Commands have to be on in this world.",
                HostWorld::allowsCommands, () -> open() ? server().getGuestCommandAccess() : commands && allowsCommands(), on -> {
            commands = on;
            if (open()) guests();
        }));
        rows.add(toggle("host.common", "Others get the default game mode", () -> "Everybody who joins plays in the default game mode of this world. With commands, players choose their own.",
                () -> !server().isHardcore() && !(commands && allowsCommands()), () -> server().isHardcore() || !(commands && allowsCommands()) && common, on -> {
            common = on;
            if (open()) guests();
        }));
        //#elif MC >= 260200
        rows.add(modes("host.mode", "Game mode of others", "", () -> !server().isHardcore(), () -> open() ? server().getGameTypeForOtherPlayers() : mode, next -> {
            mode = next;
            if (open()) server().setGameTypeForOtherPlayers(next);
        }));
        rows.add(toggle("host.commands", "Others can use commands", () -> "", () -> !server().isHardcore(), () -> open() ? server().commandsAllowedForOtherPlayers() : commands, on -> {
            commands = on;
            if (open()) server().setCommandsAllowedForOtherPlayers(on);
        }));
        //#else
        rows.add(modes("host.mode", "Game mode of others", "Choose it before you open the world.", () -> !open(), () -> mode, next -> mode = next));
        rows.add(toggle("host.commands", "Commands", () -> "Whether you and the others can use commands. Choose it before you open the world.", () -> !open(), () -> commands, on -> commands = on));
        //#endif
        rows.add(new Setting(Setting.Kind.BUTTON, "host.open", "Open this world") {
            @Override public String value() {
                //#if MC >= 260200
                return open() ? "Close World" : "Host World";
                //#else
                return open() ? "Open" : "Host World";
                //#endif
            }

            @Override public String note() { return open() ? "Others can join" : ""; }

            @Override public String text() {
                //#if MC >= 260200
                return "Players on the same network can join.";
                //#else
                return "Players on the same network can join. It stays open until you leave it.";
                //#endif
            }

            @Override public boolean usable() {
                //#if MC >= 260200
                return open() || problem().isEmpty();
                //#else
                return !open() && problem().isEmpty();
                //#endif
            }

            @Override public void press() { publish(); }
        });
        return rows;
    }

    /** Why the port that was typed cannot be used, or empty. */
    private static String problem() {
        if (port.isEmpty() || open()) return "";
        try {
            int number = Integer.parseInt(port);
            if (number < LOWEST || number > HIGHEST) return "From " + LOWEST + " to " + HIGHEST;
            return free(number) ? "" : "In use";
        } catch (NumberFormatException words) { return "From " + LOWEST + " to " + HIGHEST; }
    }

    private static int asked;
    private static boolean answer;
    private static long at;

    /** Asking takes a real socket, so a frame does not ask again. */
    private static boolean free(int number) {
        if (number == asked && System.nanoTime() - at < 2_000_000_000L) return answer;
        asked = number;
        at = System.nanoTime();
        //#if MC >= 11903
        return answer = HttpUtil.isPortAvailable(number);
        //#else
        try (java.net.ServerSocket socket = new java.net.ServerSocket(number)) { return answer = true; }
        catch (java.io.IOException taken) { return answer = false; }
        //#endif
    }

    //#if MC >= 260300
    private static void guests() {
        boolean may = commands && allowsCommands();
        server().setGuestCommandAccess(may);
        server().setForceGameMode(server().isHardcore() || !may && common);
    }
    //#endif

    private static void publish() {
        IntegratedServer server = server();
        //#if MC >= 260200
        if (open()) {
            server.unpublishServer();
            //#if MC >= 260300
            server.setGuestCommandAccess(false);
            server.setForceGameMode(true);
            //#endif
            tell(I18n.get("menu.multiplayerOptions.publish.stopped"));
            return;
        }
        //#endif
        int number = port.isEmpty() ? HttpUtil.getAvailablePort() : Integer.parseInt(port);
        //#if MC >= 260200
        //#if MC >= 260300
        guests();
        //#else
        server.setGameTypeForOtherPlayers(mode);
        server.setCommandsAllowedForOtherPlayers(commands);
        //#endif
        boolean done = server.publishServer(net.minecraft.server.MinecraftServer.MultiplayerScope.LAN, number);
        //#else
        boolean done = server.publishServer(mode, commands, number);
        //#endif
        tell(done ? "This world is open for your network on port " + number + "." : I18n.get("commands.publish.failed"));
    }

    private static void tell(String words) {
        Mc.say(words);
        //#if MC >= 260200 && MC < 260400
        Mc.mc().getPlayerSocialManager().getPresenceHandler().tryUpdatePresence();
        //#endif
        Mc.mc().updateTitle();
    }

    // ---- What counts in the world

    public static List<Setting> world() {
        List<Setting> rows = new ArrayList<>();
        if (!owner()) {
            //#if MC >= 260100
            if (Mc.mc().level != null) rows.add(GamePages.worldOptions());
            //#endif
            return rows;
        }
        rows.add(new Setting(Setting.Kind.CHOICE, "options.difficulty", I18n.get("options.difficulty")) {
            @Override public boolean usable() { return !Mc.mc().level.getLevelData().isHardcore() && !Mc.mc().level.getLevelData().isDifficultyLocked(); }

            @Override public String text() { return usable() ? "" : Mc.mc().level.getLevelData().isHardcore() ? "A hardcore world is always hard." : "It is locked in this world."; }

            @Override public String value() { return Mc.mc().level.getLevelData().isHardcore() ? I18n.get("options.difficulty.hardcore") : Mc.mc().level.getDifficulty().getDisplayName().getString(); }

            @Override public void step(int by) {
                Difficulty[] all = Difficulty.values();
                Mc.mc().getConnection().send(new ServerboundChangeDifficultyPacket(all[Math.floorMod(Mc.mc().level.getDifficulty().ordinal() + by, all.length)]));
            }
        });
        //#if MC >= 260300
        rows.add(modes("options.worldOptions.personal_game_mode", "Your game mode", I18n.get("options.worldOptions.personal_game_mode.tooltip"), HostWorld::modesChange,
                () -> server().getPersonalGameMode(), next -> server().setPersonalGameType(next)));
        //#endif
        //#if MC >= 260200
        rows.add(modes("options.worldOptions.game_mode", "Default game mode", "The game mode of players who join for the first time.", HostWorld::modesChange, () -> server().getWorldData().getGameType(), next -> server().setWorldGameType(next)));
        rows.add(toggle("selectWorld.allowCommands", "Commands", () -> "Allows the use of commands in this world.", () -> !server().isDemo() && (!server().isHardcore() || Mc.operator()),
                HostWorld::allowsCommands, on -> server().setWorldAllowCommands(on)));
        //#endif
        //#if MC >= 260100
        rows.add(GamePages.gameRules());
        //#endif
        rows.add(new Setting(Setting.Kind.BUTTON, "difficulty.lock", "Lock the difficulty") {
            @Override public String value() { return usable() ? "Lock" : "Locked"; }

            @Override public String text() { return "Nobody can change the difficulty of this world any more. This cannot be undone."; }

            @Override public boolean usable() { return !Mc.mc().level.getLevelData().isHardcore() && !Mc.mc().level.getLevelData().isDifficultyLocked(); }

            @Override public void press() {
                var back = Mc.screen();
                Mc.open(new net.minecraft.client.gui.screens.ConfirmScreen(yes -> {
                    if (yes) Mc.mc().getConnection().send(new ServerboundLockDifficultyPacket(true));
                    Mc.open(back);
                }, Mc.words(I18n.get("difficulty.lock.title")), Mc.words(I18n.get("difficulty.lock.question", Mc.mc().level.getDifficulty().getDisplayName().getString()))));
            }
        });
        //#if MC >= 260100
        rows.add(GamePages.worldOptions());
        //#endif
        return rows;
    }

    private static boolean modesChange() { return !server().isHardcore() && Mc.operator(); }

    // ---- The two kinds of row

    private static Setting toggle(String id, String name, Supplier<String> text, BooleanSupplier usable, BooleanSupplier now, Consumer<Boolean> set) {
        return new Setting(Setting.Kind.SWITCH, id, name) {
            @Override public String text() { return text.get(); }

            @Override public boolean usable() { return usable.getAsBoolean(); }

            @Override public boolean on() { return now.getAsBoolean(); }

            @Override public void flip() { set.accept(!on()); }
        };
    }

    private static Setting modes(String id, String name, String text, BooleanSupplier usable, Supplier<GameType> now, Consumer<GameType> set) {
        List<GameType> all = Arrays.asList(GameType.SURVIVAL, GameType.CREATIVE, GameType.ADVENTURE, GameType.SPECTATOR);
        return new Setting(Setting.Kind.CHOICE, id, name) {
            @Override public String text() { return text; }

            @Override public boolean usable() { return usable.getAsBoolean(); }

            @Override public String value() { return now.get() == null ? "" : I18n.get("gameMode." + now.get().getName()).replaceFirst(" Mode$", ""); }

            @Override public void step(int by) { set.accept(all.get(Math.floorMod(all.indexOf(now.get()) + by, all.size()))); }
        };
    }
}
