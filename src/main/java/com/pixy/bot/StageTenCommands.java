package com.pixy.bot;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * Stage 10 commands (all under /pixybot, all OP like the rest):
 *   team create|delete|list|spawn|add|king|kit|info|war|stopwar      kit create|edit|info|list|delete|give|assign
 *   targeting range|people kill|status|clear                          add targeting <player> <bot|all>
 *   godhorn activate|info|name|anygoat
 */
final class StageTenCommands {
    private StageTenCommands() { }

    private static final SuggestionProvider<CommandSourceStack> TEAMS = (c, b) ->
        SharedSuggestionProvider.suggest(TeamManager.model.all().stream().map(t -> t.name), b);
    private static final SuggestionProvider<CommandSourceStack> KITS = (c, b) ->
        SharedSuggestionProvider.suggest(KitManager.all().stream().map(k -> k.name), b);
    private static final SuggestionProvider<CommandSourceStack> BOTS = (c, b) ->
        SharedSuggestionProvider.suggest(BotManager.all().stream().map(x -> x.getGameProfile().name()), b);
    private static final SuggestionProvider<CommandSourceStack> PEOPLE_OR_BOTS = (c, b) ->
        SharedSuggestionProvider.suggest(c.getSource().getServer().getPlayerList().getPlayers().stream().map(p -> p.getGameProfile().name()), b);
    private static final SuggestionProvider<CommandSourceStack> PLAYERS = (c, b) ->
        SharedSuggestionProvider.suggest(c.getSource().getServer().getPlayerList().getPlayers().stream()
            .filter(p -> !BotManager.isBot(p)).map(p -> p.getGameProfile().name()), b);

    private static int ok(CommandSourceStack s, String m) { s.sendSuccess(() -> Component.literal(m), true); return 1; }
    private static int info(CommandSourceStack s, String m) { s.sendSuccess(() -> Component.literal(m), false); return 1; }
    private static int fail(CommandSourceStack s, String m) { s.sendFailure(Component.literal(m)); return 0; }
    private static String str(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, String n) { return StringArgumentType.getString(c, n); }

    // =============================================================== TEAM
    static ArgumentBuilder<CommandSourceStack, ?> team() {
        return literal("team")
            .then(literal("create").then(argument("name", StringArgumentType.word()).executes(c -> {
                String n = str(c, "name");
                if (!TeamModel.validName(n)) return fail(c.getSource(), "Team names use letters, digits and _ (max 16).");
                if (!TeamManager.model.create(n)) return fail(c.getSource(), "A team named " + n + " already exists.");
                TeamManager.save();
                return ok(c.getSource(), "Team " + n + " created. Next: /pixybot team spawn " + n + " 10  and  /pixybot team king " + n + " <player>");
            })))
            .then(literal("delete").then(argument("name", StringArgumentType.word()).suggests(TEAMS).executes(c -> {
                if (!TeamManager.model.delete(str(c, "name"))) return fail(c.getSource(), "No team " + str(c, "name"));
                TeamManager.save();
                return ok(c.getSource(), "Team deleted (its bots stay, without a team).");
            })))
            .then(literal("list").executes(c -> {
                if (TeamManager.model.all().isEmpty()) return info(c.getSource(), "No teams. Create one: /pixybot team create Red");
                for (var t : TeamManager.model.all()) info(c.getSource(), t.name + ": " + t.bots.size() + " bot(s), king " + (t.king == null ? "-" : t.king)
                    + ", kit " + (t.kit == null ? "-" : t.kit));
                return info(c.getSource(), "War state: " + TeamManager.model.state());
            }))
            .then(literal("spawn").then(argument("team", StringArgumentType.word()).suggests(TEAMS)
                .then(argument("count", IntegerArgumentType.integer(1, 1000)).executes(c -> {
                    var t = TeamManager.model.get(str(c, "team"));
                    if (t == null) return fail(c.getSource(), "No team " + str(c, "team"));
                    return MassSpawner.start(c.getSource(), IntegerArgumentType.getInteger(c, "count"), t.name);
                }))))
            .then(literal("add").then(argument("team", StringArgumentType.word()).suggests(TEAMS)
                .then(argument("bot", StringArgumentType.word()).suggests(BOTS).executes(c -> {
                    String who = str(c, "bot");
                    if (BotManager.byName(who) == null && c.getSource().getServer().getPlayerList().getPlayerByName(who) == null)
                        return fail(c.getSource(), "No bot or online player named " + who);
                    if (!TeamManager.model.addBot(str(c, "team"), who)) return fail(c.getSource(), "No team " + str(c, "team"));
                    TeamManager.save();
                    return ok(c.getSource(), who + " joined team " + str(c, "team") + ".");
                }))))
            .then(literal("king").then(argument("team", StringArgumentType.word()).suggests(TEAMS)
                .then(argument("player", StringArgumentType.word()).suggests(PEOPLE_OR_BOTS).executes(c -> {
                    String pl = str(c, "player");
                    if (!TeamManager.model.setKing(str(c, "team"), pl)) return fail(c.getSource(), "No team " + str(c, "team") + " (or invalid name).");
                    TeamManager.save();
                    return ok(c.getSource(), pl + (BotManager.byName(pl) != null ? " (a bot)" : "") + " is now king of team " + str(c, "team")
                        + ". The whole team protects the king and never attacks it.");
                }))))
            .then(literal("leader").then(argument("team", StringArgumentType.word()).suggests(TEAMS)
                .then(argument("who", StringArgumentType.word()).suggests(PEOPLE_OR_BOTS).executes(c -> {
                    if (!TeamManager.model.setLeader(str(c, "team"), str(c, "who"))) return fail(c.getSource(), "No team " + str(c, "team") + " (or invalid name).");
                    TeamManager.save();
                    return ok(c.getSource(), str(c, "who") + " now leads team " + str(c, "team") + " (real players and bots can lead). Teammates protect the leader and join its fights.");
                }))))
            .then(literal("kit").then(argument("team", StringArgumentType.word()).suggests(TEAMS)
                .then(literal("none").executes(c -> {
                    if (TeamManager.model.get(str(c, "team")) == null) return fail(c.getSource(), "No team " + str(c, "team"));
                    TeamManager.model.setKit(str(c, "team"), null); TeamManager.save();
                    return ok(c.getSource(), "Team " + str(c, "team") + " has no automatic kit any more.");
                }))
                .then(argument("kit", StringArgumentType.word()).suggests(KITS).executes(c -> {
                    if (TeamManager.model.get(str(c, "team")) == null) return fail(c.getSource(), "No team " + str(c, "team"));
                    KitSpec k = KitManager.get(str(c, "kit"));
                    if (k == null) return fail(c.getSource(), "No kit " + str(c, "kit") + ". /pixybot kit create " + str(c, "kit"));
                    TeamManager.model.setKit(str(c, "team"), k.name); TeamManager.save();
                    TeamManager.forgetKitted(str(c, "team"));
                    return ok(c.getSource(), "Team " + str(c, "team") + " uses kit " + k.name + " (current and new bots get it within a second).");
                }))))
            .then(literal("info").then(argument("team", StringArgumentType.word()).suggests(TEAMS).executes(c -> {
                var t = TeamManager.model.get(str(c, "team"));
                if (t == null) return fail(c.getSource(), "No team " + str(c, "team"));
                info(c.getSource(), "Team " + t.name + " | king: " + (t.king == null ? "-" : t.king) + " | leader: " + (t.leader == null ? "-" : t.leader) + " | kit: " + (t.kit == null ? "-" : t.kit)
                    + " | bots: " + t.bots.size());
                info(c.getSource(), "Members: " + (t.bots.isEmpty() ? "-" : String.join(", ", t.bots)));
                List<String> foes = new ArrayList<>();
                for (var o : TeamManager.model.all()) if (o != t && TeamManager.model.atWar(t.name, o.name)) foes.add(o.name);
                return info(c.getSource(), "War: " + (foes.isEmpty() ? "none (" + TeamManager.model.state() + ")" : "at war with " + String.join(", ", foes)));
            })))
            .then(literal("war").then(argument("a", StringArgumentType.word()).suggests(TEAMS)
                .then(argument("b", StringArgumentType.word()).suggests(TEAMS).executes(c -> {
                    if (!TeamManager.model.startWar(str(c, "a"), str(c, "b")))
                        return fail(c.getSource(), "Both teams must exist and be different.");
                    TeamManager.save();
                    int armed = 0;
                    for (PixyBotPlayer b : BotManager.all()) {
                        String n = b.getGameProfile().name();
                        if (!TeamManager.model.atWarAny(n) || !b.isAlive()) continue;
                        b.brain().requestRetarget();
                        if (!b.isHunting()) { b.activate(HunterMode.hornCount()); armed++; }
                    }
                    return ok(c.getSource(), "WAR: " + str(c, "a") + " vs " + str(c, "b") + ". " + armed + " bot(s) armed. End it with /pixybot team stopwar");
                }))))
            .then(literal("stopwar").executes(c -> {
                int n = TeamManager.model.stopWar();
                TeamManager.save();
                int calm = 0;
                for (PixyBotPlayer b : BotManager.all()) {
                    if (b.brain().targetSource() == TargetChooser.Source.WAR && b.isHunting()) { b.deactivate(); calm++; }
                    b.brain().requestRetarget();
                }
                return ok(c.getSource(), n == 0 ? "No war was running." : "Peace restored (" + n + " war(s) ended); " + calm
                    + " war-fighting bot(s) went back to their normal routine. Team loyalty is unchanged.");
            }));
    }

    // =============================================================== KIT
    static ArgumentBuilder<CommandSourceStack, ?> kit() {
        var edit = literal("edit").then(argument("kit", StringArgumentType.word()).suggests(KITS)
            .then(literal("armor").then(argument("material", StringArgumentType.word()).executes(c -> editK(c, k -> k.setArmorSet(str(c, "material"))))))
            .then(literal("piece").then(argument("slot", StringArgumentType.word()).then(argument("material", StringArgumentType.word())
                .executes(c -> editK(c, k -> k.setPiece(str(c, "slot"), str(c, "material")))))))
            .then(literal("tool").then(argument("kind", StringArgumentType.word()).then(argument("material", StringArgumentType.word())
                .executes(c -> editK(c, k -> k.setTool(str(c, "kind"), str(c, "material")))))))
            .then(literal("enchant").then(argument("target", StringArgumentType.word()).then(argument("enchantment", StringArgumentType.word())
                .then(argument("level", IntegerArgumentType.integer(1, 10))
                    .executes(c -> editK(c, k -> k.enchant(str(c, "target"), str(c, "enchantment"), IntegerArgumentType.getInteger(c, "level"))))))))
            .then(literal("clearenchants").then(argument("target", StringArgumentType.word())
                .executes(c -> editK(c, k -> k.clearEnchants(str(c, "target"))))))
            .then(literal("trim").then(argument("target", StringArgumentType.word()).then(argument("pattern", StringArgumentType.word())
                .then(argument("material", StringArgumentType.word())
                    .executes(c -> editK(c, k -> k.trim(str(c, "target"), str(c, "pattern"), str(c, "material"))))))))
            .then(literal("cleartrim").then(argument("target", StringArgumentType.word())
                .executes(c -> editK(c, k -> k.clearTrim(str(c, "target"))))))
            .then(literal("item").then(argument("item", StringArgumentType.word()).then(argument("count", IntegerArgumentType.integer(0, 2304))
                .executes(c -> editK(c, k -> k.setItem(str(c, "item"), IntegerArgumentType.getInteger(c, "count"))))))));

        return literal("kit")
            .then(literal("create").then(argument("name", StringArgumentType.word()).executes(c -> {
                if (!KitSpec.validName(str(c, "name"))) return fail(c.getSource(), "Kit names use letters, digits and _ (max 24).");
                if (KitManager.create(str(c, "name")) == null) return fail(c.getSource(), "A kit named " + str(c, "name") + " already exists.");
                return ok(c.getSource(), "Kit " + str(c, "name") + " created (empty). Edit it with /pixybot kit edit " + str(c, "name") + " armor|piece|tool|enchant|trim|item ...");
            })))
            .then(edit)
            .then(literal("info").then(argument("kit", StringArgumentType.word()).suggests(KITS).executes(c -> {
                KitSpec k = KitManager.get(str(c, "kit"));
                if (k == null) return fail(c.getSource(), "No kit " + str(c, "kit"));
                info(c.getSource(), "Kit " + k.name + ":");
                for (String l : k.describe()) info(c.getSource(), "  " + l);
                return 1;
            })))
            .then(literal("list").executes(c -> {
                if (KitManager.all().isEmpty()) return info(c.getSource(), "No kits. Create one: /pixybot kit create Warrior");
                for (KitSpec k : KitManager.all()) info(c.getSource(), k.name + " (" + k.armor.size() + " armor, " + k.items.size() + " item types)");
                return 1;
            }))
            .then(literal("delete").then(argument("kit", StringArgumentType.word()).suggests(KITS).executes(c ->
                KitManager.delete(str(c, "kit")) ? ok(c.getSource(), "Kit deleted.") : fail(c.getSource(), "No kit " + str(c, "kit")))))
            .then(literal("give").then(argument("kit", StringArgumentType.word()).suggests(KITS)
                .then(argument("team", StringArgumentType.word()).suggests(TEAMS).executes(c -> {
                    KitSpec k = KitManager.get(str(c, "kit"));
                    var t = TeamManager.model.get(str(c, "team"));
                    if (k == null) return fail(c.getSource(), "No kit " + str(c, "kit"));
                    if (t == null) return fail(c.getSource(), "No team " + str(c, "team"));
                    int n = 0, lost = 0;
                    for (PixyBotPlayer b : BotManager.all())
                        if (b.isAlive() && TeamManager.model.allMembers(t).contains(b.getGameProfile().name().toLowerCase(Locale.ROOT))) { lost += KitManager.apply(b, k) > 0 ? 1 : 0; n++; }
                    return ok(c.getSource(), "Kit " + k.name + " given to " + n + " bot(s) of team " + t.name
                        + (lost > 0 ? " (" + lost + " bot(s) had a full inventory: some items did not fit)" : "") + ".");
                }))))
            .then(literal("assign").then(argument("bot", StringArgumentType.word()).suggests(BOTS)
                .then(argument("kit", StringArgumentType.word()).suggests(KITS).executes(c -> {
                    PixyBotPlayer b = BotManager.byName(str(c, "bot"));
                    KitSpec k = KitManager.get(str(c, "kit"));
                    if (b == null) return fail(c.getSource(), "No bot named " + str(c, "bot"));
                    if (k == null) return fail(c.getSource(), "No kit " + str(c, "kit"));
                    int lost = KitManager.apply(b, k);
                    return ok(c.getSource(), "Kit " + k.name + " given to " + b.getGameProfile().name()
                        + (lost > 0 ? " (inventory full: some items did not fit)" : "") + ".");
                }))));
    }

    private interface Edit { String run(KitSpec k); }

    private static int editK(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, Edit e) {
        KitSpec k = KitManager.get(str(c, "kit"));
        if (k == null) return fail(c.getSource(), "No kit " + str(c, "kit") + ". Create it first: /pixybot kit create " + str(c, "kit"));
        String err = e.run(k);
        if (err != null) return fail(c.getSource(), err);
        KitManager.save();
        return ok(c.getSource(), "Kit " + k.name + " updated. (Bots that already have it keep what they have until you give it again.)");
    }

    // =============================================================== TARGETING
    static ArgumentBuilder<CommandSourceStack, ?> targeting() {
        return literal("targeting")
            .then(literal("range")
                .executes(c -> info(c.getSource(), "Hunting range: " + (int) PixyConfig.I.huntRange + " blocks"))
                .then(argument("blocks", DoubleArgumentType.doubleArg(16, 10000)).executes(c -> {
                    PixyConfig.I.huntRange = DoubleArgumentType.getDouble(c, "blocks");
                    PixyConfig.save();
                    for (PixyBotPlayer b : BotManager.all()) b.brain().requestRetarget();
                    return ok(c.getSource(), "Hunting range = " + (int) PixyConfig.I.huntRange + " blocks (saved).");
                })))
            .then(literal("people").then(literal("kill")
                .executes(c -> info(c.getSource(), "Global people targeting is " + (PixyConfig.I.peopleKill ? "ON" : "OFF")
                    + ". Change it: /pixybot targeting people kill on|off"))
                .then(literal("on").executes(c -> setPeople(c.getSource(), true)))
                .then(literal("off").executes(c -> setPeople(c.getSource(), false)))))
            .then(literal("status").executes(c -> {
                info(c.getSource(), "People targeting: " + (PixyConfig.I.peopleKill ? "ON" : "OFF") + " | range " + (int) PixyConfig.I.huntRange
                    + " | war: " + TeamManager.model.state());
                return info(c.getSource(), "Manual assignments: " + TargetBook.describe());
            }))
            .then(literal("clear")
                .executes(c -> clearTargets(c.getSource(), null))
                .then(literal("all").executes(c -> clearTargets(c.getSource(), null)))
                .then(argument("bot", StringArgumentType.word()).suggests(BOTS).executes(c -> clearTargets(c.getSource(), str(c, "bot")))));
    }

    private static int setPeople(CommandSourceStack s, boolean on) {
        PixyConfig.I.peopleKill = on;
        PixyConfig.save();
        for (PixyBotPlayer b : BotManager.all()) b.brain().requestRetarget();
        return ok(s, "Global people targeting " + (on ? "ON: bots spread over all eligible players inside " + (int) PixyConfig.I.huntRange + " blocks."
            : "OFF: Stage 9 behaviour (nearest player). Manual 'add targeting' and team wars still work."));
    }

    private static int clearTargets(CommandSourceStack s, String bot) {
        if (bot == null) TargetBook.clearAll(); else TargetBook.clear(bot);
        for (PixyBotPlayer b : BotManager.all()) if (bot == null || b.getGameProfile().name().equalsIgnoreCase(bot)) b.brain().requestRetarget();
        return ok(s, "Manual targeting cleared" + (bot == null ? " for all bots." : " for " + bot + "."));
    }

    /** /pixybot add targeting <target-player> <attacker-bot|all>   (player FIRST, bot SECOND) */
    static ArgumentBuilder<CommandSourceStack, ?> addTargeting() {
        return literal("add").then(literal("targeting")
            .then(argument("player", StringArgumentType.word()).suggests(PLAYERS)
                .then(literal("all").executes(c -> addTarget(c.getSource(), str(c, "player"), null)))
                .then(argument("bot", StringArgumentType.word()).suggests(BOTS).executes(c -> addTarget(c.getSource(), str(c, "player"), str(c, "bot"))))));
    }

    private static int addTarget(CommandSourceStack s, String player, String bot) {
        ServerPlayer p = s.getServer().getPlayerList().getPlayerByName(player);
        if (p == null) return fail(s, "Player " + player + " is not online. Usage: /pixybot add targeting <player-to-attack> <bot>");
        if (BotManager.isBot(p)) return fail(s, player + " is a bot. The first name must be the real player to attack, the second the bot that attacks. "
            + "(Example: /pixybot add targeting Dev Arise)");
        List<PixyBotPlayer> who = new ArrayList<>();
        if (bot == null) { who.addAll(BotManager.all()); TargetBook.assignAll(p.getGameProfile().name()); }
        else {
            PixyBotPlayer b = BotManager.byName(bot);
            if (b == null) return fail(s, "No bot named " + bot + ". The first name must be the player, the second the bot (e.g. /pixybot add targeting Dev Arise).");
            who.add(b);
            TargetBook.assign(b.getGameProfile().name(), p.getGameProfile().name());
        }
        int n = 0, loyal = 0;
        for (PixyBotPlayer b : who) {
            if (!b.isAlive()) continue;
            if (!TeamManager.mayTarget(b, p)) { loyal++; continue; }          // a bot never attacks its own team's king / members
            b.brain().requestRetarget();
            if (!b.isHunting()) b.activate(HunterMode.hornCount());
            n++;
        }
        final int cnt = n, ly = loyal;
        return ok(s, (bot == null ? "All bots" : bot) + " now target " + p.getGameProfile().name() + " (" + cnt + " bot(s) attacking"
            + (ly > 0 ? ", " + ly + " skipped: same team as the player" : "") + "). Stop with /pixybot targeting clear.");
    }

    // =============================================================== GOD HORN
    static ArgumentBuilder<CommandSourceStack, ?> godhorn() {
        return literal("godhorn")
            .then(literal("activate").executes(c -> {
                int n = GodHorn.activate(null, null);
                return n > 0 ? 1 : fail(c.getSource(), "Nothing to activate (no waiting bots, or activated less than 5 seconds ago).");
            }))
            .then(literal("info").executes(c -> info(c.getSource(), PixyConfig.I.godHornAnyGoatHorn
                ? "God Horn = EVERY goat horn."
                : "God Horn = a goat horn renamed (anvil) to \"" + PixyConfig.I.godHornName + "\".")))
            .then(literal("name").then(argument("name", StringArgumentType.greedyString()).executes(c -> {
                PixyConfig.I.godHornName = str(c, "name").trim();
                PixyConfig.save();
                return ok(c.getSource(), "God Horn name = \"" + PixyConfig.I.godHornName + "\"");
            })))
            .then(literal("anygoat")
                .then(literal("on").executes(c -> { PixyConfig.I.godHornAnyGoatHorn = true; PixyConfig.save(); return ok(c.getSource(), "Every goat horn is now a God Horn."); }))
                .then(literal("off").executes(c -> { PixyConfig.I.godHornAnyGoatHorn = false; PixyConfig.save(); return ok(c.getSource(), "Only the renamed horn is the God Horn."); })));
    }

    // =============================================================== DUEL / FIGHT
    /** /pixybot duel <a> <b>   (also /pixybot fight <a> <b>)   |   duel stop [name|all]   |   duel list */
    static ArgumentBuilder<CommandSourceStack, ?> duel(String word) {
        return literal(word)
            .then(literal("stop")
                .executes(c -> stopDuels(c.getSource(), null))
                .then(literal("all").executes(c -> stopDuels(c.getSource(), null)))
                .then(argument("name", StringArgumentType.word()).suggests(PEOPLE_OR_BOTS).executes(c -> stopDuels(c.getSource(), str(c, "name")))))
            .then(argument("a", StringArgumentType.word()).suggests(PEOPLE_OR_BOTS)
                .then(argument("b", StringArgumentType.word()).suggests(PEOPLE_OR_BOTS).executes(c -> {
                    var pl = c.getSource().getServer().getPlayerList();
                    ServerPlayer a = pl.getPlayerByName(str(c, "a")), b = pl.getPlayerByName(str(c, "b"));
                    if (a == null) return fail(c.getSource(), "'" + str(c, "a") + "' is not online / not a bot.");
                    if (b == null) return fail(c.getSource(), "'" + str(c, "b") + "' is not online / not a bot.");
                    String err = DuelBook.start(a, b);
                    if (err != null) return fail(c.getSource(), err);
                    return ok(c.getSource(), "DUEL: " + a.getGameProfile().name() + " vs " + b.getGameProfile().name()
                        + ". Nobody else joins. End it with /pixybot " + word + " stop");
                })));
    }

    private static int stopDuels(CommandSourceStack s, String name) {
        int n;
        if (name == null) n = DuelBook.endAll(); else n = DuelBook.end(name).size();
        return ok(s, n == 0 ? "No duel was running." : "Duel(s) ended.");
    }

    // =============================================================== TRACK
    /** /pixybot track <player> [bot|all]   |   track stop [bot|all]   |   track status */
    static ArgumentBuilder<CommandSourceStack, ?> track() {
        return literal("track")
            .then(literal("stop")
                .executes(c -> stopTrack(c.getSource(), null))
                .then(literal("all").executes(c -> stopTrack(c.getSource(), null)))
                .then(argument("bot", StringArgumentType.word()).suggests(BOTS).executes(c -> stopTrack(c.getSource(), str(c, "bot")))))
            .then(literal("status").executes(c -> info(c.getSource(), "Tracking: " + TrackBook.describe())))
            .then(argument("player", StringArgumentType.word()).suggests(PLAYERS)
                .executes(c -> startTrack(c.getSource(), str(c, "player"), null))
                .then(literal("all").executes(c -> startTrack(c.getSource(), str(c, "player"), null)))
                .then(argument("bot", StringArgumentType.word()).suggests(BOTS).executes(c -> startTrack(c.getSource(), str(c, "player"), str(c, "bot")))));
    }

    private static int startTrack(CommandSourceStack s, String player, String bot) {
        ServerPlayer p = s.getServer().getPlayerList().getPlayerByName(player);
        if (p == null) return fail(s, "Player " + player + " is not online. Usage: /pixybot track <player> [bot|all]");
        if (BotManager.isBot(p)) return fail(s, player + " is a bot. Track hunts a real player (use /pixybot duel for bot vs bot).");
        List<PixyBotPlayer> who = new ArrayList<>();
        if (bot == null) who.addAll(BotManager.all());
        else { PixyBotPlayer b = BotManager.byName(bot); if (b == null) return fail(s, "No bot named " + bot); who.add(b); }
        int[] skipped = {0};
        int n = TrackBook.start(p, who, skipped);
        if (n == 0) return fail(s, "Nobody started tracking" + (skipped[0] > 0 ? " (" + skipped[0] + " are on " + p.getGameProfile().name() + "'s team)" : " (no bots)") + ".");
        final int cnt = n, sk = skipped[0];
        return ok(s, cnt + " bot(s) now TRACK " + p.getGameProfile().name() + ": they go to his current position, spread out and surround him"
            + (sk > 0 ? " (" + sk + " skipped: same team)" : "") + ". Stop with /pixybot track stop");
    }

    private static int stopTrack(CommandSourceStack s, String bot) {
        int n = TrackBook.stop(bot);
        return ok(s, n == 0 ? "Nobody was tracking." : "Tracking stopped for " + n + " bot(s).");
    }

    // =============================================================== PVP DIFFICULTY
    private static final SuggestionProvider<CommandSourceStack> LEVELS = (c, b) ->
        SharedSuggestionProvider.suggest(List.of("extreme", "higher", "medium"), b);

    /** /pixybot pvp <extreme|higher|medium|1|2|3> [bot]   |   pvp reset   |   pvp status [bot] */
    static ArgumentBuilder<CommandSourceStack, ?> pvp() {
        return literal("pvp")
            .then(literal("reset").executes(c -> {
                PixyConfig.I.pvpDifficulty = PvpSkill.DEFAULT.name();
                PixyConfig.save();
                for (PixyBotPlayer b : BotManager.all()) b.brain().setSkillOverride(null);
                return ok(c.getSource(), "PvP difficulty reset: every bot is MEDIUM again.");
            }))
            .then(literal("status")
                .executes(c -> {
                    int ex = 0, hi = 0, me = 0;
                    for (PixyBotPlayer b : BotManager.all()) switch (b.brain().skill()) { case EXTREME -> ex++; case HIGHER -> hi++; default -> me++; }
                    return info(c.getSource(), "Default PvP difficulty: " + PixyConfig.I.pvpDifficulty + " | bots now: EXTREME " + ex + ", HIGHER " + hi + ", MEDIUM " + me);
                })
                .then(argument("bot", StringArgumentType.word()).suggests(BOTS).executes(c -> {
                    PixyBotPlayer b = BotManager.byName(str(c, "bot"));
                    if (b == null) return fail(c.getSource(), "No bot named " + str(c, "bot"));
                    return info(c.getSource(), b.getGameProfile().name() + ": " + b.brain().skill() + (b.brain().skillOverride() == null ? " (default)" : " (set for this bot)"));
                })))
            .then(argument("level", StringArgumentType.word()).suggests(LEVELS)
                .executes(c -> {
                    if (!PvpSkill.isValid(str(c, "level"))) return fail(c.getSource(), "Level must be extreme, higher or medium (or 1, 2, 3).");
                    PvpSkill s = PvpSkill.parse(str(c, "level"));
                    PixyConfig.I.pvpDifficulty = s.name();
                    PixyConfig.save();
                    for (PixyBotPlayer b : BotManager.all()) b.brain().setSkillOverride(null);     // everyone follows the new default
                    return ok(c.getSource(), "PvP difficulty for ALL bots (and new ones) = " + s + " (level " + s.level() + "). Saved.");
                })
                .then(argument("bot", StringArgumentType.word()).suggests(BOTS).executes(c -> {
                    if (!PvpSkill.isValid(str(c, "level"))) return fail(c.getSource(), "Level must be extreme, higher or medium (or 1, 2, 3).");
                    PixyBotPlayer b = BotManager.byName(str(c, "bot"));
                    if (b == null) return fail(c.getSource(), "No bot named " + str(c, "bot"));
                    PvpSkill s = PvpSkill.parse(str(c, "level"));
                    b.brain().setSkillOverride(s);
                    return ok(c.getSource(), b.getGameProfile().name() + " now fights at " + s + " (level " + s.level() + "). Only this bot.");
                })));
    }
}
