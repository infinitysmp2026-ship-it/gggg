package com.pixy.bot;

import java.util.*;

/**
 * Stage 10 (pure logic): lays a kit's items out in the 36 main slots + offhand, respecting stack sizes.
 * Hotbar (0-8) gets sword, axe, then food/golden apples, pearls, wind charges; the rest fills the storage slots.
 * Shield -> offhand; if the kit has no shield, one totem goes to the offhand (a totem only works in a hand).
 */
public final class InventoryPlanner {
    public record Placed(int slot, String item, int count, Map<String, Integer> enchants) { }   // slot 0-35, or -1 = offhand
    public record Plan(List<Placed> placed, int overflow) { }

    private InventoryPlanner() { }

    private static int rank(String item) {
        if (KitSpec.isSword(item)) return 0;
        if (KitSpec.isAxe(item)) return 1;
        return switch (item) {
            case "golden_apple", "enchanted_golden_apple" -> 2;
            case "ender_pearl" -> 3;
            case "wind_charge" -> 4;
            case "totem_of_undying" -> 5;
            default -> 6;
        };
    }

    public static Plan plan(List<KitSpec.Entry> items) {
        List<KitSpec.Entry> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingInt(e -> rank(e.item)));
        List<Placed> out = new ArrayList<>();
        int next = 0, overflow = 0;
        boolean hasShield = sorted.stream().anyMatch(e -> e.item.equals("shield"));
        boolean offhandTaken = false;
        for (KitSpec.Entry e : sorted) {
            int left = e.count, max = KitSpec.maxStack(e.item);
            if (e.item.equals("shield")) {
                out.add(new Placed(-1, e.item, 1, e.enchants));
                offhandTaken = true;
                left -= 1;
            } else if (e.item.equals("totem_of_undying") && !hasShield && !offhandTaken) {
                out.add(new Placed(-1, e.item, 1, e.enchants));
                offhandTaken = true;
                left -= 1;
            }
            while (left > 0) {
                int n = Math.min(left, max);
                if (next >= 36) { overflow += left; break; }
                out.add(new Placed(next++, e.item, n, e.enchants));
                left -= n;
            }
        }
        return new Plan(out, overflow);
    }
}
