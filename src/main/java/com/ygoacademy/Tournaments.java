package com.ygoacademy;

import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Gift;
import com.ygoacademy.logic.Points;
import com.ygoacademy.logic.Reward;
import com.ygoacademy.logic.Rules;
import com.ygoacademy.logic.Tournament;
import com.ygocraft.core.deck.Deck;
import com.ygocraft.mod.api.YgoApi;
import com.ygocraft.mod.api.YgoEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Déroulement du tournoi : contrôle des decks, résultats, forfaits, récompenses.
 */
// shortcut: les joueurs se défient eux-mêmes et le résultat est lu dans les événements de YGOCraft ; passer à YgoApi.startDuel
// (besoin B1) pour lancer les duels, fixer les LP et qui commence, et écarter les decks de prêt et les duels à 2 contre 2
public final class Tournaments {
    private Tournaments() {}

    private static final int MAX_PROBLEMS = 10;
    private static final Set<String> REAL_DRAWS = Set.of("both_lp_zero", "special_win_both");
    /** Duels en cours qui comptent pour le tournoi. */
    private static final Map<String, List<UUID>> duels = new HashMap<>();
    /** Secondes d'absence des joueurs attendus. */
    private static final Map<UUID, Integer> absent = new HashMap<>();
    private static MinecraftServer server;

    static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> server = s);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> { server = null; duels.clear(); absent.clear(); });
        ServerTickEvents.END_SERVER_TICK.register(s -> { if (s.getTickCount() % 20 == 0) checkAbsences(); });
        ServerPlayConnectionEvents.JOIN.register((listener, sender, s) -> {
            UUID id = listener.getPlayer().getUUID();
            if (current() == null || current().finished() || current().started() && !current().active(id)) Arena.offerReturn(listener.getPlayer());
            if (current() != null) current().lastMatch(id).filter(Tournament.Match::playable).ifPresent(m -> announce(m, id));
        });
        YgoEvents.DUEL_STARTED.register(Tournaments::duelStarted);
        YgoEvents.DUEL_ENDED.register((duel, winner, reason) -> duelEnded(duel, winner, reason));
    }

    static Tournament current() { return AcademyStore.state().tournament; }

    // ------------------------------------------------------------------ duels

    private static void duelStarted(String duel, UUID a, UUID b) {
        Tournament t = current();
        if (t == null || t.between(a, b).isEmpty()) return;
        Component problem = deckProblem(t.rules(), a);
        if (problem == null) problem = deckProblem(t.rules(), b);
        if (problem != null) {
            for (UUID p : List.of(a, b)) tell(p, Component.translatable("ygoacademy.tournament.not_counted", problem).withStyle(ChatFormatting.RED));
            return;
        }
        duels.put(duel, List.of(a, b));
        for (UUID p : List.of(a, b)) tell(p, Component.translatable("ygoacademy.tournament.counted", t.name()));
    }

    private static void duelEnded(String duel, UUID winner, String reason) {
        List<UUID> pair = duels.remove(duel);
        Tournament t = current();
        if (pair == null || t == null || winner == null && !REAL_DRAWS.contains(reason)) return;      // arrêté sans résultat : à rejouer
        t.between(pair.get(0), pair.get(1)).ifPresent(m -> change(() -> t.report(m, winner, new SplittableRandom())));
    }

    /** @return ce qui empêche le deck actif de ce joueur de participer, ou {@code null} */
    static Component deckProblem(Rules rules, UUID player) {
        String name = AcademyStore.state().roster.name(player);
        var profile = YgoApi.get().onlineProfile(player).orElse(null);
        Deck deck = profile == null || profile.activeDeckId() == null ? null : profile.decks().get(profile.activeDeckId());
        if (deck == null) return Component.translatable("ygoacademy.tournament.error.no_deck", name);
        var problems = rules.check(deck, id -> YgoApi.get().cards().find(id).orElse(null));
        if (problems.isEmpty()) return null;
        var out = Component.translatable("ygoacademy.tournament.error.deck", name);
        for (var p : problems.subList(0, Math.min(MAX_PROBLEMS, problems.size()))) {
            out.append("\n• ");
            out.append(p.cardId() == 0 ? Component.translatable("ygoacademy.tournament.error.size", deck.main().size())
                    : Component.translatable("ygoacademy.tournament.error.card", AcademyNet.cardName(p.cardId()), RuleText.name(p.reason())));
        }
        if (problems.size() > MAX_PROBLEMS) out.append("\n").append(Component.translatable("ygoacademy.ranking.more", problems.size() - MAX_PROBLEMS));
        return out;
    }

    /** Un joueur attendu par un adversaire connecté perd par forfait s'il reste déconnecté trop longtemps. */
    private static void checkAbsences() {
        Tournament t = current();
        if (t == null) return;
        Set<UUID> waited = new HashSet<>();
        for (Tournament.Match m : t.playable())
            for (UUID p : List.of(m.a(), m.b())) if (!online(p) && online(m.opponent(p))) waited.add(p);
        absent.keySet().retainAll(waited);
        for (UUID p : waited)
            if (absent.merge(p, 1, Integer::sum) >= AcademyConfig.get().tournoi_absence_minutes * 60) {
                absent.remove(p);
                change(() -> t.forfeit(p));
                everyone(Component.translatable("ygoacademy.tournament.forfeited", AcademyStore.state().roster.name(p)));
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
        eliminated.removeIf(t::active);                               // …et plus maintenant
        if (!t.finished()) server.getPlayerList().getPlayers().stream().filter(p -> eliminated.contains(p.getUUID())).forEach(Arena::offerReturn);
        for (Tournament.Match m : t.playable()) if (!before.contains(List.of(m.a(), m.b()))) for (UUID p : List.of(m.a(), m.b())) announce(m, p);
        if (!t.finished() || wasFinished) return;
        everyone(Component.translatable("ygoacademy.tournament.won", AcademyStore.state().roster.name(t.winner().orElseThrow()), t.name())
                .withStyle(ChatFormatting.GOLD));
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
            for (UUID p : players) gifts.add(switch (r.kind()) {
                case MONEY -> Gift.money(p, r.amount());
                case CARD -> Gift.card(p, Long.parseLong(r.ref()), (int) r.amount());
                case BOOSTER -> Gift.booster(p, r.ref(), (int) r.amount());
                case POINTS -> throw new IllegalStateException();
            });
        }
        Gifts.send(server, gifts);
    }

    private static void announce(Tournament.Match m, UUID player) {
        tell(player, Component.translatable("ygoacademy.tournament.your_match", AcademyStore.state().roster.name(m.opponent(player))).withStyle(ChatFormatting.GOLD));
    }

    private static boolean online(UUID p) { return server.getPlayerList().getPlayer(p) != null; }

    private static void tell(UUID player, Component message) {
        ServerPlayer p = server.getPlayerList().getPlayer(player);
        if (p != null) p.sendSystemMessage(message);
    }

    static void everyone(Component message) { server.getPlayerList().broadcastSystemMessage(message, false); }
}
