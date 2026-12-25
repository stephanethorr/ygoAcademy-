package com.ygoacademy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.ygocraft.core.deck.Deck;
import com.ygoacademy.logic.Reward;
import com.ygoacademy.logic.Rules;
import com.ygoacademy.logic.Schedule;
import com.ygoacademy.logic.Tournament;
import com.ygocraft.mod.api.YgoApi;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static com.ygoacademy.AcademyCommands.admin;
import static com.ygoacademy.AcademyCommands.error;
import static com.ygoacademy.AcademyCommands.player;
import static com.ygoacademy.AcademyCommands.readPlayer;
import static com.ygoacademy.AcademyCommands.run;
import static com.ygoacademy.AcademyCommands.tr;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** {@code /academie tournoi …}. « creer » et « regles enregistrer » reçoivent le JSON préparé par l'écran de création. */
final class TournamentCommands {
    private TournamentCommands() {}

    private static final int MAX_PRESETS = 50;

    /** Les decks enregistrés du joueur, et de lui seul. */
    static List<Deck> ownDecks(ServerPlayer player) {
        var profile = YgoApi.get().onlineProfile(player.getUUID()).orElse(null);
        if (profile == null) return List.of();
        profile.lock().lock();
        try {
            return List.copyOf(profile.decks().values());
        } finally { profile.lock().unlock(); }
    }

    /** Choisit le deck actif, par son identifiant (l'écran) ou son nom (le chat). */
    private static Component useDeck(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        String wanted = StringArgumentType.getString(ctx, "deck");
        List<Deck> decks = ownDecks(player);
        Deck deck = decks.stream().filter(d -> d.id().equals(wanted)).findFirst()
                .or(() -> decks.stream().filter(d -> d.name().equalsIgnoreCase(wanted)).findFirst())
                .orElseThrow(() -> new SimpleCommandExceptionType(Component.translatable("ygocraft.deck.error.unknown")).create());
        String problem = YgoApi.get().setActiveDeck(player.getUUID(), deck.id());
        if (problem != null) throw new SimpleCommandExceptionType(Component.translatable(problem)).create();
        return tr("tournament.deck_chosen", deck.name());
    }

    static LiteralArgumentBuilder<CommandSourceStack> root() {
        return literal("tournoi").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayer();
                    if (p != null && AcademyNet.open(p, AcademyNet.OPEN_TOURNAMENT)) return 1;
                    return run(ctx, c -> Component.literal(tournament().name()));
                })
                .then(literal("inscription").executes(ctx -> run(ctx, c -> {
                    UUID id = c.getSource().getPlayerOrException().getUUID();
                    Tournament t = tournament();
                    if (t.started()) throw error("tournament.error.started");
                    Component problem = Tournaments.deckProblem(t.rules(), id);
                    if (problem != null) throw new SimpleCommandExceptionType(problem).create();
                    if (!t.register(id)) throw error("tournament.error.already_registered");
                    AcademyStore.changed();
                    return tr("tournament.registered", t.name());
                })))
                .then(literal("desinscription").executes(ctx -> run(ctx, c -> {
                    if (!tournament().unregister(c.getSource().getPlayerOrException().getUUID())) throw error("tournament.error.not_registered");
                    AcademyStore.changed();
                    return tr("tournament.unregistered");
                })))
                .then(literal("equipe").then(entrant().executes(ctx -> run(ctx, c -> team(c)))))
                .then(literal("deck").then(argument("deck", StringArgumentType.greedyString())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(ownDecks(ctx.getSource().getPlayerOrException()).stream().map(Deck::name), b))
                        .executes(ctx -> run(ctx, TournamentCommands::useDeck))))
                .then(literal("abandonner").executes(ctx -> run(ctx, c -> forfeit(c.getSource().getPlayerOrException().getUUID()))))
                .then(literal("aller").executes(ctx -> run(ctx, c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    if (!tournament().players().contains(p.getUUID())) throw error("tournament.error.not_registered");
                    return result(Arena.bring(p), "arena.arrived");
                })))
                .then(literal("regarder").then(player()
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(Tournaments.watchable(), b))
                        .executes(ctx -> {                              // réussite : YGOCraft ouvre l'écran : rien à dire
                            Component problem = Tournaments.watch(ctx.getSource().getPlayerOrException(), readPlayer(ctx).player());
                            if (problem != null) throw new SimpleCommandExceptionType(problem).create();
                            return 1;
                        })))
                .then(literal("retour").executes(ctx -> run(ctx, c -> result(Arena.back(c.getSource().getPlayerOrException()), "arena.returned"))))
                .then(admin("set").executes(ctx -> run(ctx, c -> {
                    AcademyStore.state().arena = Dorms.placeOf(c.getSource().getPlayerOrException());
                    AcademyStore.changed();
                    return tr("arena.set");
                })))
                .then(admin("rassembler").executes(ctx -> run(ctx, c -> {
                    if (AcademyStore.state().arena == null) throw error("arena.error.not_set");
                    return tr("arena.gathered", Arena.gather(c.getSource().getServer(), tournament()));
                })))
                .then(admin("creer").then(argument("tournoi", StringArgumentType.greedyString()).executes(ctx -> run(ctx, TournamentCommands::create))))
                .then(admin("programmer").then(argument("tournoi", StringArgumentType.greedyString()).executes(ctx -> run(ctx, TournamentCommands::schedule))))
                .then(admin("programme").then(literal("supprimer").then(argument("numero", IntegerArgumentType.integer(1))
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(AcademyStore.state().schedules.keySet().stream().map(String::valueOf), b))
                        .executes(ctx -> run(ctx, c -> {
                            if (AcademyStore.state().schedules.remove(IntegerArgumentType.getInteger(c, "numero")) == null) throw error("schedule.error.unknown");
                            AcademyStore.changed();
                            return tr("schedule.deleted");
                        })))))
                .then(admin("lancer").executes(ctx -> run(ctx, c -> {
                    Tournament t = tournament();
                    if (t.started()) throw error("tournament.error.started");
                    if (t.players().size() < t.minPlayers()) throw error("tournament.error.too_few", t.minPlayers());
                    Tournaments.begin(t);
                    return tr("tournament.launched");
                })))
                .then(admin("gagnant").then(entrant().executes(ctx -> run(ctx, c -> {
                    var target = readPlayer(c);
                    Tournament t = running();
                    if (t.pardon(target.player())) {
                        AcademyStore.changed();
                        return tr("tournament.pardoned", target.name());
                    }
                    if (!t.players().contains(target.player())) throw error("tournament.error.not_registered");
                    var m = t.correctable(target.player()).filter(x -> x.a() != null && x.b() != null).orElseThrow(() -> error("tournament.error.no_match", target.name()));
                    Tournaments.change(() -> t.setWinner(m, target.player()));
                    return tr("tournament.winner_set", target.name());
                }))))
                .then(admin("forfait").then(entrant().executes(ctx -> run(ctx, c -> forfeit(readPlayer(c).player())))))
                .then(admin("annuler").executes(ctx -> run(ctx, c -> tr("tournament.confirm_cancel")))
                        .then(literal("confirmer").executes(ctx -> run(ctx, c -> {
                            Component done = tr("tournament.cancelled", tournament().name());
                            AcademyStore.state().tournament = null;
                            Tournaments.stopDuels();
                            AcademyStore.changed();
                            c.getSource().getServer().getPlayerList().getPlayers().forEach(Arena::offerReturn);
                            return done;
                        }))))
                .then(admin("regles")
                        .then(literal("enregistrer").then(argument("regles", StringArgumentType.greedyString()).executes(ctx -> run(ctx, c -> {
                            var presets = AcademyStore.state().presets;
                            try {
                                JsonObject o = json(c, "regles");
                                String name = o.get("name").getAsString().strip();
                                Rules rules = Rules.fromJson(o.getAsJsonObject("rules"));
                                if (name.isEmpty() || name.length() > Tournament.MAX_NAME || presets.size() >= MAX_PRESETS && !presets.containsKey(name)) throw new IllegalArgumentException();
                                presets.put(name, rules);
                                AcademyStore.changed();
                                return tr("tournament.preset_saved", name);
                            } catch (RuntimeException e) {
                                throw error("tournament.error.draft");
                            }
                        }))))
                        .then(literal("supprimer").then(argument("nom", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(AcademyStore.state().presets.keySet(), b))
                                .executes(ctx -> run(ctx, c -> {
                                    String name = StringArgumentType.getString(c, "nom");
                                    if (AcademyStore.state().presets.remove(name) == null) throw error("tournament.error.unknown_preset");
                                    AcademyStore.changed();
                                    return tr("tournament.preset_deleted", name);
                                })))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> entrant() {
        return player().suggests((ctx, b) -> {
            var s = AcademyStore.state();
            return SharedSuggestionProvider.suggest(s.tournament == null ? Stream.empty() : s.tournament.players().stream().map(s.roster::name), b);
        });
    }

    private static Component team(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer me = c.getSource().getPlayerOrException();
        var other = readPlayer(c);
        Tournament t = tournament();
        String myName = me.getScoreboardName();
        return switch (t.invite(me.getUUID(), other.player())) {
            case REFUSED -> throw error("tournament.error.team");
            case SENT -> {
                tell(c, other.player(), tr("tournament.invite", myName, myName));
                yield tr("tournament.invite_sent", other.name());
            }
            case TEAMED -> {
                AcademyStore.changed();
                tell(c, other.player(), tr("tournament.teamed", myName));
                yield tr("tournament.teamed", other.name());
            }
        };
    }

    private static void tell(CommandContext<CommandSourceStack> c, UUID player, Component message) {
        ServerPlayer p = c.getSource().getServer().getPlayerList().getPlayer(player);
        if (p != null) p.sendSystemMessage(message);
    }

    private static Component result(Component error, String done) throws CommandSyntaxException {
        if (error != null) throw new SimpleCommandExceptionType(error).create();
        return tr(done);
    }

    private static JsonObject json(CommandContext<CommandSourceStack> c, String argument) {
        return JsonParser.parseString(StringArgumentType.getString(c, argument)).getAsJsonObject();
    }

    private static Component create(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Tournament old = AcademyStore.state().tournament;
        if (old != null && !old.finished()) throw error("tournament.error.exists", old.name());
        try {
            AcademyStore.state().tournament = checked(json(c, "tournoi"));
        } catch (RuntimeException e) {
            throw error("tournament.error.draft");
        }
        AcademyStore.changed();
        Tournaments.everyone(tr("tournament.open", Tournaments.current().name()));
        return tr("tournament.created");
    }

    /** @throws RuntimeException si le tournoi préparé à l'écran n'est pas valable */
    private static Tournament checked(JsonObject draft) {
        Tournament t = Tournament.fromDraft(draft);
        t.rewards().forEach(TournamentCommands::checkRef);
        return t;
    }

    /** @throws RuntimeException si la carte ou le booster n'existe pas */
    static void checkRef(Reward r) {
        if (r.kind() == Reward.Kind.CARD) YgoApi.get().cards().find(Long.parseLong(r.ref())).orElseThrow();
        if (r.kind() == Reward.Kind.BOOSTER) Gifts.booster(r.ref()).orElseThrow();
    }

    /** Nouveau tournoi programmé, ou remplacement de celui dont le numéro est donné. */
    private static Component schedule(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        var planned = AcademyStore.state().schedules;
        Schedule p;
        try {
            JsonObject o = json(c, "tournoi"), draft = o.getAsJsonObject("draft");
            checked(draft);
            int id = o.has("id") ? o.get("id").getAsInt() : 1;
            if (!o.has("id")) while (planned.containsKey(id)) id++;
            if (!planned.containsKey(id) && (o.has("id") || planned.size() >= Schedule.MAX)) throw new IllegalArgumentException("id");
            DayOfWeek day = o.has("day") ? DayOfWeek.valueOf(o.get("day").getAsString()) : null;
            LocalTime time = LocalTime.parse(o.get("time").getAsString());
            var repeat = Schedule.Repeat.valueOf(o.get("repeat").getAsString());
            LocalDateTime next = repeat == Schedule.Repeat.ONCE && o.has("date") ? Schedule.on(Tournaments.now(), o.get("date").getAsString(), time)
                    : Schedule.after(Tournaments.now(), repeat == Schedule.Repeat.WEEKLY ? day : null, time);
            p = new Schedule(id, draft, repeat, day, time, o.get("open").getAsInt(), next);
        } catch (RuntimeException e) {
            throw error("tournament.error.draft");
        }
        planned.put(p.id(), p);
        AcademyStore.changed();
        return tr("schedule.saved", p.draft().get("name").getAsString(), Tournaments.TIME.format(p.next()));
    }

    private static Tournament tournament() throws CommandSyntaxException {
        Tournament t = AcademyStore.state().tournament;
        if (t == null) throw error("tournament.none");
        return t;
    }

    /** Une fois fini, les récompenses sont parties : plus rien ne se corrige. */
    private static Tournament running() throws CommandSyntaxException {
        Tournament t = tournament();
        if (!t.started() || t.finished()) throw error("tournament.error.not_running");
        return t;
    }

    private static Component forfeit(UUID player) throws CommandSyntaxException {
        Component name = Component.literal(AcademyStore.state().roster.name(player));
        Tournament t = tournament();
        if (!t.players().contains(player)) throw error("tournament.error.not_registered");
        if (t.unregister(player)) AcademyStore.changed();
        else {
            running();
            Tournaments.change(() -> t.forfeit(player));
        }
        return tr("tournament.forfeited", name);
    }
}
