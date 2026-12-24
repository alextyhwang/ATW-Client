package com.atw.rebrand.look;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The skins every package brings: Steve and Alex from Minecraft's own file, then those that
 * scripts/versions/skins.py put into branding/skins. A package without that folder has the first two.
 */
final class IncludedSkins {
    private static final String INSIDE = "assets/minecraft/textures/entity/";
    private final Path jar, folder;
    private SkinImage steve, alex;
    private List<Look.Choice> known;

    IncludedSkins(Path root) {
        jar = root.resolve("runtime/weave/vanilla-1.8.9.jar");
        folder = root.resolve("branding/skins");
    }

    synchronized List<Look.Choice> all() {
        if (known != null) return known;
        List<Look.Choice> found = new ArrayList<>();
        if (own(false) != null) found.add(new Look.Choice("Steve", steve));
        if (own(true) != null) found.add(new Look.Choice("Alex", alex));
        boolean complete = found.size() == 2;
        try {
            for (JsonElement each : new JsonParser().parse(new String(Files.readAllBytes(folder.resolve("skins.json")), StandardCharsets.UTF_8)).getAsJsonArray()) {
                JsonObject about = each.getAsJsonObject();
                String texture = about.get("texture").getAsString();
                if (!texture.matches("[0-9a-f]{1,64}")) continue;
                try {
                    found.add(new Look.Choice(about.get("name").getAsString(), SkinImage.read(Files.readAllBytes(folder.resolve(texture + ".png"))).withArms(about.get("slim").getAsBoolean())));
                } catch (IOException missing) { /* The others are still there. */ }
            }
        } catch (IOException | RuntimeException none) { /* A package from before. */ }
        List<Look.Choice> list = List.copyOf(found);
        // The small download gets Minecraft's file later.
        if (complete) known = list;
        return list;
    }

    /** Steve, or Alex with slim arms. Null while no file of the game is here. */
    synchronized SkinImage own(boolean slim) {
        SkinImage here = slim ? alex : steve;
        if (here != null) return here;
        here = read(slim);
        if (slim) alex = here;
        else steve = here;
        return here;
    }

    private SkinImage read(boolean slim) {
        String name = slim ? "alex.png" : "steve.png";
        if (Files.isRegularFile(jar)) try (ZipFile game = new ZipFile(jar.toFile())) {
            ZipEntry entry = game.getEntry(INSIDE + name);
            if (entry != null) try (InputStream in = game.getInputStream(entry)) { return SkinImage.read(in.readAllBytes()).withArms(slim); }
        } catch (IOException damaged) { /* The running game has them too. */ }
        for (String place : new String[]{"", slim ? "player/slim/" : "player/wide/"})
            try (InputStream in = IncludedSkins.class.getResourceAsStream("/" + INSIDE + place + name)) {
                if (in != null) return SkinImage.read(in.readAllBytes()).withArms(slim);
            } catch (IOException damaged) { /* The next place. */ }
        return null;
    }
}
