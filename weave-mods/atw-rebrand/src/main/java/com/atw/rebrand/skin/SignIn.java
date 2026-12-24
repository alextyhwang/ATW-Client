package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.hook.LunarNames;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;

/**
 * Signing in from the running game. Lunar's own button asks Lunar's launcher and then says "Logging in" for good, because there is none here.
 * ATW's launcher signs in instead and writes the account into Lunar's file. Lunar then reads that file as it does at the start.
 * Newer versions do the same, see LunarAccounts.
 */
final class SignIn {
    private static volatile boolean running;

    private SignIn() {}

    static boolean running() { return running; }

    /** False without our launcher; then Lunar's own way stays. */
    static boolean possible() { return Files.isRegularFile(LauncherLink.program()); }

    static void begin() {
        if (running) return;
        running = true;
        Thread thread = new Thread(() -> {
            try {
                Path program = LauncherLink.program();
                Process asked = new ProcessBuilder(program.toString(), "--sign-in", "--from-game").directory(program.getParent().toFile())
                        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                asked.getOutputStream().close();
                if (asked.waitFor() == 0) Minecraft.getMinecraft().addScheduledTask(SignIn::take);
            } catch (IOException | InterruptedException | RuntimeException unavailable) {
                ATWRebrand.log("The sign-in window could not be opened: " + unavailable.getClass().getSimpleName());
            } finally {
                running = false;
            }
        }, "ATW sign-in");
        thread.setDaemon(true);
        thread.start();
    }

    /** On the game's thread. Afterwards the main menu shows the player's name, and both play buttons work. */
    private static void take() {
        try {
            Object client = Class.forName(LunarNames.CLIENT.replace('/', '.')).getMethod(LunarNames.CLIENT_GET).invoke(null);
            Object accounts = Lunar.call(client, LunarNames.CLIENT_ACCOUNTS);
            for (Method method : accounts.getClass().getMethods()) {
                if (method.getParameterCount() != 0 || method.getReturnType() != File.class) continue;
                File file = (File) method.invoke(accounts);
                if (file == null || !file.getName().equals("accounts.json") || !file.isFile()) continue;
                JsonObject saved = new JsonParser().parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
                accounts.getClass().getMethod("load", JsonObject.class).invoke(accounts, saved);
                if (Minecraft.getMinecraft().theWorld == null) Minecraft.getMinecraft().displayGuiScreen(null);
                return;
            }
            ATWRebrand.log("The new account is there after the next start: no list of accounts");
        } catch (ReflectiveOperationException | IOException | RuntimeException | LinkageError changed) {
            // Never the message: it could hold a part of the file.
            ATWRebrand.log("The new account is there after the next start: " + changed.getClass().getName());
        }
    }
}
