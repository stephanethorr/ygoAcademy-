package com.ygoacademy.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Un tournoi à élimination directe : inscriptions, puis arbre, puis vainqueur. Thread serveur uniquement.
 * L'arbre oppose des « concurrents » : un joueur, ou en 2 contre 2 le premier joueur de l'équipe, qui la représente.
 */
public final class Tournament {
    public static final int MAX_NAME = 40, MAX_REWARDS = 40;
    private static final int DRAWS_BEFORE_COIN = 2;

    /** Un match de l'arbre. {@code b} vide au premier tour = {@code a} est exempté. */
    public static final class Match {
        private UUID a, b, winner, starts;
        private int winsA, winsB, draws;
        private boolean forfeited;                                 // gagné sans jouer, par abandon ou forfait

        public UUID a() { return a; }
        public UUID b() { return b; }
        public UUID winner() { return winner; }
        public int winsA() { return winsA; }
        public int winsB() { return winsB; }
        /** Perdant de la dernière manche : il commence la suivante. {@code null} = tirage au sort. */
        public UUID starts() { return starts; }
        public boolean has(UUID p) { return p.equals(a) || p.equals(b); }
        public UUID opponent(UUID p) { return p.equals(a) ? b : a; }
        /** Les deux joueurs sont connus et le match n'est pas fini. */
        public boolean playable() { return a != null && b != null && winner == null; }

        private void clear() { winner = starts = null; winsA = winsB = draws = 0; forfeited = false; }
    }

    private final String name;
    private final Rules rules;
    private final List<Reward> rewards;
    private final Set<UUID> players = new LinkedHashSet<>();
    private final Set<UUID> out = new LinkedHashSet<>();                    // abandons et forfaits
    private final Map<UUID, UUID> teams = new LinkedHashMap<>();            // 2v2 : premier joueur → partenaire
    private final Map<UUID, UUID> invites = new LinkedHashMap<>();          // qui → qui il invite ; non sauvegardé
    private boolean duo, randomTeams;
    private int winPoints;                                                  // points de dortoir par duel gagné
    private LocalDateTime autoStart;                                        // tournoi programmé
    private final List<List<Match>> rounds = new ArrayList<>();             // vide = inscriptions ouvertes

    public Tournament(String name, Rules rules, List<Reward> rewards) {
        if (name.isBlank() || name.length() > MAX_NAME) throw new IllegalArgumentException("name");
        if (rewards.size() > MAX_REWARDS) throw new IllegalArgumentException("rewards");
        this.name = name.strip();
        this.rules = rules;
        this.rewards = List.copyOf(rewards);
    }

    public String name() { return name; }
    public LocalDateTime autoStart() { return autoStart; }
    public Tournament autoStart(LocalDateTime when) { autoStart = when; return this; }
    public static final int MAX_WIN_POINTS = 100_000;
    public int winPoints() { return winPoints; }
    public Tournament winPoints(int points) {
        if (points < 0 || points > MAX_WIN_POINTS) throw new IllegalArgumentException("win points");
        winPoints = points;
        return this;
    }
    public boolean duo() { return duo; }
    public boolean randomTeams() { return randomTeams; }
    /** Choisi à la création. */
    public Tournament duo(boolean random) { duo = true; randomTeams = random; return this; }
    public Rules rules() { return rules; }
    public List<Reward> rewards() { return rewards; }
    public Set<UUID> players() { return Collections.unmodifiableSet(players); }
    public Set<UUID> out() { return Collections.unmodifiableSet(out); }
    public List<List<Match>> rounds() { return Collections.unmodifiableList(rounds); }
    public boolean started() { return !rounds.isEmpty(); }
    public Optional<UUID> winner() { return started() ? Optional.ofNullable(rounds.getLast().getFirst().winner) : Optional.empty(); }
    public boolean finished() { return winner().isPresent() && (third() == null || third().winner != null); }

    /** La petite finale (3e place), rangée après la finale au dernier tour ; {@code null} s'il n'y en a pas. */
    private Match third() { return started() && rounds.getLast().size() > 1 ? rounds.getLast().get(1) : null; }

    /** Matchs dont les deux joueurs sont connus et qui ne sont pas finis. */
    public List<Match> playable() { return rounds.stream().flatMap(List::stream).filter(Match::playable).toList(); }

    /** Joueurs à récompenser pour cette place ({@link Reward#place}), une fois le tournoi fini. */
    public Set<UUID> placed(int place) {
        if (place == 0) return players();
        Match last = rounds.getLast().getFirst(), third = third();
        List<UUID> entrants = new ArrayList<>();
        if (place == 1) entrants.add(last.winner);
        else if (place == 2) entrants.add(last.opponent(last.winner));
        else if (third != null && (place == 3 || place == 4)) entrants.add(place == 3 ? third.winner : third.opponent(third.winner));
        else if (place == 3) entrants.addAll(losers(1));                // 3 inscrits : un seul perdant en demi-finale
        else if (place != 4) entrants.addAll(losers(place == 5 ? 2 : place == 9 ? 3 : 4));
        Set<UUID> out = new LinkedHashSet<>();
        entrants.forEach(e -> out.addAll(team(e)));
        return out;
    }

    /** Les éliminés {@code back} tours avant la finale (les exemptés n'ont battu personne). */
    private List<UUID> losers(int back) {
        int r = rounds.size() - 1 - back;
        return r < 0 ? List.of() : rounds.get(r).stream().filter(m -> m.b != null && m.winner != null).map(m -> m.opponent(m.winner)).toList();
    }

    /** @return false si les inscriptions sont fermées ou si rien ne change */
    public boolean register(UUID p) { return !started() && players.add(p); }
    public boolean unregister(UUID p) {
        if (started() || !players.remove(p)) return false;
        teams.remove(entrant(p));
        invites.remove(p);
        invites.values().removeIf(p::equals);
        return true;
    }

    /** Le concurrent de ce joueur dans l'arbre. */
    public UUID entrant(UUID p) {
        for (var e : teams.entrySet()) if (e.getValue().equals(p)) return e.getKey();
        return p;
    }

    /** Les joueurs de ce concurrent. */
    public List<UUID> team(UUID entrant) {
        UUID mate = teams.get(entrant);
        return mate == null ? List.of(entrant) : List.of(entrant, mate);
    }

    public boolean teamed(UUID p) { return teams.containsKey(entrant(p)); }
    public boolean invited(UUID from, UUID to) { return to.equals(invites.get(from)); }
    public int minPlayers() { return duo ? 4 : 2; }

    public enum Invite { SENT, TEAMED, REFUSED }

    /** Équipes au choix : inviter quelqu'un, ou accepter son invitation. */
    public Invite invite(UUID from, UUID to) {
        if (!duo || randomTeams || started() || from.equals(to) || !players.contains(from) || !players.contains(to) || teamed(from) || teamed(to))
            return Invite.REFUSED;
        if (!invited(to, from)) {
            invites.put(from, to);
            return Invite.SENT;
        }
        teams.put(to, from);
        for (UUID p : List.of(from, to)) {
            invites.remove(p);
            invites.values().removeIf(p::equals);
        }
        return Invite.TEAMED;
    }

    /**
     * Tire l'arbre au sort. Les places manquantes sont des exemptions, une au plus par match : il y en a toujours moins que de
     * matchs, donc jamais deux places vides face à face.
     * En 2 contre 2, les inscrits sans équipe sont d'abord mis ensemble au hasard ; les équipes ne changent plus ensuite.
     *
     * @return le joueur resté seul (nombre impair), retiré du tournoi
     */
    public Optional<UUID> start(RandomGenerator rng) {
        if (started() || players.size() < minPlayers()) throw new IllegalStateException("cannot start");
        Optional<UUID> alone = Optional.empty();
        if (duo) {
            List<UUID> single = new ArrayList<>(players.stream().filter(p -> !teamed(p)).toList());
            Collections.shuffle(single, java.util.Random.from(rng));
            while (single.size() > 1) teams.put(single.removeFirst(), single.removeFirst());
            alone = single.stream().findFirst();
            alone.ifPresent(players::remove);
            invites.clear();
        }
        List<UUID> order = new ArrayList<>(duo ? teams.keySet() : players);
        Collections.shuffle(order, java.util.Random.from(rng));
        int size = 2;
        while (size < order.size()) size *= 2;
        int byes = size - order.size();
        List<Match> first = new ArrayList<>();
        for (int i = 0; i < size / 2; i++) {
            Match m = new Match();
            m.a = order.removeFirst();
            if (i >= byes) m.b = order.removeFirst();
            first.add(m);
        }
        Collections.shuffle(first, java.util.Random.from(rng));
        rounds.add(first);
        for (int n = size / 4; n >= 1; n /= 2) {
            List<Match> round = new ArrayList<>();
            for (int i = 0; i < n; i++) round.add(new Match());
            rounds.add(round);
        }
        // petite finale : seulement si elle rapporte quelque chose, et s'il y a deux demi-finales à deux
        int entrants = duo ? teams.size() : players.size();
        if (entrants >= 4 && rewards.stream().anyMatch(r -> r.place() == 3 || r.place() == 4)) rounds.getLast().add(new Match());
        for (int i = 0; i < first.size(); i++) if (first.get(i).b == null) win(0, i, first.get(i).a);
        return alone;
    }

    /** Dernier match où ce joueur apparaît : celui qu'il joue, attend ou vient de perdre. */
    public Optional<Match> lastMatch(UUID player) {
        UUID p = entrant(player);
        return rounds.reversed().stream().flatMap(List::stream).filter(m -> m.has(p)).findFirst();
    }

    /** Toujours en course : ni éliminé, ni forfait. */
    public boolean active(UUID p) {
        return players.contains(p) && !out.contains(p) && (!started() || lastMatch(p).filter(m -> m.winner == null || m.winner.equals(entrant(p))).isPresent());
    }

    /** Match à jouer entre ces deux joueurs. */
    public Optional<Match> between(UUID p, UUID q) { return lastMatch(p).filter(m -> m.playable() && m.has(entrant(q))); }

    /** Résultat d'une manche ; {@code winner} null = match nul : manche rejouée, puis tirage au sort après deux nuls de suite. */
    public void report(Match m, UUID winner, RandomGenerator rng) {
        if (!m.playable()) return;
        if (winner == null) {
            if (++m.draws >= DRAWS_BEFORE_COIN) setWinner(m, rng.nextBoolean() ? m.a : m.b);
            return;
        }
        m.draws = 0;
        m.starts = m.opponent(winner);
        int wins = winner.equals(m.a) ? ++m.winsA : ++m.winsB;
        if (wins > rules.bestOf() / 2) setWinner(m, winner);
    }

    /**
     * Le match qu'une décision d'admin « ce joueur gagne » concerne : son dernier, sauf s'il n'est en petite finale que parce
     * qu'il a abandonné sa demi-finale — c'est alors la demi-finale qu'on corrige.
     */
    public Optional<Match> correctable(UUID player) {
        Optional<Match> last = lastMatch(player);
        if (third() == null || last.orElse(null) != third()) return last;
        UUID p = entrant(player);
        return rounds.get(rounds.size() - 2).stream().filter(m -> m.has(p) && m.forfeited).findFirst().or(() -> last);
    }

    /** Donne (ou corrige) le vainqueur d'un match ; les matchs suivants qui en dépendaient sont remis à jouer. */
    public void setWinner(Match m, UUID player) {
        UUID winner = entrant(player);
        out.remove(winner);                                           // correction d'un forfait
        m.forfeited = false;
        for (int r = 0; r < rounds.size(); r++) {
            int i = rounds.get(r).indexOf(m);
            if (i >= 0) win(r, i, winner);
        }
    }

    /** Abandon ou forfait : l'adversaire gagne, tout de suite ou dès qu'il est connu. */
    public void forfeit(UUID player) {
        UUID p = entrant(player);
        out.add(p);
        lastMatch(p).filter(Match::playable).ifPresent(m -> {
            setWinner(m, m.opponent(p));
            m.forfeited = true;
        });
    }

    /** Annule le forfait d'un joueur qui attend encore son adversaire. */
    public boolean pardon(UUID p) { return correctable(p).filter(m -> m.winner == null).isPresent() && out.remove(entrant(p)); }

    private void win(int r, int i, UUID winner) {
        Match m = rounds.get(r).get(i);
        if (winner.equals(m.winner)) return;
        m.winner = winner;
        for (; r + 1 < rounds.size(); r++, i /= 2) {
            Match next = rounds.get(r + 1).get(i / 2);
            UUID arriving = rounds.get(r).get(i).winner;
            Match third = third();
            if (third != null && r == rounds.size() - 2) {              // le perdant de la demi-finale
                UUID loser = arriving == null ? null : rounds.get(r).get(i).opponent(arriving);
                if (i % 2 == 0) third.a = loser; else third.b = loser;
                third.clear();
                if (third.playable() && (out.contains(third.a) || out.contains(third.b)))
                    win(r + 1, 1, out.contains(third.a) ? third.b : third.a);
            }
            if (i % 2 == 0) next.a = arriving; else next.b = arriving;
            boolean decided = next.winner != null;
            next.clear();
            if (next.playable() && (out.contains(next.a) || out.contains(next.b))) {
                win(r + 1, i / 2, out.contains(next.a) ? next.b : next.a);
                next.forfeited = true;
                return;
            }
            if (!decided) return;                                     // plus loin, rien ne dépendait de ce match
        }
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.add("rules", rules.toJson());
        JsonArray re = new JsonArray(), all = new JsonArray();
        rewards.forEach(r -> re.add(r.toJson()));
        o.add("rewards", re);
        o.add("players", ids(players));
        o.add("out", ids(out));
        if (autoStart != null) o.addProperty("auto_start", autoStart.toString());
        o.addProperty("win_points", winPoints);
        o.addProperty("duo", duo);
        o.addProperty("random_teams", randomTeams);
        JsonObject pairs = new JsonObject();
        teams.forEach((a, b) -> pairs.addProperty(a.toString(), b.toString()));
        o.add("teams", pairs);
        for (List<Match> round : rounds) {
            JsonArray ro = new JsonArray();
            for (Match m : round) {
                JsonObject e = new JsonObject();
                if (m.a != null) e.addProperty("a", m.a.toString());
                if (m.b != null) e.addProperty("b", m.b.toString());
                if (m.winner != null) e.addProperty("winner", m.winner.toString());
                if (m.starts != null) e.addProperty("starts", m.starts.toString());
                e.addProperty("wins_a", m.winsA);
                e.addProperty("wins_b", m.winsB);
                e.addProperty("draws", m.draws);
                e.addProperty("forfeited", m.forfeited);
                ro.add(e);
            }
            all.add(ro);
        }
        o.add("rounds", all);
        return o;
    }

    private static JsonArray ids(Set<UUID> set) {
        JsonArray a = new JsonArray();
        set.forEach(u -> a.add(u.toString()));
        return a;
    }

    /** Tournoi tout neuf envoyé par l'écran de création : seuls le nom, les règles et les récompenses sont lus. */
    public static Tournament fromDraft(JsonObject o) {
        List<Reward> rewards = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("rewards")) rewards.add(Reward.fromJson(e.getAsJsonObject()));
        Tournament t = new Tournament(o.get("name").getAsString(), Rules.fromJson(o.getAsJsonObject("rules")), rewards);
        if (o.has("win_points")) t.winPoints(o.get("win_points").getAsInt());
        if (o.has("duo") && o.get("duo").getAsBoolean()) t.duo(o.get("random_teams").getAsBoolean());
        return t;
    }

    public static Tournament fromJson(JsonObject o) {
        Tournament t = fromDraft(o);
        for (JsonElement e : o.getAsJsonArray("players")) t.players.add(UUID.fromString(e.getAsString()));
        for (JsonElement e : o.getAsJsonArray("out")) t.out.add(UUID.fromString(e.getAsString()));
        if (o.has("auto_start")) t.autoStart = LocalDateTime.parse(o.get("auto_start").getAsString());
        if (o.has("teams")) o.getAsJsonObject("teams").entrySet().forEach(e -> t.teams.put(UUID.fromString(e.getKey()), UUID.fromString(e.getValue().getAsString())));
        for (JsonElement round : o.getAsJsonArray("rounds")) {
            List<Match> ro = new ArrayList<>();
            for (JsonElement e : round.getAsJsonArray()) {
                JsonObject j = e.getAsJsonObject();
                Match m = new Match();
                m.a = id(j, "a");
                m.b = id(j, "b");
                m.winner = id(j, "winner");
                m.starts = id(j, "starts");
                m.winsA = j.get("wins_a").getAsInt();
                m.winsB = j.get("wins_b").getAsInt();
                m.draws = j.get("draws").getAsInt();
                m.forfeited = j.has("forfeited") && j.get("forfeited").getAsBoolean();
                ro.add(m);
            }
            t.rounds.add(ro);
        }
        return t;
    }

    private static UUID id(JsonObject o, String key) { return o.has(key) ? UUID.fromString(o.get(key).getAsString()) : null; }
}
