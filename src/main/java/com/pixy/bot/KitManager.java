package com.pixy.bot;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.trim.ArmorTrim;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Stage 10 glue: saved kits (config/pixybot-kits.txt) and turning a KitSpec into real items on a bot. */
public final class KitManager {
    private static Map<String, KitSpec> kits = new LinkedHashMap<>();
    private static Map<String, Item> itemById;

    private KitManager() { }

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("pixybot-kits.txt"); }

    static void load() {
        try { if (Files.exists(file())) kits = KitSpec.loadAll(Files.readAllLines(file())); }
        catch (Exception e) { PixyBotMod.LOGGER.error("Could not read pixybot-kits.txt", e); }
    }

    static void save() {
        List<String> out = new ArrayList<>();
        for (KitSpec k : kits.values()) out.addAll(k.save());
        try { Files.write(file(), out); }
        catch (Exception e) { PixyBotMod.LOGGER.error("Could not save pixybot-kits.txt", e); }
    }

    static KitSpec get(String name) { return name == null ? null : kits.get(name.toLowerCase(Locale.ROOT)); }
    static java.util.Collection<KitSpec> all() { return kits.values(); }

    static KitSpec create(String name) {
        if (!KitSpec.validName(name) || get(name) != null) return null;
        KitSpec k = new KitSpec(name);
        kits.put(name.toLowerCase(Locale.ROOT), k);
        save();
        return k;
    }

    static boolean delete(String name) { boolean r = kits.remove(name.toLowerCase(Locale.ROOT)) != null; if (r) save(); return r; }

    // ---------------------------------------------------------------- building real items
    private static Item item(String id) {
        if (itemById == null) {
            itemById = new HashMap<>();
            for (Item i : BuiltInRegistries.ITEM) {
                var key = BuiltInRegistries.ITEM.getKey(i);
                if (key.getNamespace().equals("minecraft")) itemById.put(key.getPath(), i);
            }
        }
        return itemById.get(id);
    }

    private static <T> Holder<T> holder(net.minecraft.core.HolderLookup.RegistryLookup<T> reg, String id) {
        String full = "minecraft:" + id;
        return reg.listElements().filter(h -> h.getRegisteredName().equals(full)).findFirst().map(h -> (Holder<T>) h).orElse(null);
    }

    private static ItemStack build(PixyBotPlayer bot, KitSpec.Entry e, int count) {
        Item it = item(e.item);
        if (it == null) return ItemStack.EMPTY;
        ItemStack st = new ItemStack(it, count);
        var access = bot.level().registryAccess();
        if (!e.enchants.isEmpty()) {
            var reg = access.lookupOrThrow(Registries.ENCHANTMENT);
            for (var en : e.enchants.entrySet()) {
                Holder<net.minecraft.world.item.enchantment.Enchantment> h = holder(reg, en.getKey());
                if (h != null) st.enchant(h, en.getValue());
            }
        }
        if (e.trimPattern != null) {
            Holder<net.minecraft.world.item.equipment.trim.TrimPattern> p = holder(access.lookupOrThrow(Registries.TRIM_PATTERN), e.trimPattern);
            Holder<net.minecraft.world.item.equipment.trim.TrimMaterial> m = holder(access.lookupOrThrow(Registries.TRIM_MATERIAL), e.trimMaterial);
            if (p != null && m != null) st.set(DataComponents.TRIM, new ArmorTrim(m, p));
        }
        return st;
    }

    /**
     * Gives the complete kit. Armor pieces replace the worn ones (the old piece goes to the inventory / is dropped, never
     * deleted); everything else is added to EMPTY slots, so nothing the bot already carries (a God Horn, say) is removed.
     * @return how many stacks could not be placed (inventory full)
     */
    public static int apply(PixyBotPlayer bot, KitSpec kit) {
        Inventory inv = bot.getInventory();
        int lost = 0;
        for (var a : kit.armor.entrySet()) {
            ItemStack st = build(bot, a.getValue(), 1);
            if (st.isEmpty()) continue;
            EquipmentSlot es = switch (a.getKey()) {
                case "helmet" -> EquipmentSlot.HEAD; case "chestplate" -> EquipmentSlot.CHEST;
                case "leggings" -> EquipmentSlot.LEGS; default -> EquipmentSlot.FEET; };
            ItemStack old = bot.getItemBySlot(es);
            bot.setItemSlot(es, st);
            if (!old.isEmpty() && !inv.add(old)) bot.drop(old, false);
        }
        InventoryPlanner.Plan plan = InventoryPlanner.plan(kit.items);
        lost += plan.overflow() > 0 ? 1 : 0;
        for (InventoryPlanner.Placed p : plan.placed()) {
            KitSpec.Entry e = KitSpec.entry(p.item(), p.enchants());
            ItemStack st = build(bot, e, p.count());
            if (st.isEmpty()) continue;
            if (p.slot() == -1 && bot.getOffhandItem().isEmpty()) bot.setItemSlot(EquipmentSlot.OFFHAND, st);
            else if (p.slot() >= 0 && inv.getItem(p.slot()).isEmpty()) inv.setItem(p.slot(), st);
            else if (!inv.add(st)) lost++;
        }
        return lost;
    }
}
