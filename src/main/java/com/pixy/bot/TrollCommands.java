package com.pixy.bot;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * /pixybot trolling <bot>|all           the bot(s) tease YOU (the player running the command)
 * /pixybot trolling stop [<bot>|all]    ends it; the bots go back to their normal routine
 * /pixybot ai [<bot>]                   what each bot is doing right now (one owner per bot)
 */
final class TrollCommands {
    private TrollCommands() { }

    private static final SuggestionProvider<CommandSourceStack> BOTS = (c, b) ->
        SharedSuggestionProvider.suggest(BotManager.all().stream().map(x -> x.getGameProfile().name()), b);

    static ArgumentBuilder<CommandSourceStack, ?> trolling() {
        return literal("trolling")
            .then(literal("stop")
                .executes(c -> stop(c.getSource(), null))
                .then(literal("all").executes(c -> stop(c.getSource(), null)))
                .then(literal("@all").executes(c -> stop(c.getSource(), null)))
                .then(argument("bot", StringArgumentType.word()).suggests(BOTS)
                    .executes(c -> stop(c.getSource(), StringArgumentType.getString(c, "bot")))))
            .then(literal("all").executes(c -> start(c.getSource(), null)))
            .then(literal("@all").executes(c -> start(c.getSource(), null)))
            .then(argument("bot", StringArgumentType.word()).suggests(BOTS)
                .executes(c -> start(c.getSource(), StringArgumentType.getString(c, "bot"))));
    }

    static ArgumentBuilder<CommandSourceStack, ?> ai() {
        return literal("ai")
            .executes(c -> {
                Map<AiState, Integer> n = new EnumMap<>(AiState.class);
                for (PixyBotPlayer b : BotManager.all()) n.merge(b.brain().aiState(), 1, Integer::sum);
                c.getSource().sendSuccess(() -> Component.literal(n.isEmpty() ? "No bots." : "Bot states: " + n), false);
                return n.size();
            })
            .then(argument("bot", StringArgumentType.word()).suggests(BOTS).executes(c -> {
                String name = StringArgumentType.getString(c, "bot");
                PixyBotPlayer b = BotManager.byName(name);
                if (b == null) { c.getSource().sendFailure(Component.literal("No bot named " + name)); return 0; }
                c.getSource().sendSuccess(() -> Component.literal(name + ": " + b.brain().aiState()), false);
                return 1;
            }));
    }

    private static List<PixyBotPlayer> select(CommandSourceStack src, String bot) {
        List<PixyBotPlayer> out = new ArrayList<>();
        for (PixyBotPlayer b : BotManager.all()) {
            if (!b.isAlive()) continue;
            if (bot == null || b.getGameProfile().name().equalsIgnoreCase(bot)) out.add(b);
        }
        if (out.isEmpty()) {
            src.sendFailure(Component.literal(bot == null ? "There are no bots." : "No bot named " + bot + ". Use all or a name from /pixybot list."));
            return null;
        }
        return out;
    }

    private static int start(CommandSourceStack src, String bot) {
        ServerPlayer p = src.getPlayer();
        if (p == null) { src.sendFailure(Component.literal("Run this as a player: the bots tease whoever runs it.")); return 0; }
        List<PixyBotPlayer> bots = select(src, bot);
        if (bots == null) return 0;
        int n = 0, hunting = 0, elsewhere = 0;
        for (PixyBotPlayer b : bots) {
            if (b.isHunting()) { hunting++; continue; }          // fighting bots keep fighting
            if (b.level() != p.level()) { elsewhere++; continue; }
            b.brain().orders().cancel();                      // trolling replaces an older look / go / follow order
            if (b.brain().troll().start(p)) n++;
        }
        final int cnt = n, h = hunting, e = elsewhere;
        if (cnt == 0) {
            src.sendFailure(Component.literal("Nobody could start trolling" + (h > 0 ? " (" + h + " bot(s) are hunting)" : "")
                + (e > 0 ? " (" + e + " in another dimension)" : "") + "."));
            return 0;
        }
        src.sendSuccess(() -> Component.literal(cnt + " bot(s) now troll " + p.getGameProfile().name()
            + (h > 0 ? "; " + h + " hunting bot(s) skipped" : "") + (e > 0 ? "; " + e + " in another dimension skipped" : "")
            + ". Stop with /pixybot trolling stop " + (bot == null ? "all" : bot)), true);
        return cnt;
    }

    private static int stop(CommandSourceStack src, String bot) {
        List<PixyBotPlayer> bots = select(src, bot);
        if (bots == null) return 0;
        int n = 0;
        for (PixyBotPlayer b : bots) if (b.brain().troll().stop()) n++;
        final int cnt = n;
        src.sendSuccess(() -> Component.literal(cnt > 0 ? "Trolling stopped for " + cnt + " bot(s)." : "Nobody was trolling."), true);
        return cnt;
    }
}
