package com.pixy.bot;

import java.util.*;

/**
 * Stage 10 (pure logic): one configurable loadout. Nothing about the example kits is hardcoded: every piece, material,
 * enchantment, trim and quantity is data that the admin sets with /pixybot kit ... and that is saved to a text file.
 */
public final class KitSpec {
    public static final List<String> SLOTS = List.of("helmet", "chestplate", "leggings", "boots");
    public static final List<String> ARMOR_MATERIALS = List.of("leather", "chainmail", "iron", "golden", "diamond", "netherite");
    public static final List<String> TOOL_MATERIALS = List.of("wooden", "stone", "iron", "golden", "diamond", "netherite");
    public static final Set<String> TRIM_PATTERNS = new TreeSet<>(List.of("sentry", "dune", "coast", "wild", "ward", "eye", "vex",
        "tide", "snout", "rib", "spire", "wayfinder", "shaper", "silence", "raiser", "host", "flow", "bolt"));
    public static final Set<String> TRIM_MATERIALS = new TreeSet<>(List.of("quartz", "iron", "netherite", "redstone", "copper",
        "gold", "emerald", "diamond", "lapis", "amethyst", "resin"));

    /** enchantment id -> max level (vanilla). */
    public static final Map<String, Integer> ENCHANTS = new TreeMap<>();
    static {
        String[] a = {"protection:4", "fire_protection:4", "blast_protection:4", "projectile_protection:4", "thorns:3", "respiration:3",
            "aqua_affinity:1", "feather_falling:4", "depth_strider:3", "soul_speed:3", "swift_sneak:3", "unbreaking:3", "mending:1",
            "sharpness:5", "smite:5", "bane_of_arthropods:5", "knockback:2", "fire_aspect:2", "looting:3", "sweeping_edge:3",
            "efficiency:5", "density:5", "breach:4", "wind_burst:3", "power:5", "punch:2", "flame:1", "infinity:1", "quick_charge:3",
            "piercing:4", "multishot:1", "impaling:5", "riptide:3", "loyalty:3", "channeling:1"};
        for (String s : a) { String[] p = s.split(":"); ENCHANTS.put(p[0], Integer.parseInt(p[1])); }
    }
    private static final Set<String> ARMOR_ONLY = Set.of("protection", "fire_protection", "blast_protection", "projectile_protection",
        "thorns", "respiration", "aqua_affinity", "feather_falling", "depth_strider", "soul_speed", "swift_sneak");
    private static final Set<String> SWORD_ONLY = Set.of("knockback", "fire_aspect", "looting", "sweeping_edge");
    private static final Set<String> SWORD_AXE = Set.of("sharpness", "smite", "bane_of_arthropods");
    private static final Set<String> AXE_ONLY = Set.of("efficiency");

    private static final Map<String, Integer> OTHER_ITEMS = new TreeMap<>();
    static {
        String[] o = {"shield:1", "golden_apple:64", "enchanted_golden_apple:64", "ender_pearl:16", "wind_charge:64",
            "totem_of_undying:1", "cooked_beef:64", "cooked_porkchop:64", "cooked_chicken:64", "cooked_mutton:64", "bread:64",
            "golden_carrot:64", "apple:64", "baked_potato:64", "bow:1", "crossbow:1", "arrow:64", "trident:1", "mace:1",
            "water_bucket:1", "cobweb:64", "cobblestone:64", "oak_planks:64", "goat_horn:1"};
        for (String s : o) { String[] p = s.split(":"); OTHER_ITEMS.put(p[0], Integer.parseInt(p[1])); }
    }

    public static final class Entry {
        public final String item;                                   // full id without namespace, e.g. netherite_sword
        public int count;
        public final Map<String, Integer> enchants = new TreeMap<>();
        public String trimPattern, trimMaterial;                    // armor only
        Entry(String item, int count) { this.item = item; this.count = count; }
    }

    /** For glue code: an entry with given enchants (no trim). */
    public static Entry entry(String item, Map<String, Integer> enchants) {
        Entry e = new Entry(item, 1);
        if (enchants != null) e.enchants.putAll(enchants);
        return e;
    }

    public final String name;
    public final Map<String, Entry> armor = new LinkedHashMap<>();  // slot -> entry
    public final List<Entry> items = new ArrayList<>();             // everything else (weapons, shield, food, pearls ...)

    public KitSpec(String name) { this.name = name; }

    public static boolean validName(String n) { return n != null && n.matches("[A-Za-z0-9_]{1,24}"); }

    // ---------------------------------------------------------------- item knowledge
    /** Maximum stack size of a kit item, or -1 if the item is not allowed. */
    public static int maxStack(String id) {
        if (id == null) return -1;
        for (String m : ARMOR_MATERIALS) for (String s : SLOTS) if (id.equals(m + "_" + s)) return 1;
        for (String m : TOOL_MATERIALS) if (id.equals(m + "_sword") || id.equals(m + "_axe")) return 1;
        Integer o = OTHER_ITEMS.get(id);
        return o == null ? -1 : o;
    }
    public static boolean isArmor(String id) { for (String s : SLOTS) if (id.endsWith("_" + s) && maxStack(id) == 1) return true; return false; }
    public static String armorSlotOf(String id) { for (String s : SLOTS) if (id.endsWith("_" + s)) return s; return null; }
    public static boolean isSword(String id) { return id.endsWith("_sword") && maxStack(id) == 1; }
    public static boolean isAxe(String id) { return id.endsWith("_axe") && maxStack(id) == 1; }

    public static boolean enchantApplies(String ench, String item) {
        if (ench.equals("unbreaking") || ench.equals("mending")) return item.contains("_") ? !item.equals("golden_apple") : item.equals("shield");
        if (ARMOR_ONLY.contains(ench)) {
            if (!isArmor(item)) return false;
            String s = armorSlotOf(item);
            return switch (ench) {
                case "aqua_affinity", "respiration" -> s.equals("helmet");
                case "feather_falling", "depth_strider", "soul_speed" -> s.equals("boots");
                case "swift_sneak" -> s.equals("leggings");
                default -> true;                       // protection family, thorns: any piece
            };
        }
        if (SWORD_ONLY.contains(ench)) return isSword(item);
        if (SWORD_AXE.contains(ench)) return isSword(item) || isAxe(item);
        if (AXE_ONLY.contains(ench)) return isAxe(item);
        return switch (ench) {
            case "power", "punch", "flame", "infinity" -> item.equals("bow");
            case "quick_charge", "piercing", "multishot" -> item.equals("crossbow");
            case "impaling", "riptide", "loyalty", "channeling" -> item.equals("trident");
            case "density", "breach", "wind_burst" -> item.equals("mace");
            default -> false;
        };
    }

    // ---------------------------------------------------------------- editing (every method returns an error text or null)
    public String setArmorSet(String material) {
        if (!ARMOR_MATERIALS.contains(material)) return "Unknown armor material '" + material + "'. Use: " + ARMOR_MATERIALS;
        for (String s : SLOTS) {
            Entry old = armor.get(s);
            Entry e = new Entry(material + "_" + s, 1);
            if (old != null) { e.enchants.putAll(old.enchants); e.trimPattern = old.trimPattern; e.trimMaterial = old.trimMaterial; }
            armor.put(s, e);
        }
        return null;
    }

    public String setPiece(String slot, String material) {
        if (!SLOTS.contains(slot)) return "Unknown armor slot '" + slot + "'. Use: " + SLOTS;
        if (material.equals("none")) { armor.remove(slot); return null; }
        if (!ARMOR_MATERIALS.contains(material)) return "Unknown armor material '" + material + "'. Use: " + ARMOR_MATERIALS;
        Entry old = armor.get(slot);
        Entry e = new Entry(material + "_" + slot, 1);
        if (old != null) { e.enchants.putAll(old.enchants); e.trimPattern = old.trimPattern; e.trimMaterial = old.trimMaterial; }
        armor.put(slot, e);
        return null;
    }

    /** target: helmet|chestplate|leggings|boots|armor|weapons|all|<item id>. Enchants only the pieces it fits. */
    public String enchant(String target, String ench, int level) {
        Integer max = ENCHANTS.get(ench);
        if (max == null) return "Unknown enchantment '" + ench + "'.";
        if (level < 1 || level > max) return ench + " goes from level 1 to " + max + ".";
        int hit = 0;
        for (Entry e : targets(target)) {
            if (!enchantApplies(ench, e.item)) continue;
            e.enchants.put(ench, level);
            hit++;
        }
        return hit == 0 ? "No item in this kit can take " + ench + " for target '" + target + "'." : null;
    }

    public String clearEnchants(String target) {
        List<Entry> t = targets(target);
        if (t.isEmpty()) return "Nothing matches '" + target + "'.";
        for (Entry e : t) e.enchants.clear();
        return null;
    }

    public String trim(String target, String pattern, String material) {
        if (!TRIM_PATTERNS.contains(pattern)) return "Unknown trim pattern '" + pattern + "'. Use: " + TRIM_PATTERNS;
        if (!TRIM_MATERIALS.contains(material)) return "Unknown trim material '" + material + "'. Use: " + TRIM_MATERIALS;
        int hit = 0;
        for (Entry e : targets(target)) if (isArmor(e.item)) { e.trimPattern = pattern; e.trimMaterial = material; hit++; }
        return hit == 0 ? "This kit has no armor piece matching '" + target + "' (set armor first)." : null;
    }

    public String clearTrim(String target) {
        for (Entry e : targets(target)) { e.trimPattern = null; e.trimMaterial = null; }
        return null;
    }

    /** count 0 removes. Replaces an existing entry of the same item. Counts above one stack are allowed (they split). */
    public String setItem(String item, int count) {
        int max = maxStack(item);
        if (max < 0 || isArmor(item)) return "'" + item + "' is not a kit item (armor is set with 'armor'). Examples: netherite_sword, shield, golden_apple, ender_pearl.";
        if (count < 0 || count > max * 36) return "Count must be 0 to " + (max * 36) + " for " + item + ".";
        items.removeIf(e -> e.item.equals(item));
        if (count > 0) items.add(new Entry(item, count));
        return null;
    }

    /** weapon helper: kind sword|axe, material e.g. netherite (replaces the old sword/axe). */
    public String setTool(String kind, String material) {
        if (!kind.equals("sword") && !kind.equals("axe")) return "Tool kind must be sword or axe.";
        if (material.equals("none")) { items.removeIf(e -> e.item.endsWith("_" + kind)); return null; }
        if (!TOOL_MATERIALS.contains(material)) return "Unknown tool material '" + material + "'. Use: " + TOOL_MATERIALS;
        Entry old = items.stream().filter(e -> e.item.endsWith("_" + kind)).findFirst().orElse(null);
        items.removeIf(e -> e.item.endsWith("_" + kind));
        Entry e = new Entry(material + "_" + kind, 1);
        if (old != null) e.enchants.putAll(old.enchants);
        items.add(0, e);
        return null;
    }

    private List<Entry> targets(String t) {
        List<Entry> out = new ArrayList<>();
        switch (t) {
            case "all" -> { out.addAll(armor.values()); out.addAll(items); }
            case "armor" -> out.addAll(armor.values());
            case "weapons" -> { for (Entry e : items) if (isSword(e.item) || isAxe(e.item)) out.add(e); }
            default -> {
                if (armor.containsKey(t)) out.add(armor.get(t));
                for (Entry e : items) if (e.item.equals(t) || e.item.endsWith("_" + t)) out.add(e);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- description + persistence
    public List<String> describe() {
        List<String> l = new ArrayList<>();
        for (String s : SLOTS) {
            Entry e = armor.get(s);
            if (e != null) l.add(s + ": " + e.item + fmtEnch(e) + (e.trimPattern == null ? "" : " trim " + e.trimPattern + "/" + e.trimMaterial));
        }
        for (Entry e : items) l.add(e.item + " x" + e.count + fmtEnch(e));
        if (l.isEmpty()) l.add("(empty kit)");
        return l;
    }
    private static String fmtEnch(Entry e) {
        if (e.enchants.isEmpty()) return "";
        StringBuilder b = new StringBuilder(" [");
        for (var en : e.enchants.entrySet()) { if (b.length() > 2) b.append(", "); b.append(en.getKey()).append(' ').append(en.getValue()); }
        return b.append(']').toString();
    }

    public List<String> save() {
        List<String> out = new ArrayList<>();
        out.add("kit;" + name);
        for (var a : armor.entrySet()) out.add("armor;" + a.getKey() + ";" + enc(a.getValue()));
        for (Entry e : items) out.add("item;" + e.count + ";" + enc(e));
        return out;
    }
    private static String enc(Entry e) {
        StringBuilder en = new StringBuilder();
        for (var x : e.enchants.entrySet()) { if (en.length() > 0) en.append(','); en.append(x.getKey()).append('=').append(x.getValue()); }
        return e.item + ";" + en + ";" + (e.trimPattern == null ? "" : e.trimPattern + ":" + e.trimMaterial);
    }

    /** Parses a list of saved kits (damaged lines are skipped). */
    public static Map<String, KitSpec> loadAll(List<String> lines) {
        Map<String, KitSpec> out = new LinkedHashMap<>();
        KitSpec cur = null;
        for (String line : lines) {
            String[] p = line.split(";", -1);
            try {
                if (p[0].equals("kit") && validName(p[1])) { cur = new KitSpec(p[1]); out.put(p[1].toLowerCase(Locale.ROOT), cur); }
                else if (cur != null && p[0].equals("armor") && p.length >= 5) readEntry(cur, true, p[1], 1, p[2], p[3], p[4]);
                else if (cur != null && p[0].equals("item") && p.length >= 5) readEntry(cur, false, null, Integer.parseInt(p[1]), p[2], p[3], p[4]);
            } catch (RuntimeException ignored) { }
        }
        return out;
    }
    private static void readEntry(KitSpec k, boolean isArmor, String slot, int count, String item, String ench, String trim) {
        if (maxStack(item) < 0) return;
        Entry e = new Entry(item, count);
        for (String s : ench.split(",")) {
            if (s.isEmpty()) continue;
            String[] kv = s.split("=");
            Integer max = ENCHANTS.get(kv[0]);
            int lv = Integer.parseInt(kv[1]);
            if (max != null && lv >= 1 && lv <= max) e.enchants.put(kv[0], lv);
        }
        if (!trim.isEmpty()) {
            String[] t = trim.split(":");
            if (t.length == 2 && TRIM_PATTERNS.contains(t[0]) && TRIM_MATERIALS.contains(t[1])) { e.trimPattern = t[0]; e.trimMaterial = t[1]; }
        }
        if (isArmor) k.armor.put(slot, e); else k.items.add(e);
    }
}
