package com.ygoacademy;

import com.ygoacademy.logic.Champion;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Gift;
import com.ygoacademy.logic.Points;
import com.ygoacademy.logic.Reward;
import com.ygoacademy.logic.Rules;
import com.ygoacademy.logic.Schedule;
import com.ygoacademy.logic.Tournament;
import com.ygocraft.core.deck.Deck;
import com.ygocraft.mod.api.YgoApi;
import com.ygocraft.mod.api.YgoEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/** Déroulement du tournoi : contrôle des decks, duels lancés tout seuls, résultats, forfaits, récompenses. */
public final class Tournaments {
    private Tournaments() {}

    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private static final int MAX_PROBLEMS = 10, REMIND_SECONDS = 60;
    private static final Set<String> REAL_DRAWS = Set.of("both_lp_zero", "special_win_both");
    /** Duels lancés pour le tournoi ; les autres ne comptent pas. */
    private static final Map<String, List<UUID>> duels = new HashMap<>();
    /** Secondes depuis que les deux joueurs d'un match sont prêts. */
    private static final Map<Set<UUID>, Integer> ready = new HashMap<>();
    /** Secondes d'absence des joueurs attendus. */
    private static final Map<UUID, Integer> absent = new HashMap<>();
    private static MinecraftServer server;

    static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> { server = null; duels.clear(); ready.clear(); absent.clear(); tabs.clear(); lastCheck = null; });
        ServerTickEvents.END_SERVER_TICK.register(s -> { if (s.getTickCount() % 20 == 0) { schedules(now()); checkAbsences(); launchDuels(); sendTabs(); season(YearMonth.now(AcademyConfig.get().zone())); } });
        ServerPlayConnectionEvents.JOIN.register((listener, sender, s) -> {
            UUID id = listener.getPlayer().getUUID();
            tabs.remove(id);                                       // nouvel écran : à renvoyer
            if (current() == null || current().finished() || current().started() && !current().active(id)) Arena.offerReturn(listener.getPlayer());
            if (current() != null) current().lastMatch(id).filter(Tournament.Match::playable).ifPresent(m -> announce(current(), m, id));
        });
        YgoEvents.DUEL_ENDED.register((duel, winner, reason) -> duelEnded(duel, winner, reason));
    }

    static Tournament current() { return AcademyStore.state().tournament; }

    // ------------------------------------------------------------------ spectateurs

    /** Les joueurs connectés qui disputent en ce moment un duel du tournoi. */
    static List<String> watchable() {
        Tournament t = current();
        if (t == null) return List.of();
        return duels.values().stream().flatMap(pair -> pair.stream().flatMap(e -> t.team(e).stream()))
                .filter(Tournaments::online).map(AcademyStore.state().roster::name).toList();
    }

    /** Affiche le duel de tournoi de ce joueur, d'aussi loin qu'on soit. @return l'erreur, ou {@code null} */
    static Component watch(ServerPlayer viewer, UUID player) {
        Tournament t = current();
        if (t == null || duels.values().stream().noneMatch(pair -> pair.contains(t.entrant(player))))
            return Component.translatable("ygoacademy.watch.error.no_duel");
        String error = YgoApi.get().spectate(viewer, player);
        return error == null ? null : Component.translatable(error);
    }

    /** « A — B [Regarder] » à tous ceux qui ne jouent pas ce duel. */
    private static void offerWatch(Tournament t, Tournament.Match m) {
        List<UUID> playing = both(t, m);
        String target = AcademyStore.state().roster.name(playing.getFirst());
        Component message = Component.translatable("ygoacademy.watch.offer", label(t, m.a()), label(t, m.b()))
                .append(Component.translatable("ygoacademy.watch.button").withStyle(s -> s.withColor(ChatFormatting.AQUA).withUnderlined(true)
                        .withClickEvent(new ClickEvent.RunCommand("/academie tournoi regarder " + target))));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (!playing.contains(p.getUUID())) p.sendSystemMessage(message);
    }

    // ------------------------------------------------------------------ liste des joueurs (touche Tab)

    private static final int TAB_LINES = 4;
    private static final Map<UUID, Component> tabs = new HashMap<>();

    /** Sous la liste des joueurs : tournoi en cours ou inscriptions, puis les prochains tournois programmés. */
    public static Component tabText() {
        var state = AcademyStore.state();
        Tournament t = state.tournament;
        List<Component> lines = new ArrayList<>();
        if (t != null && !t.finished()) {
            if (!t.started()) {
                lines.add(Component.translatable("ygoacademy.tab.open", t.name(), t.players().size()).withStyle(ChatFormatting.GREEN));
                if (t.autoStart() != null) lines.add(Component.translatable("ygoacademy.tab.starts", TIME.format(t.autoStart())));
            } else {
                lines.add(Component.translatable("ygoacademy.tab.running", t.name()).withStyle(ChatFormatting.GOLD));
                duels.values().stream().limit(TAB_LINES)
                        .forEach(pair -> lines.add(Component.literal("⚔ " + label(t, pair.get(0)) + " — " + label(t, pair.get(1)))));
                if (!duels.isEmpty()) lines.add(Component.translatable("ygoacademy.tab.watch").withStyle(ChatFormatting.GRAY));
            }
        }
        state.schedules.values().stream().sorted(Comparator.comparing(Schedule::next)).limit(TAB_LINES).forEach(p -> lines.add(
                Component.translatable("ygoacademy.tab.planned", p.draft().get("name").getAsString(), TIME.format(p.next())).withStyle(ChatFormatting.AQUA)));
        var out = Component.empty();
        for (int i = 0; i < lines.size(); i++) out.append(i == 0 ? "\n" : "").append(lines.get(i)).append(i < lines.size() - 1 ? "\n" : "");
        return out;
    }

    private static void sendTabs() {
        Component text = tabText();
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (!text.equals(tabs.put(p.getUUID(), text))) p.connection.send(new ClientboundTabListPacket(Component.empty(), text));
    }

    // ------------------------------------------------------------------ programmation

    static LocalDateTime now() { return LocalDateTime.now(AcademyConfig.get().zone()); }

    private static final int[] REMINDERS = {10, 1};
    private static LocalDateTime lastCheck;

    /** Ouvre les inscriptions des tournois programmés, puis les lance à l'heure dite. */
    public static void schedules(LocalDateTime now) {
        var state = AcademyStore.state();
        Tournament t = state.tournament;
        if (t != null && !t.started() && t.autoStart() != null && lastCheck != null)
            for (int minutes : REMINDERS) {
                LocalDateTime mark = t.autoStart().minusMinutes(minutes);
                if (lastCheck.isBefore(mark) && !now.isBefore(mark) && now.isBefore(t.autoStart())) Party.remind(server, t.name(), minutes);
            }
        lastCheck = now;
        if (t != null && !t.started() && t.autoStart() != null && !now.isBefore(t.autoStart())) {
            if (t.players().size() >= t.minPlayers()) begin(t);
            else {
                state.tournament = null;
                AcademyStore.changed();
                everyone(Component.translatable("ygoacademy.schedule.too_few", t.name()).withStyle(ChatFormatting.RED));
            }
        }
        for (Schedule p : List.copyOf(state.schedules.values())) {
            if (!p.due(now)) continue;
            boolean free = state.tournament == null || state.tournament.finished(), once = p.repeat() == Schedule.Repeat.ONCE;
            if (!free && once) continue;                                // attend que la place soit libre
            boolean late = !once && now.isAfter(p.next());              // serveur éteint à l'heure dite : la fois suivante
            Schedule following = p.following(now);
            if (following == null) state.schedules.remove(p.id()); else state.schedules.put(p.id(), following);
            AcademyStore.changed();
            if (late) continue;
            String name = p.draft().get("name").getAsString();
            if (!free) {
                everyone(Component.translatable("ygoacademy.schedule.skipped", name));
                continue;
            }
            LocalDateTime start = p.next().isAfter(now) ? p.next() : now.plusMinutes(p.openMinutes());
            state.tournament = Tournament.fromDraft(p.draft()).autoStart(start);
            everyone(Component.translatable("ygoacademy.schedule.open", name, TIME.format(start)).withStyle(ChatFormatting.GOLD));
        }
    }

    /** Tire l'arbre, prévient tout le monde et rassemble les joueurs. */
    static void begin(Tournament t) {
        change(() -> t.start(new SplittableRandom()).ifPresent(alone -> {
            tell(alone, Component.translatable("ygoacademy.tournament.left_out"));
            everyone(Component.translatable("ygoacademy.tournament.alone", AcademyStore.state().roster.name(alone)));
        }));
        everyone(Component.translatable("ygoacademy.tournament.started", t.name(), t.players().size()));
        if (t.duo()) for (var m : t.rounds().getFirst())
            everyone(Component.literal("• " + label(t, m.a()) + (m.b() == null ? "" : "  ⚔  " + label(t, m.b()))));
        Arena.gather(server, t);
    }

    // ------------------------------------------------------------------ duels

    /** Lance chaque match dont les deux joueurs sont connectés et libres, après un court délai pour se préparer. */
    private static void launchDuels() {
        Tournament t = current();
        Set<Set<UUID>> now = new HashSet<>();
        if (t != null) for (Tournament.Match m : t.playable()) {
            List<UUID> all = both(t, m);
            if (!all.stream().allMatch(p -> online(p) && !Dorms.dueling(p))) continue;
            Set<UUID> pair = Set.of(m.a(), m.b());
            now.add(pair);
            int delay = AcademyConfig.get().tournoi_delai_duel_secondes, seconds = ready.merge(pair, 1, Integer::sum);
            if (seconds == 1) for (UUID p : all) tell(p, Component.translatable("ygoacademy.tournament.starting",
                    label(t, m.opponent(t.entrant(p))), delay).withStyle(ChatFormatting.GOLD));
            if (seconds <= delay) continue;
            Component problem = launch(t, m);                          // réessayé chaque seconde, rappelé chaque minute
            if (problem != null && (seconds - delay) % REMIND_SECONDS == 1)
                for (UUID p : all) tell(p, Component.translatable("ygoacademy.tournament.not_started", problem).withStyle(ChatFormatting.RED));
        }
        ready.keySet().retainAll(now);
    }

    /** Les joueurs des deux camps. */
    private static List<UUID> both(Tournament t, Tournament.Match m) {
        List<UUID> all = new ArrayList<>(t.team(m.a()));
        all.addAll(t.team(m.b()));
        return all;
    }

    /** « Jaden » ou « Jaden & Syrus ». */
    static String label(Tournament t, UUID entrant) {
        return String.join(" & ", t.team(entrant).stream().map(AcademyStore.state().roster::name).toList());
    }

    /** @return ce qui empêche le duel de commencer, ou {@code null} */
    private static Component launch(Tournament t, Tournament.Match m) {
        for (UUID p : both(t, m)) {
            Component problem = deckProblem(t.rules(), p);
            if (problem != null) return problem;
        }
        YgoApi api = YgoApi.get();
        int first = m.starts() == null ? -1 : m.starts().equals(m.a()) ? 0 : 1;
        boolean ignoreBanlist = t.rules().banlist() == Rules.Banlist.CUSTOM;
        String duel, error;
        if (t.duo()) {
            List<UUID> a = t.team(m.a()), b = t.team(m.b());
            var start = api.startTagDuel(new YgoApi.TagDuelRequest(a, b, decks(a), decks(b), t.rules().lp(), first, true, "ygoacademy"), ignoreBanlist);
            duel = start.duelId();
            error = start.errorKey();
        } else {
            var start = api.startDuel(new YgoApi.DuelRequest(m.a(), m.b(), api.activeDeck(m.a()).orElseThrow(), api.activeDeck(m.b()).orElseThrow(),
                    t.rules().lp(), first, true, "ygoacademy"), ignoreBanlist);
            duel = start.duelId();
            error = start.errorKey();
        }
        if (duel == null) return Component.translatable(error);
        duels.put(duel, List.of(m.a(), m.b()));
        for (UUID p : both(t, m)) tell(p, Component.translatable("ygoacademy.tournament.counted", t.name()));
        offerWatch(t, m);
        return null;
    }

    private static List<Deck> decks(List<UUID> players) {
        return players.stream().map(p -> YgoApi.get().activeDeck(p).orElseThrow()).toList();
    }

    /** Arrête les duels dont le match n'est plus à jouer (forfait, décision d'un admin, tournoi annulé). */
    static void stopDuels() {
        Tournament t = current();
        for (var e : List.copyOf(duels.entrySet()))
            if (t == null || t.between(e.getValue().get(0), e.getValue().get(1)).isEmpty()) YgoApi.get().cancelDuel(e.getKey(), "ygoacademy");
    }

    private static void duelEnded(String duel, UUID winner, String reason) {
        List<UUID> pair = duels.remove(duel);
        Tournament t = current();
        if (pair == null || t == null || winner == null && !REAL_DRAWS.contains(reason)) return;      // arrêté sans résultat : à rejouer
        t.between(pair.get(0), pair.get(1)).ifPresent(m -> {
            change(() -> t.report(m, winner, new SplittableRandom()));
            if (winner != null && m.winner() != null && m.winner().equals(t.entrant(winner))) winPoints(t, m.winner());
        });
    }

    /** Tout ce qui empêche ce deck de participer ; {@code bad} reçoit les cartes en cause. */
    static List<Component> deckProblems(Rules rules, UUID player, Deck deck, Set<Long> bad) {
        YgoApi api = YgoApi.get();
        List<Component> problems = new ArrayList<>();
        for (var p : api.validateDeck(player, deck, rules.banlist() == Rules.Banlist.CUSTOM)) {
            bad.add(p.cardId());
            problems.add(p.cardId() == 0 ? Component.translatable(p.code().translationKey(), p.expected(), p.actual())
                    : Component.translatable(p.code().translationKey(), AcademyNet.cardName(p.cardId()), p.expected(), p.actual()));
        }
        for (var p : rules.check(deck, id -> api.cards().find(id).orElse(null))) {
            bad.add(p.cardId());
            problems.add(p.cardId() == 0 ? Component.translatable("ygoacademy.tournament.error.size", deck.main().size())
                    : Component.translatable("ygoacademy.tournament.error.card", AcademyNet.cardName(p.cardId()), RuleText.name(p.reason())));
        }
        return problems;
    }

    /** @return ce qui empêche le deck actif de ce joueur de participer, ou {@code null} */
    static Component deckProblem(Rules rules, UUID player) {
        String name = AcademyStore.state().roster.name(player);
        YgoApi api = YgoApi.get();
        Deck deck = api.activeDeck(player).orElse(null);
        if (deck == null) return Component.translatable("ygoacademy.tournament.error.no_deck", name);
        List<Component> problems = deckProblems(rules, player, deck, new HashSet<>());
        if (problems.isEmpty()) return null;
        var out = Component.translatable("ygoacademy.tournament.error.deck", name);
        for (Component p : problems.subList(0, Math.min(MAX_PROBLEMS, problems.size()))) out.append("\n• ").append(p);
        if (problems.size() > MAX_PROBLEMS) out.append("\n").append(Component.translatable("ygoacademy.ranking.more", problems.size() - MAX_PROBLEMS));
        return out;
    }

    /** Un joueur attendu par un adversaire connecté perd par forfait s'il reste déconnecté trop longtemps. */
    private static void checkAbsences() {
        Tournament t = current();
        if (t == null) return;
        Set<UUID> waited = new HashSet<>();
        for (Tournament.Match m : t.playable())                       // en plein duel, c'est YGOCraft qui juge les déconnexions
            for (UUID p : both(t, m)) if (!Dorms.dueling(p) && !online(p) && t.team(m.opponent(t.entrant(p))).stream().anyMatch(Tournaments::online)) waited.add(p);
        absent.keySet().retainAll(waited);
        for (UUID p : waited)
            if (absent.merge(p, 1, Integer::sum) >= AcademyConfig.get().tournoi_absence_minutes * 60 && t.active(p)) {
                absent.remove(p);
                change(() -> t.forfeit(p));
                everyone(Component.translatable("ygoacademy.tournament.forfeited", label(t, t.entrant(p))));
            }
    }

    // ------------------------------------------------------------------ avancement

    /** Toute modification de l'arbre passe ici : prévient les joueurs des nouveaux matchs et récompense à la fin, une seule fois. */
    static void change(Runnable action) {
        Tournament t = current();
        boolean wasFinished = t.finished();
        Set<List<UUID>> before = new HashSet<>();
        for (Tournament.Match m : t.playable()) before.add(List.of(m.a(), m.b()));
        Set<UUID> eliminated = new HashSet<>(t.players());
        eliminated.removeIf(p -> !t.active(p));                       // en course avant…
        action.run();
        AcademyStore.changed();
        stopDuels();
        eliminated.removeIf(t::active);                               // …et plus maintenant
        if (!t.finished()) server.getPlayerList().getPlayers().stream().filter(p -> eliminated.contains(p.getUUID())).forEach(Arena::offerReturn);
        for (Tournament.Match m : t.playable()) if (!before.contains(List.of(m.a(), m.b()))) for (UUID p : both(t, m)) announce(t, m, p);
        if (!t.finished() || wasFinished) return;
        everyone(Component.translatable("ygoacademy.tournament.won", label(t, t.winner().orElseThrow()), t.name())
                .withStyle(ChatFormatting.GOLD));
        String winners = label(t, t.winner().orElseThrow());
        AcademyStore.state().addChampion(new Champion(AcademyStore.today(), t.name(), winners));
        AcademyStore.changed();
        Party.victory(server, winners, t.name(), t.team(t.winner().orElseThrow()));
        reward(t);
        server.getPlayerList().getPlayers().forEach(Arena::offerReturn);
    }

    private static void reward(Tournament t) {
        var state = AcademyStore.state();
        List<Gift> gifts = new ArrayList<>();
        for (Reward r : t.rewards()) {
            Set<UUID> players = new HashSet<>(t.placed(r.place()));
            Set<Dorm> dorms = new HashSet<>();
            for (UUID p : players) state.roster.dormOf(p).ifPresent(dorms::add);
            if (r.kind() == Reward.Kind.POINTS) {
                if (r.dorm()) for (Dorm d : dorms) state.points.add(d, Points.DORM_ITSELF, r.amount());
                else for (UUID p : players) state.roster.dormOf(p).ifPresent(d -> state.points.add(d, p, r.amount()));
                continue;
            }
            if (r.dorm()) {
                players.clear();
                for (Dorm d : dorms) players.addAll(state.roster.members(d));
            }
            for (UUID p : players) gifts.add(gift(r, p));
        }
        Gifts.send(server, gifts);
    }

    static Gift gift(Reward r, UUID player) {
        return switch (r.kind()) {
            case MONEY -> Gift.money(player, r.amount());
            case CARD -> Gift.card(player, Long.parseLong(r.ref()), (int) r.amount());
            case BOOSTER -> Gift.booster(player, r.ref(), (int) r.amount());
            case POINTS -> throw new IllegalStateException();
        };
    }

    /** Points de dortoir pour un match gagné en duel (jamais pour un forfait ou une décision d'admin). */
    private static void winPoints(Tournament t, UUID entrant) {
        if (t.winPoints() == 0) return;
        var state = AcademyStore.state();
        for (UUID p : t.team(entrant)) state.roster.dormOf(p).ifPresent(d -> {
            state.points.add(d, p, t.winPoints());
            tell(p, Component.translatable("ygoacademy.tournament.win_points", t.winPoints()).withStyle(ChatFormatting.GOLD));
        });
        AcademyStore.changed();
    }

    /** Au changement de mois, si les saisons sont activées. */
    public static void season(YearMonth now) {
        var state = AcademyStore.state();
        state.endSeason(now).ifPresent(done -> {
            List<Gift> gifts = new ArrayList<>();
            for (Dorm d : done.winners()) {
                for (Reward r : state.seasonRewards) for (UUID p : state.roster.members(d)) gifts.add(gift(r, p));
                everyone(Component.translatable("ygoacademy.season.won", Component.translatable(d.translationKey())).withStyle(ChatFormatting.GOLD));
            }
            everyone(Component.translatable("ygoacademy.season.new"));
            AcademyStore.changed();
            Gifts.send(server, gifts);
        });
    }

    private static void announce(Tournament t, Tournament.Match m, UUID player) {
        tell(player, Component.translatable("ygoacademy.tournament.your_match", label(t, m.opponent(t.entrant(player)))).withStyle(ChatFormatting.GOLD));
    }

    private static boolean online(UUID p) { return server.getPlayerList().getPlayer(p) != null; }

    private static void tell(UUID player, Component message) {
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null) p.sendSystemMessage(message);
    }

    static void everyone(Component message) { server.getPlayerList().broadcastSystemMessage(message, false); }
}
