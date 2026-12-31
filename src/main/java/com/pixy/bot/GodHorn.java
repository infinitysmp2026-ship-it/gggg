package com.pixy.bot;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Stage 10: the designated "God Horn". It is a goat horn whose CUSTOM NAME equals cfg.godHornName (default "God Horn",
 * rename one in an anvil). If cfg.godHornAnyGoatHorn is on, every goat horn counts. ONE activation method serves both the
 * "God Horn holder was attacked" trigger and the /pixybot godhorn activate command.
 */
public final class GodHorn {
    private static long lastActivation = -1000;
    private GodHorn() { }

    public static boolean isGodHorn(ItemStack s) {
        if (s.isEmpty() || !s.is(Items.GOAT_HORN)) return false;
        PixyConfig c = PixyConfig.I;
        if (c.godHornAnyGoatHorn) return true;
        Component n = s.get(DataComponents.CUSTOM_NAME);
        return n != null && !c.godHornName.isBlank() && n.getString().equalsIgnoreCase(c.godHornName);
    }

    /** does this bot carry a God Horn anywhere in its inventory (hotbar, storage, offhand)? */
    public static boolean holds(PixyBotPlayer bot) {
        Inventory inv = bot.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (isGodHorn(inv.getItem(i))) return true;
        return false;
    }

    /**
     * Global activation: every pair of teams goes to war, every bot is armed. Team loyalty is untouched (it is checked
     * in TargetDirector.usable for every single target). @param attacker may be null (manual activation)
     * @return bots armed
     */
    public static int activate(ServerPlayer attacker, PixyBotPlayer victim) {
        var server = PixyBotMod.SERVER;
        if (server == null) return 0;
        long now = server.getTickCount();
        if (now - lastActivation < 100) return 0;                       // 5 s guard: a flurry of hits activates once
        lastActivation = now;

        int pairs = TeamManager.model.startWarAll();
        if (pairs > 0) TeamManager.save();
        if (attacker != null && victim != null) {
            long until = now + 20L * 60;
            victim.brain().setRetaliation(attacker, until);             // the attacked holder: priority threat
            for (PixyBotPlayer mate : BotManager.all()) {               // teammates nearby assist if they are free
                if (mate == victim || !mate.isAlive() || mate.brain().currentTarget() != null) continue;
                if (!TeamManager.model.sameTeam(mate.getGameProfile().name(), victim.getGameProfile().name())) continue;
                if (mate.distanceToSqr(victim) > PixyConfig.I.assistRadius * PixyConfig.I.assistRadius) continue;
                mate.brain().setRetaliation(attacker, until);
            }
        }
        for (PixyBotPlayer b : BotManager.all()) b.brain().requestRetarget();   // war enemies now count as targets
        int armed = HunterMode.onHorn();
        server.getPlayerList().broadcastSystemMessage(Component.literal("GOD HORN! " + armed + " bot(s) activated"
            + (pairs > 0 ? ", " + pairs + " team war(s) declared" : "") + "."), false);
        PixyBotMod.LOGGER.info("God Horn activation ({}): {} armed, {} war pair(s)", attacker == null ? "command" : "attack", armed, pairs);
        return armed;
    }
}
