package com.ygoacademy;

import java.util.ArrayList;
import java.time.YearMonth;
import com.ygoacademy.logic.Tournament;
import com.ygoacademy.logic.Reward;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.ygoacademy.logic.AcademyState;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Gift;
import com.ygoacademy.logic.Period;
import com.ygoacademy.logic.Points;
import com.ygoacademy.logic.Roster;
import com.ygocraft.mod.api.YgoApi;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

import static net.minecraft.commands.Commands.LEVEL_GAMEMASTERS;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.hasPermission;
import static net.minecraft.commands.Commands.literal;

/** {@code /academie …} : liste complète dans le README. L'écran de l'académie envoie ces mêmes commandes. */
public final class AcademyCommands {
    private AcademyCommands() {}

    interface Action { Component run(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException; }

    /** Cible d'un don ou de points : un joueur connu (connecté ou non), un dortoir entier, ou tous les joueurs connus (ni l'un ni l'autre). */
    record Target(UUID player, Dorm dorm, Component name) {
        List<UUID> players() { return player != null ? List.of(player) : dorm != null ? state().roster.members(dorm) : List.copyOf(state().roster.known()); }
        boolean everyone() { return player == null && dorm == null; }
    }
    private interface TargetReader { Target read(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException; }

    static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> dispatcher.register(root()));
    }

    private static AcademyState state() { return AcademyStore.state(); }

    private static LiteralArgumentBuilder<CommandSourceStack> root() {
        var ranking = literal("classement").executes(ctx -> showRanking(ctx, Period.TOTAL));
        for (Period p : Period.values()) ranking.then(literal(p.command()).executes(ctx -> showRanking(ctx, p)));
        return literal("academie").executes(ctx -> showRanking(ctx, Period.TOTAL))
                .then(ranking)
                .then(dorm())
                .then(team())
                .then(points())
                .then(admin("argent").then(money("donner", 1)).then(money("retirer", -1)))
                .then(admin("carte").then(literal("donner").then(cardTarget("joueur")).then(cardTarget("dortoir")).then(cardTarget("tous"))))
                .then(admin("booster").then(literal("donner").then(boosterTarget("joueur")).then(boosterTarget("dortoir")).then(boosterTarget("tous"))))
                .then(TournamentCommands.root())
                .then(hologram())
                .then(literal("palmares").executes(ctx -> run(ctx, c -> Holograms.champions())))
                .then(admin("saison")
                        .then(literal("activer").executes(ctx -> run(ctx, c -> {
                            if (state().season == null) state().season = YearMonth.from(AcademyStore.today());
                            AcademyStore.changed();
                            return tr("season.on");
                        })))
                        .then(literal("arreter").executes(ctx -> run(ctx, c -> {
                            state().season = null;
                            AcademyStore.changed();
                            return tr("season.off");
                        })))
                        .then(literal("recompenses").then(argument("liste", StringArgumentType.greedyString()).executes(ctx -> run(ctx, c -> {
                            List<Reward> rewards = new ArrayList<>();
                            try {
                                for (var e : JsonParser.parseString(StringArgumentType.getString(c, "liste")).getAsJsonArray()) {
                                    Reward r = Reward.fromJson(e.getAsJsonObject());
                                    if (r.kind() == Reward.Kind.POINTS || rewards.size() >= Tournament.MAX_REWARDS) throw new IllegalArgumentException();
                                    TournamentCommands.checkRef(r);
                                    rewards.add(r);
                                }
                            } catch (RuntimeException e) {
                                throw error("tournament.error.draft");
                            }
                            state().seasonRewards.clear();
                            state().seasonRewards.addAll(rewards);
                            AcademyStore.changed();
                            return tr("season.rewards_saved", rewards.size());
                        })))))
                .then(admin("recharger").executes(ctx -> run(ctx, c -> {
                    if (!AcademyConfig.load()) throw error("config.error");
                    AcademyStore.changed();
                    return tr("config.reloaded");
                })));
    }

    // ------------------------------------------------------------------ équipes et dortoirs

    private static Component distribute(CommandContext<CommandSourceStack> ctx) {
        Teams.distribute(ctx.getSource().getServer());
        Roster r = state().roster;
        return tr("team.distributed", r.size(Dorm.RED), r.size(Dorm.YELLOW), r.size(Dorm.BLUE));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> dorm() {
        var set = admin("set");
        for (Dorm d : Dorm.values()) set.then(literal(d.command()).executes(ctx -> run(ctx, c -> {
            state().dormPlaces.put(d, Dorms.placeOf(c.getSource().getPlayerOrException()));
            AcademyStore.changed();
            return tr("dorm.set", Teams.name(d));
        })));
        return literal("dortoir").then(set).executes(ctx -> run(ctx, c -> {
            Component error = Dorms.teleportHome(c.getSource().getPlayerOrException());
            if (error != null) throw new SimpleCommandExceptionType(error).create();
            return tr("dorm.welcome");
        }));
    }

    /** Seul moyen de changer quelqu'un d'équipe : réservé aux opérateurs. */
    private static LiteralArgumentBuilder<CommandSourceStack> team() {
        var team = admin("team");
        var list = literal("liste").executes(ctx -> run(ctx, c -> members(Dorm.values())));
        for (Dorm d : Dorm.values()) {
            team.then(literal(d.team()).then(player().executes(ctx -> run(ctx, c -> {
                Target t = readPlayer(c);
                state().roster.assign(t.player(), d);
                Teams.changed(c.getSource().getServer());
                return tr("team.assigned", t.name(), Teams.name(d));
            }))));
            list.then(literal(d.team()).executes(ctx -> run(ctx, c -> members(d))));
        }
        return team
                .then(literal("repartir").executes(ctx -> run(ctx, c -> {
                    boolean teams = Stream.of(Dorm.values()).anyMatch(d -> state().roster.size(d) > 0);
                    return teams ? tr("team.confirm_distribute") : distribute(c);
                })).then(literal("confirmer").executes(ctx -> run(ctx, AcademyCommands::distribute))))
                .then(literal("retirer").then(player().executes(ctx -> run(ctx, c -> {
                    Target t = readPlayer(c);
                    if (!state().roster.remove(t.player())) throw error("error.player_without_team", t.name());
                    Teams.changed(c.getSource().getServer());
                    return tr("team.removed", t.name());
                }))))
                .then(list)
                .then(literal("reinitialiser").executes(ctx -> run(ctx, c -> tr("team.confirm_reset")))
                        .then(literal("confirmer").executes(ctx -> run(ctx, c -> {
                            state().roster.reset();
                            Teams.changed(c.getSource().getServer());
                            return tr("team.reset");
                        }))));
    }

    private static Component members(Dorm... dorms) {
        var out = Component.empty();
        for (Dorm d : dorms) {
            List<String> names = state().roster.members(d).stream().map(state().roster::name).toList();
            if (!out.getSiblings().isEmpty()) out.append("\n");
            out.append(tr("team.members", Teams.name(d), names.size(), names.isEmpty() ? "—" : String.join(", ", names)));
        }
        return out;
    }

    // ------------------------------------------------------------------ argent, cartes et points

    private static LiteralArgumentBuilder<CommandSourceStack> money(String word, int sign) {
        return literal(word)
                .then(literal("joueur").then(player().then(moneyAmount(sign, AcademyCommands::readPlayer))))
                .then(literal("dortoir").then(dormWord().then(moneyAmount(sign, AcademyCommands::readDorm))))
                .then(literal("tous").then(moneyAmount(sign, AcademyCommands::readAll)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Long> moneyAmount(int sign, TargetReader reader) {
        return argument("montant", LongArgumentType.longArg(1, Points.MAX)).suggests(examples("100", "500", "1000", "5000")).executes(ctx -> run(ctx, c -> {
            Target t = reader.read(c);
            long amount = LongArgumentType.getLong(c, "montant");
            Gifts.send(c.getSource().getServer(), t.players().stream().map(u -> Gift.money(u, sign * amount)).toList());
            return sent(sign > 0 ? "gift.money_sent" : "gift.money_removed", Holograms.number(amount), t);
        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> cardTarget(String word) {
        TargetReader reader = reader(word);
        var chosen = argument("nombre", IntegerArgumentType.integer(1, 99)).suggests(examples("1", "2", "3", "5", "10"))
                .then(argument("carte", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> { AcademyNet.searchCards(b.getRemaining()).limit(30).forEach(c -> b.suggest(c.name())); return b.buildFuture(); })
                        .executes(ctx -> run(ctx, c -> {
                            Target t = reader.read(c);
                            int count = IntegerArgumentType.getInteger(c, "nombre");
                            var card = AcademyNet.exactCard(StringArgumentType.getString(c, "carte").strip());
                            if (card.isEmpty()) throw error("error.unknown_card");
                            Gifts.send(c.getSource().getServer(), t.players().stream().map(u -> Gift.card(u, card.getFirst().art(), count)).toList());
                            return sent("gift.card_sent", count + " × " + card.getFirst().name(), t);
                        })));
        return withTarget(word, chosen);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> boosterTarget(String word) {
        TargetReader reader = reader(word);
        var chosen = argument("nombre", IntegerArgumentType.integer(1, 99)).suggests(examples("1", "2", "3", "5", "10"))
                .then(argument("extension", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> {
                            String typed = b.getRemainingLowerCase();
                            for (var d : YgoApi.get().giveableBoosters())
                                if ((d.id() + " " + d.name()).toLowerCase(Locale.ROOT).contains(typed)) b.suggest(d.id(), Component.literal(d.name()));
                            return b.buildFuture();
                        })
                        .executes(ctx -> run(ctx, c -> {
                            Target t = reader.read(c);
                            int count = IntegerArgumentType.getInteger(c, "nombre");
                            var booster = Gifts.booster(StringArgumentType.getString(c, "extension").strip()).orElse(null);
                            if (booster == null) throw error("error.unknown_set");
                            Gifts.send(c.getSource().getServer(), t.players().stream().map(u -> Gift.booster(u, booster.id(), count)).toList());
                            return sent("gift.booster_sent", count + " × " + booster.name(), t);
                        })));
        return withTarget(word, chosen);
    }

    private static TargetReader reader(String word) {
        return word.equals("joueur") ? AcademyCommands::readPlayer : word.equals("dortoir") ? AcademyCommands::readDorm : AcademyCommands::readAll;
    }

    /** « joueur <pseudo> … », « dortoir <nom> … » ou « tous … ». */
    private static LiteralArgumentBuilder<CommandSourceStack> withTarget(String word, com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> rest) {
        return word.equals("tous") ? literal(word).then(rest) : literal(word).then((word.equals("joueur") ? player() : dormWord()).then(rest));
    }

    private static Component sent(String key, String what, Target t) throws CommandSyntaxException {
        if (t.players().isEmpty()) throw error("error.empty_dorm", t.name());
        return tr(key, what, t.name());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> points() {
        var reset = literal("reinitialiser");
        for (Period p : Period.values()) reset.then(literal(p.command())
                .executes(ctx -> run(ctx, c -> tr("points.confirm_reset", p.command())))
                .then(literal("confirmer").executes(ctx -> run(ctx, c -> {
                    state().points.clear(p);
                    AcademyStore.changed();
                    return tr("points.reset", Component.translatable(p.translationKey()));
                }))));
        var set = literal("fixer");
        for (String word : TARGETS) {
            TargetReader reader = reader(word);
            var value = argument("points", LongArgumentType.longArg(-Points.MAX, Points.MAX)).suggests(examples("0", "100", "500", "1000")).executes(ctx -> run(ctx, c -> setPoints(c, reader, Period.TOTAL)));
            for (Period p : Period.values()) value.then(literal(p.command()).executes(ctx -> run(ctx, c -> setPoints(c, reader, p))));
            set.then(withTarget(word, value));
        }
        return admin("points").then(addPoints("donner", 1)).then(addPoints("retirer", -1)).then(set).then(reset);
    }

    private static final List<String> TARGETS = List.of("joueur", "dortoir", "tous");

    private static LiteralArgumentBuilder<CommandSourceStack> addPoints(String word, int sign) {
        var out = literal(word);
        for (String target : TARGETS) {
            TargetReader reader = reader(target);
            out.then(withTarget(target, argument("points", LongArgumentType.longArg(1, Points.MAX)).suggests(examples("10", "50", "100", "500")).executes(ctx -> run(ctx, c -> {
                Target t = reader.read(c);
                long amount = LongArgumentType.getLong(c, "points");
                String key = sign > 0 ? "points.given" : "points.taken";
                if (t.everyone()) {                                  // chacun, au compte de son dortoir
                    for (UUID p : t.players()) state().roster.dormOf(p).ifPresent(d -> state().points.add(d, p, sign * amount));
                    AcademyStore.changed();
                    return tr(key + "_all", Holograms.number(amount));
                }
                state().points.add(dormOf(t), t.player() == null ? Points.DORM_ITSELF : t.player(), sign * amount);
                AcademyStore.changed();
                return tr(key, Holograms.number(amount), t.name(), Teams.name(dormOf(t)));
            }))));
        }
        return out;
    }

    private static Component setPoints(CommandContext<CommandSourceStack> c, TargetReader reader, Period period) throws CommandSyntaxException {
        Target t = reader.read(c);
        long value = LongArgumentType.getLong(c, "points");
        if (t.everyone()) for (UUID p : t.players()) state().roster.dormOf(p).ifPresent(d -> state().points.setPlayer(period, d, p, value));
        else if (t.player() == null) state().points.setDorm(period, t.dorm(), value);
        else state().points.setPlayer(period, dormOf(t), t.player(), value);
        AcademyStore.changed();
        return tr("points.set", t.name(), Holograms.number(value), Component.translatable(period.translationKey()));
    }

    private static Dorm dormOf(Target t) throws CommandSyntaxException {
        if (t.dorm() == null) throw error("error.player_without_team", t.name());
        return t.dorm();
    }

    private static int showRanking(CommandContext<CommandSourceStack> ctx, Period period) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null || !AcademyNet.open(player, period.name())) ctx.getSource().sendSuccess(() -> Holograms.text(period), false);
        return 1;
    }

    // ------------------------------------------------------------------ hologrammes

    private static LiteralArgumentBuilder<CommandSourceStack> hologram() {
        var create = literal("creer");
        for (Period p : Period.values()) create.then(literal(p.command()).executes(ctx -> run(ctx, c -> {
            var h = state().addHologram(p, Dorms.placeOf(c.getSource().getPlayerOrException()));
            hologramsChanged(c);
            return tr("hologram.created", h.id(), Component.translatable(p.translationKey()));
        })));
        create.then(literal("champions").executes(ctx -> run(ctx, c -> {
            var h = state().addHologram(null, Dorms.placeOf(c.getSource().getPlayerOrException()));
            hologramsChanged(c);
            return tr("hologram.created", h.id(), Component.translatable("ygoacademy.period.champions"));
        })));
        return admin("hologramme").then(create)
                .then(literal("lister").executes(ctx -> run(ctx, c -> {
                    if (state().holograms.isEmpty()) return tr("hologram.none");
                    var out = Component.empty();
                    state().holograms.values().forEach(h -> out.append(out.getSiblings().isEmpty() ? "" : "\n")
                            .append(tr("hologram.line", h.id(), Component.translatable(AcademyNet.holoKey(h)), AcademyNet.where(h))));
                    return out;
                })))
                .then(literal("deplacer").then(hologramId().executes(ctx -> run(ctx, c -> {
                    var h = readHologram(c);
                    state().holograms.put(h.id(), new AcademyState.Hologram(h.id(), h.period(), Dorms.placeOf(c.getSource().getPlayerOrException())));
                    hologramsChanged(c);
                    return tr("hologram.moved", h.id());
                }))))
                .then(literal("supprimer").then(hologramId().executes(ctx -> run(ctx, c -> {
                    var h = readHologram(c);
                    state().holograms.remove(h.id());
                    hologramsChanged(c);
                    return tr("hologram.deleted", h.id());
                }))));
    }

    private static void hologramsChanged(CommandContext<CommandSourceStack> c) {
        AcademyStore.changed();
        Holograms.update(c.getSource().getServer());
    }

    private static RequiredArgumentBuilder<CommandSourceStack, Integer> hologramId() {
        return argument("numero", IntegerArgumentType.integer(1))
                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(state().holograms.keySet().stream().map(String::valueOf), b));
    }

    private static AcademyState.Hologram readHologram(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var h = state().holograms.get(IntegerArgumentType.getInteger(c, "numero"));
        if (h == null) throw error("hologram.error.unknown");
        return h;
    }

    // ------------------------------------------------------------------ aides

    static LiteralArgumentBuilder<CommandSourceStack> admin(String word) { return literal(word).requires(hasPermission(LEVEL_GAMEMASTERS)); }

    /** Valeurs courantes proposées ; on peut en taper une autre. */
    private static SuggestionProvider<CommandSourceStack> examples(String... values) { return (ctx, b) -> SharedSuggestionProvider.suggest(values, b); }

    static RequiredArgumentBuilder<CommandSourceStack, String> player() {
        return argument("joueur", StringArgumentType.word()).suggests((ctx, b) -> SharedSuggestionProvider.suggest(state().roster.knownNames(), b));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> dormWord() {
        return argument("dortoir", StringArgumentType.word()).suggests((ctx, b) -> SharedSuggestionProvider.suggest(Stream.of(Dorm.values()).map(Dorm::command), b));
    }

    static Target readPlayer(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "joueur");
        UUID id = state().roster.findByName(name).orElse(null);
        if (id == null) throw error("error.unknown_player", name);
        return new Target(id, state().roster.dormOf(id).orElse(null), Component.literal(state().roster.name(id)));
    }

    private static Target readDorm(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Dorm d = Dorm.byCommand(StringArgumentType.getString(c, "dortoir")).orElse(null);
        if (d == null) throw error("error.unknown_dorm");
        return new Target(null, d, Teams.name(d));
    }

    private static Target readAll(CommandContext<CommandSourceStack> c) { return new Target(null, null, tr("everyone")); }

    static Component tr(String key, Object... args) { return Component.translatable("ygoacademy." + key, args); }

    static CommandSyntaxException error(String key, Object... args) { return new SimpleCommandExceptionType(tr(key, args)).create(); }

    static int run(CommandContext<CommandSourceStack> ctx, Action action) throws CommandSyntaxException {
        Component done = action.run(ctx);
        ctx.getSource().sendSuccess(() -> done, false);
        return 1;
    }
}
