package com.atw.modern.cit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Turns rules into ordinary item models in a namespace of their own. The game loads, bakes and stitches them
 * like any other, so nothing here knows about renderers.
 */
final class Maker {
    static final String SPACE = "atwcit";

    /** Reads a file by its path below assets/minecraft/, null when no pack has it. */
    private final Function<String, byte[]> files;
    private final boolean definitions;                       // items/*.json, since 1.21.4
    final Map<String, byte[]> made = new TreeMap<>();       // path below assets/atwcit/

    Maker(Function<String, byte[]> files, boolean definitions) {
        this.files = files;
        this.definitions = definitions;
    }

    /** The name of the model that shows an item as the rule says, or null when a file is missing. */
    String model(Rule rule, String item) {
        JsonObject tree = definitions ? json("items/" + item + ".json") : null;
        JsonElement was = tree == null ? null : tree.get("model");
        if (rule.model != null) {
            String file = rule.model.endsWith(".json") ? rule.model.substring(0, rule.model.length() - 5) : rule.model;
            String own = file.startsWith("./") ? rule.folder + "/" + file.substring(2) : file.startsWith("~/") ? "optifine/" + file.substring(2) : rule.folder + "/" + file;
            String made;
            JsonObject json = json(own + ".json");
            if (json != null) {
                made = custom(rule, json, folder(own));
            } else if (json("models/" + file(file) + ".json") != null) {
                JsonObject child = new JsonObject();
                child.addProperty("parent", "minecraft:" + file(file));
                JsonObject textures = new JsonObject();
                if (!put(rule, textures, "layer0", rule.textures.get("")) && rule.textures.containsKey("")) return null;
                child.add("textures", textures);
                made = save(child);
            } else {
                return null;
            }
            if (made == null || !definitions) return made;
            JsonObject special = special(was);
            if (json != null && special != null && !flat(json)) {
                special = copy(special);
                special.addProperty("base", SPACE + ":item/" + made);
                return define(special);
            }
            return define(leaf(made, null));
        }
        if (!definitions) return old(rule, item);
        if (only(rule)) {
            JsonObject leaf = first(was);
            String id = leaf == null ? null : file(leaf.get("model").getAsString());
            String made = layers(rule, id, rule.textures.get(""));
            return made == null ? null : define(leaf(made, id != null && flat(json("models/" + id + ".json")) ? leaf.get("tints") : null));
        }
        JsonElement changed = replace(rule, was, first(was));
        return changed == null ? null : define(changed);
    }

    private static boolean only(Rule rule) {
        return rule.textures.size() == 1 && rule.textures.containsKey("");
    }

    // ---- up to 1.21.3: states of an item are overrides in its model

    private String old(Rule rule, String item) {
        String id = "item/" + item;
        JsonObject base = json("models/" + id + ".json");
        String texture = rule.textures.getOrDefault(item, rule.textures.get(""));
        JsonObject model = layered(rule, id, texture);
        if (model == null) return null;
        if (base != null && base.has("overrides") && !only(rule)) {
            JsonArray overrides = new JsonArray();
            for (JsonElement e : base.getAsJsonArray("overrides")) {
                JsonObject entry = copy(e.getAsJsonObject());
                String state = file(entry.get("model").getAsString());
                String own = rule.textures.get(name(state));
                if (own == null) continue;
                String made = layers(rule, state, own);
                if (made == null) continue;
                entry.addProperty("model", SPACE + ":item/" + made);
                overrides.add(entry);
            }
            if (overrides.size() > 0) model.add("overrides", overrides);
        }
        return save(model);
    }

    // ---- since 1.21.4: states of an item are a tree of models

    /** The model an item shows at rest. */
    private static JsonObject first(JsonElement tree) {
        if (tree == null || !tree.isJsonObject()) return null;
        JsonObject node = tree.getAsJsonObject();
        String type = file(node.get("type").getAsString());
        if (type.equals("model")) return node;
        if (type.equals("condition")) return first(node.get("on_false"));
        if (type.equals("composite")) return node.getAsJsonArray("models").size() == 0 ? null : first(node.getAsJsonArray("models").get(0));
        if (node.has("fallback")) return first(node.get("fallback"));
        JsonElement list = node.has("entries") ? node.get("entries") : node.get("cases");
        return list == null || list.getAsJsonArray().size() == 0 ? null : first(list.getAsJsonArray().get(0).getAsJsonObject().get("model"));
    }

    private static JsonObject special(JsonElement tree) {
        return tree != null && tree.isJsonObject() && file(tree.getAsJsonObject().get("type").getAsString()).equals("special") ? tree.getAsJsonObject() : null;
    }

    /** The same tree with every model the rule has a picture for replaced; the others show the item at rest. */
    private JsonElement replace(Rule rule, JsonElement tree, JsonObject rest) {
        if (tree == null) return null;
        if (tree.isJsonArray()) {
            JsonArray out = new JsonArray();
            for (JsonElement e : tree.getAsJsonArray()) out.add(replace(rule, e, rest));
            return out;
        }
        if (!tree.isJsonObject()) return tree;
        JsonObject node = tree.getAsJsonObject();
        if (node.has("type") && file(node.get("type").getAsString()).equals("model")) {
            String id = file(node.get("model").getAsString());
            boolean own = rule.textures.containsKey(name(id));
            JsonObject source = own || rest == null ? node : rest;
            String model = file(source.get("model").getAsString());
            String made = layers(rule, model, rule.textures.getOrDefault(name(model), rule.textures.get("")));
            return made == null ? source : leaf(made, source.get("tints"));
        }
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> e : node.entrySet()) out.add(e.getKey(), replace(rule, e.getValue(), rest));
        return out;
    }

    private static JsonObject leaf(String made, JsonElement tints) {
        JsonObject leaf = new JsonObject();
        leaf.addProperty("type", "minecraft:model");
        leaf.addProperty("model", SPACE + ":item/" + made);
        if (tints != null) leaf.add("tints", tints);
        return leaf;
    }

    private String define(JsonElement tree) {
        JsonObject root = new JsonObject();
        root.add("model", tree);
        byte[] text = root.toString().getBytes(StandardCharsets.UTF_8);
        String name = hash(text);
        made.put("items/" + name + ".json", text);
        return name;
    }

    // ---- models

    private String layers(Rule rule, String id, String texture) {
        JsonObject model = layered(rule, id, texture);
        return model == null ? null : save(model);
    }

    /** An item model with new pictures. A block or a chest becomes a flat picture. */
    private JsonObject layered(Rule rule, String id, String texture) {
        JsonObject base = id == null ? null : json("models/" + id + ".json"), textures = new JsonObject(), out = new JsonObject();
        if (base == null || !flat(base)) {
            if (!put(rule, textures, "layer0", texture)) return null;
            out.addProperty("parent", "minecraft:item/generated");
        } else {
            out.addProperty("parent", base.get("parent").getAsString());
            if (base.has("display")) out.add("display", base.get("display"));
            Map<String, String> had = new LinkedHashMap<>();
            if (base.has("textures")) for (Map.Entry<String, JsonElement> e : base.getAsJsonObject("textures").entrySet()) had.put(e.getKey(), e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : "");
            boolean any = false;
            for (int i = 0; had.containsKey("layer" + i) || i == 0; i++) {
                String was = had.getOrDefault("layer" + i, ""), own = rule.textures.get(name(was));
                if (own == null && i == 0) own = texture;
                if (own != null) any |= put(rule, textures, "layer" + i, own);
                else if (texture == null || !only(rule)) textures.addProperty("layer" + i, was);
            }
            if (!any) return null;
        }
        out.add("textures", textures);
        return out;
    }

    /** A model file of the pack. Its positions in the hand are 1.8's and would be wrong now, so they go. */
    private String custom(Rule rule, JsonObject source, String folder) {
        JsonObject model = copy(source), textures = new JsonObject();
        String parent = model.has("parent") ? model.get("parent").getAsString() : null;
        if (parent != null) {
            if (parent.startsWith("./") || parent.startsWith("~/")) {
                String path = parent.startsWith("./") ? folder + "/" + parent.substring(2) : "optifine/" + parent.substring(2);
                JsonObject next = json(path + (path.endsWith(".json") ? "" : ".json"));
                String made = next == null ? null : custom(rule, next, folder(path));
                if (made == null) return null;
                model.addProperty("parent", SPACE + ":item/" + made);
            } else {
                String plain = file(parent);
                if (plain.equals("item/skull_char")) model.remove("display");      // heads were turned another way
                model.addProperty("parent", "minecraft:" + (plain.equals("builtin/generated") ? "item/generated" : plain.equals("item/skull_char") ? definitions ? "item/template_skull" : "item/player_head" : plain));
            }
        }
        if (model.has("textures")) {
            for (Map.Entry<String, JsonElement> e : model.getAsJsonObject("textures").entrySet()) {
                String value = e.getValue().getAsString();
                if (value.startsWith("#")) textures.addProperty(e.getKey(), value);
                else if (value.startsWith("./") || value.startsWith("~/")) {
                    if (!put(folder, textures, e.getKey(), value)) return null;
                } else textures.addProperty(e.getKey(), "minecraft:" + file(value).replaceFirst("^items/", "item/").replaceFirst("^blocks/", "block/"));
            }
        }
        if (rule.textures.containsKey("")) put(rule, textures, "layer0", rule.textures.get(""));
        if (textures.size() > 0) model.add("textures", textures);
        if (model.has("display")) {
            model.getAsJsonObject("display").remove("thirdperson");
            model.getAsJsonObject("display").remove("firstperson");
        }
        return save(model);
    }

    private boolean put(Rule rule, JsonObject textures, String key, String texture) {
        return texture != null && put(rule.folder, textures, key, texture);
    }

    /** Copies a picture (and how it moves) under a name the game accepts. */
    private boolean put(String folder, JsonObject textures, String key, String texture) {
        String name = file(texture), path = name.startsWith("./") ? folder + "/" + name.substring(2) : name.startsWith("~/") ? "optifine/" + name.substring(2) : null;
        if (!name.endsWith(".png")) {
            name += ".png";
            if (path != null) path += ".png";
        }
        byte[] data = null;
        for (String place : path != null ? new String[] {path} : new String[] {folder + "/" + name, name, "textures/" + name}) {
            data = files.apply(place);
            path = place;
            if (data != null) break;
        }
        if (data == null) return false;
        byte[] meta = files.apply(path + ".mcmeta");
        String made = hash(data) + (meta == null ? "" : hash(meta).substring(0, 4));
        this.made.put("textures/item/" + made + ".png", data);
        if (meta != null) this.made.put("textures/item/" + made + ".png.mcmeta", meta);
        textures.addProperty(key, SPACE + ":item/" + made);
        return true;
    }

    private String save(JsonObject model) {
        byte[] text = model.toString().getBytes(StandardCharsets.UTF_8);
        String name = hash(text);
        made.put("models/item/" + name + ".json", text);
        return name;
    }

    /** Drawn from its picture, not from a block or by code. */
    private boolean flat(JsonObject model) {
        for (int depth = 0; model != null && depth < 16; depth++) {
            if (model.has("elements") || !model.has("parent")) return false;
            String parent = file(model.get("parent").getAsString());
            if (parent.equals("builtin/generated") || parent.equals("item/generated")) return true;
            if (parent.startsWith("builtin/")) return false;
            model = json("models/" + parent + ".json");
        }
        return false;
    }

    private JsonObject json(String path) {
        byte[] data = files.apply(path);
        if (data == null) return null;
        try {
            String text = new String(data, StandardCharsets.UTF_8);
            //#if MC >= 11800
            return JsonParser.parseString(text.startsWith("\ufeff") ? text.substring(1) : text).getAsJsonObject();
            //#else
            return new JsonParser().parse(text.startsWith("\ufeff") ? text.substring(1) : text).getAsJsonObject();
            //#endif
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static JsonObject copy(JsonObject from) {
        JsonObject out = new JsonObject();
        for (Map.Entry<String, JsonElement> e : from.entrySet()) {
            JsonElement value = e.getValue();
            out.add(e.getKey(), value.isJsonObject() ? copy(value.getAsJsonObject()) : value);
        }
        return out;
    }

    private static String file(String id) {
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    private static String name(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String folder(String path) {
        return path.substring(0, path.lastIndexOf('/'));
    }

    private static String hash(byte[] data) {
        long h = 0xcbf29ce484222325L;
        for (byte b : data) h = (h ^ (b & 255)) * 0x100000001b3L;
        return String.format("%016x", h);
    }
}
