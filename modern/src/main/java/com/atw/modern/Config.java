package com.atw.modern;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/** Settings of the ATW mods, one file for every modern version. */
public final class Config {
    public boolean minimap = true, chams = true, invis = true, projectiles = true, optimalZone = true, baseAlert = true;
    public boolean safeWalk = false, noHitDelay = true;
    /** Whether Lunar's minimap and ours are one. From then on Lunar has the switch, the place, the shape and whether the map turns. */
    public boolean mapJoined = false;
    public boolean mapRound = false, mapTurns = true, mapLeft = false;
    /** Where the small map is, see MapPlace. Null until something else than the old left or right was chosen. */
    public Integer mapCorner;
    public float mapX, mapY;
    /** The map at an angle, as on 1.8.9, or from straight above. */
    public boolean map3d = true;
    /** The map changes to the cave or the building the player is in. */
    public boolean mapRooms = true;
    /** The zooms a game starts with, as in MapZoom.level. */
    public int mapZoom = 0, mapBigZoom = 4;
    /** B, because M and N open Lunar's waypoints on these versions. */
    public int keyBigMap = 66, keyZoomIn = 61, keyZoomOut = 45, keyZoomReset = 92, keySafeWalk = 75;
    /** Enter, which frees the pointer on the big map. */
    public int keyMapPointer = 257;

    private transient com.atw.optimalzone.map.MapPlace place;

    public com.atw.optimalzone.map.MapPlace place() {
        if (place == null) place = new com.atw.optimalzone.map.MapPlace(mapCorner != null ? mapCorner : mapLeft ? 0 : 1, mapX, mapY);
        return place;
    }

    public void placed() {
        mapCorner = place.corner;
        mapX = place.x;
        mapY = place.y;
        save();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Paths.get(System.getProperty("user.home"), ".weave", "atw-modern.json");
    private static Config now;

    public static synchronized Config get() {
        if (now != null) return now;
        try {
            now = GSON.fromJson(new String(Files.readAllBytes(FILE), StandardCharsets.UTF_8), Config.class);
        } catch (Exception missingOrBroken) {
            now = null;
        }
        if (now == null) now = new Config();
        now.safeWalk = false; // off on each launch, as on 1.8.9
        return now;
    }

    public synchronized void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Path part = FILE.resolveSibling("atw-modern.json.part");
            Files.write(part, GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
            Files.move(part, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            Atw.log("Settings were not saved: " + e.getMessage());
        }
    }
}
