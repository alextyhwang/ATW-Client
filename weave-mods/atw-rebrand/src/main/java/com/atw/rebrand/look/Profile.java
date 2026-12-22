package com.atw.rebrand.look;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

/** The answer to /minecraft/profile and to every change. skinUrl is null for a default skin. */
public record Profile(String id, String name, String skinUrl, boolean slim, List<Cape> capes) {
    public record Cape(String id, String name, String url, boolean worn) {}

    public String wornCape() {
        for (Cape cape : capes) if (cape.worn) return cape.id;
        return null;
    }

    /** Null when the text is not a profile; some changes answer with nothing. */
    static Profile parse(String json) {
        try {
            JsonObject root = new JsonParser().parse(json).getAsJsonObject();
            String skin = null;
            boolean slim = false;
            for (JsonElement each : list(root, "skins")) {
                JsonObject entry = each.getAsJsonObject();
                if (!"ACTIVE".equals(text(entry, "state"))) continue;
                skin = text(entry, "url");
                slim = "SLIM".equalsIgnoreCase(text(entry, "variant"));
            }
            List<Cape> capes = new ArrayList<>();
            for (JsonElement each : list(root, "capes")) {
                JsonObject entry = each.getAsJsonObject();
                String id = text(entry, "id"), alias = text(entry, "alias");
                if (id != null) capes.add(new Cape(id, alias == null || alias.isEmpty() ? "Cape" : alias, text(entry, "url"), "ACTIVE".equals(text(entry, "state"))));
            }
            String id = text(root, "id");
            return id == null ? null : new Profile(id, String.valueOf(text(root, "name")), skin, slim, List.copyOf(capes));
        } catch (RuntimeException notAProfile) {
            return null;
        }
    }

    private static JsonArray list(JsonObject from, String name) {
        return from.has(name) && from.get(name).isJsonArray() ? from.getAsJsonArray(name) : new JsonArray();
    }

    private static String text(JsonObject from, String name) {
        return from.has(name) && from.get(name).isJsonPrimitive() ? from.get(name).getAsString() : null;
    }
}
