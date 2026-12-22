package com.atw.modern.cit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/** One .properties file of a cit folder: which items it is for, what must be true of a stack, and how it then looks. */
final class Rule implements Comparable<Rule> {
    /** What a rule may ask about a stack. */
    interface Stack {
        String name();                      // with color codes, or null without a name of its own

        List<String> lore();

        int damage();

        int maxDamage();

        int count();

        Map<String, Integer> enchantments();
    }

    private static final String[] ENCHANTMENTS = {"0 protection", "1 fire_protection", "2 feather_falling", "3 blast_protection", "4 projectile_protection", "5 respiration",
        "6 aqua_affinity", "7 thorns", "8 depth_strider", "9 frost_walker", "16 sharpness", "17 smite", "18 bane_of_arthropods", "19 knockback", "20 fire_aspect", "21 looting",
        "32 efficiency", "33 silk_touch", "34 unbreaking", "35 fortune", "48 power", "49 punch", "50 flame", "51 infinity", "61 luck_of_the_sea", "62 lure", "70 mending"};

    final String path, folder;
    final List<String> items = new ArrayList<>();
    final Map<String, String> textures = new LinkedHashMap<>();   // "" is the one without a name
    String model;
    int weight;
    int[][] damage;                         // null: any
    boolean percent;
    private int[][] count, levels;
    private List<String> enchantments;
    private Words name;
    private final Map<String, Words> lore = new LinkedHashMap<>();

    private Rule(String path) {
        this.path = path;
        folder = path.substring(0, path.lastIndexOf('/'));
    }

    /** Null for a rule that is not about items; an exception says what is wrong with it. */
    static Rule read(String path, Properties values) {
        String type = values.getProperty("type", "item").trim();
        if (!type.equals("item")) return null;
        Rule rule = new Rule(path);
        String base = path.substring(path.lastIndexOf('/') + 1, path.length() - ".properties".length());
        for (String key : values.stringPropertyNames()) {
            String value = values.getProperty(key).trim();
            if (key.equals("items") || key.equals("matchItems")) {
                for (String item : value.split("[\\s,]+")) if (!item.isEmpty()) rule.items.add(item.startsWith("minecraft:") ? item.substring(10) : item);
            } else if (key.equals("texture") || key.equals("tile") || key.equals("source")) {
                rule.textures.put("", value);
            } else if (key.startsWith("texture.")) {
                rule.textures.put(today(key.substring(8)), value);
            } else if (key.equals("model")) {
                rule.model = value;
            } else if (key.equals("weight")) {
                rule.weight = Integer.parseInt(value);
            } else if (key.equals("damage")) {
                rule.percent = value.contains("%");
                rule.damage = ranges(value.replace("%", ""));
            } else if (key.equals("stackSize")) {
                rule.count = ranges(value);
            } else if (key.equals("enchantmentLevels")) {
                rule.levels = ranges(value);
            } else if (key.equals("enchantmentIDs") || key.equals("enchantments")) {
                rule.enchantments = new ArrayList<>();
                for (String id : value.split("[\\s,]+")) rule.enchantments.add(enchantment(id));
            } else if (key.equals("nbt.display.Name")) {
                rule.name = Words.of(value);
            } else if (key.equals("nbt.display.Lore") || key.startsWith("nbt.display.Lore.")) {
                rule.lore.put(key.equals("nbt.display.Lore") ? "*" : key.substring(17), Words.of(value));
            } else if (key.startsWith("nbt.") || key.equals("damageMask") || key.equals("hand") || key.startsWith("model.")) {
                throw new IllegalArgumentException(key + " is not supported");
            }
        }
        if (rule.items.isEmpty()) throw new IllegalArgumentException("it names no items");
        if (rule.textures.isEmpty() && rule.model == null) rule.textures.put("", "./" + base);
        return rule;
    }

    boolean fits(Stack stack, boolean askDamage) {
        if (count != null && !in(count, stack.count())) return false;
        if (askDamage && damage != null && !in(damage, percent ? stack.maxDamage() == 0 ? 0 : stack.damage() * 100 / stack.maxDamage() : stack.damage())) return false;
        if (name != null && (stack.name() == null || !name.test(stack.name()))) return false;
        for (Map.Entry<String, Words> line : lore.entrySet()) if (!lore(line.getKey(), line.getValue(), stack.lore())) return false;
        if (enchantments == null && levels == null) return true;
        for (Map.Entry<String, Integer> e : stack.enchantments().entrySet())
            if ((enchantments == null || enchantments.contains(e.getKey())) && (levels == null || in(levels, e.getValue()))) return true;
        return false;
    }

    private static boolean lore(String which, Words words, List<String> lines) {
        if (which.equals("*")) {
            for (String line : lines) if (words.test(line)) return true;
            return false;
        }
        int at = Integer.parseInt(which);
        return at < lines.size() && words.test(lines.get(at));
    }

    /** True when only what an item is matters, not what it is called or how worn it is. */
    boolean always() {
        return name == null && lore.isEmpty() && count == null && enchantments == null && levels == null && damage == null;
    }

    /** Heavier rules first, then by folder, then by file name, as OptiFine sorts them. */
    @Override
    public int compareTo(Rule other) {
        if (weight != other.weight) return Integer.compare(other.weight, weight);
        return folder.equals(other.folder) ? path.compareTo(other.path) : folder.compareTo(other.folder);
    }

    static int[][] ranges(String text) {
        List<int[]> found = new ArrayList<>();
        for (String part : text.split("[\\s,]+")) {
            if (part.isEmpty()) continue;
            int dash = part.indexOf('-', 1);
            int from = Integer.parseInt(dash < 0 ? part : part.substring(0, dash));
            found.add(new int[] {from, dash < 0 ? from : dash == part.length() - 1 ? Integer.MAX_VALUE : Integer.parseInt(part.substring(dash + 1))});
        }
        return found.toArray(new int[0][]);
    }

    static boolean in(int[][] ranges, int value) {
        for (int[] range : ranges) if (value >= range[0] && value <= range[1]) return true;
        return false;
    }

    private static String enchantment(String id) {
        for (String known : ENCHANTMENTS) if (known.startsWith(id + " ")) return known.substring(id.length() + 1);
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    /** The name of an item picture today, for one from 1.8. Only pictures that have more than one state matter here. */
    static String today(String old) {
        String name = old.toLowerCase(Locale.ROOT);
        if (name.equals("bow_standby")) return "bow";
        if (name.equals("fishing_rod_uncast")) return "fishing_rod";
        return name.startsWith("gold_") ? "golden_" + name.substring(5) : name.startsWith("wood_") ? "wooden_" + name.substring(5) : name;
    }
}
