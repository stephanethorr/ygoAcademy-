package com.ygoacademy.logic;

import com.ygoacademy.logic.Rules.Range;
import com.ygocraft.core.deck.Deck;
import com.ygocraft.engine.card.Attribute;
import com.ygocraft.engine.card.CardData;
import com.ygocraft.engine.card.MonsterData;
import com.ygocraft.engine.card.MonsterFrame;
import com.ygocraft.engine.card.MonsterRace;
import com.ygocraft.engine.card.SpellType;
import com.ygocraft.engine.card.TrapType;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TournamentTest {
    private final SplittableRandom rng = new SplittableRandom(5);

    private static UUID id(int n) { return new UUID(1, n); }

    private static Rules limits(Set<String> banned, Range atk, Range def, Range level, Set<Long> cards) {
        return rules(banned, atk, def, level, Range.ANY, cards, 1);
    }

    private static Rules rules(Set<String> banned, Range atk, Range def, Range level, Range main, Set<Long> cards, int bestOf) {
        return new Rules(banned, atk, def, level, main, cards.stream().collect(java.util.stream.Collectors.toMap(c -> c, c -> 0)), 0, bestOf, Rules.Banlist.BOTH);
    }

    private static Rules free(int bestOf) { return rules(Set.of(), Range.ANY, Range.ANY, Range.ANY, Range.ANY, Set.of(), bestOf); }
    private Tournament started(int players, int bestOf, int seed) {
        Tournament t = new Tournament("Coupe", free(bestOf), List.of(new Reward(1, true, Reward.Kind.CARD, 2, "46986414")));
        for (int i = 0; i < players; i++) assertTrue(t.register(id(i)));
        t.start(new SplittableRandom(seed));
        return t;
    }

    private static Tournament.Match next(Tournament t) {
        return t.rounds().stream().flatMap(List::stream).filter(Tournament.Match::playable).findFirst().orElse(null);
    }

    @Test void anyNumberOfPlayersGivesOneWinner() {
        for (int n = 2; n <= 70; n++) {
            Tournament t = started(n, 1, n);
            Set<UUID> seen = new HashSet<>();
            for (Tournament.Match m : t.rounds().getFirst()) {
                assertNotNull(m.a(), "jamais deux places vides");
                seen.add(m.a());
                if (m.b() != null) seen.add(m.b()); else assertEquals(m.a(), m.winner(), "exempté");
            }
            assertEquals(n, seen.size());
            int duels = 0;
            for (Tournament.Match m; (m = next(t)) != null; duels++) t.report(m, m.b(), rng);
            assertEquals(n - 1, duels, "un éliminé par duel");
            assertTrue(t.finished());
        }
    }

    private static Tournament duo(boolean random, int players) {
        Tournament t = new Tournament("Duo", free(1), List.of()).duo(random);
        for (int i = 0; i < players; i++) t.register(id(i));
        return t;
    }

    @Test void chosenTeamsStayAndSinglesArePairedOddOneLeftOut() {
        Tournament t = duo(false, 7);
        assertEquals(Tournament.Invite.SENT, t.invite(id(0), id(1)));
        assertEquals(Tournament.Invite.TEAMED, t.invite(id(1), id(0)));
        assertEquals(Tournament.Invite.REFUSED, t.invite(id(2), id(0)), "déjà en équipe");
        var alone = t.start(rng).orElseThrow();
        assertFalse(t.players().contains(alone));
        assertEquals(6, t.players().size());
        assertEquals(t.entrant(id(0)), t.entrant(id(1)), "équipe choisie gardée");
        for (Tournament.Match m; (m = next(t)) != null; ) {
            var before = t.team(m.a());
            t.report(m, m.a(), rng);
            assertEquals(before, t.team(m.a()), "équipes figées");
        }
        assertEquals(2, t.placed(1).size());
        assertEquals(2, t.placed(2).size());
    }

    @Test void eitherTeammateStandsForTheTeamAndItSurvivesARestart() {
        Tournament t = duo(true, 4);
        assertTrue(t.start(rng).isEmpty());
        var m = next(t);
        UUID mate = t.team(m.b()).get(1);
        assertTrue(t.between(t.team(m.a()).get(1), mate).isPresent());
        t = Tournament.fromJson(t.toJson());
        assertTrue(t.duo() && t.randomTeams());
        t.forfeit(mate);
        assertEquals(t.entrant(t.team(m.a()).get(0)), t.winner().orElseThrow());
        assertFalse(t.active(mate));
        assertThrows(IllegalStateException.class, () -> duo(true, 3).start(rng));
    }

    @Test void leavingBreaksTheTeam() {
        Tournament t = duo(false, 4);
        t.invite(id(0), id(1));
        t.invite(id(1), id(0));
        assertTrue(t.unregister(id(0)));
        assertFalse(t.teamed(id(1)));
    }

    @Test void schedulesFindTheNextTimeAndSkipMissedOnes() {
        var monday = java.time.LocalDateTime.of(2026, 12, 21, 20, 0);
        var eight = java.time.LocalTime.of(20, 0);
        assertEquals(monday, Schedule.after(monday.minusMinutes(1), null, eight));
        assertEquals(monday.plusDays(1), Schedule.after(monday, null, eight));
        assertEquals(monday.plusDays(7), Schedule.after(monday, java.time.DayOfWeek.MONDAY, eight));
        assertEquals(java.time.LocalDateTime.of(2027, 1, 5, 20, 0), Schedule.on(monday, "5/01", eight));
        assertEquals(java.time.LocalDateTime.of(2028, 2, 29, 20, 0), Schedule.on(monday, "29/02", eight));
        var daily = new Schedule(1, new Tournament("Soir", free(1), List.of()).toJson(), Schedule.Repeat.DAILY, null, eight, 15, monday);
        assertFalse(daily.due(monday.minusMinutes(16)));
        assertTrue(daily.due(monday.minusMinutes(15)));
        assertEquals(monday.plusDays(1), daily.following(monday.minusMinutes(15)).next());
        assertEquals(monday.plusDays(4), daily.following(monday.plusDays(3).plusHours(1)).next(), "serveur resté éteint");
        assertEquals(daily, Schedule.fromJson(daily.toJson()));
        assertNull(new Schedule(2, daily.draft(), Schedule.Repeat.ONCE, null, eight, 15, monday).following(monday));
    }

    @Test void seasonEndsOncePerMonthAndOnlyWhenTurnedOn() {
        var state = new AcademyState(java.time.LocalDate.of(2026, 12, 24));
        state.points.add(Dorm.RED, id(1), 50);
        var december = java.time.YearMonth.of(2026, 12);
        assertTrue(state.endSeason(december.plusMonths(1)).isEmpty(), "désactivées : rien n'est remis à zéro");
        state.season = december;
        assertTrue(state.endSeason(december).isEmpty());
        var done = state.endSeason(december.plusMonths(1)).orElseThrow();
        assertEquals(List.of(Dorm.RED), done.winners());
        assertEquals(0, state.points.total(Period.TOTAL, Dorm.RED));
        assertEquals(50, state.points.total(Period.DAY, Dorm.RED));
        assertTrue(state.endSeason(december.plusMonths(1)).isEmpty(), "une seule fois");
        state.addChampion(new Champion(java.time.LocalDate.of(2026, 12, 24), "Coupe", "Jaden"));
        state.addHologram(null, new Place("minecraft:overworld", 0, 0, 0, 0, 0));
        var back = AcademyState.fromJson(state.toJson());
        assertEquals(state.champions, back.champions);
        assertEquals(state.seasons, back.seasons);
        assertEquals(state.season, back.season);
        assertNull(back.holograms.get(1).period());
        assertEquals(30, new Tournament("P", free(1), List.of()).winPoints(30).winPoints());
    }

    @Test void byesAreDrawnAtRandom() {
        Set<UUID> exempt = new HashSet<>();
        for (int s = 0; s < 60; s++) started(3, 1, s).rounds().getFirst().stream().filter(m -> m.b() == null).forEach(m -> exempt.add(m.a()));
        assertEquals(3, exempt.size());
    }

    @Test void bestOfThreeAndDraws() {
        Tournament t = started(2, 3, 1);
        var m = next(t);
        assertNull(m.starts(), "première manche : tirage au sort");
        t.report(m, m.a(), rng);
        assertEquals(m.b(), m.starts(), "le perdant commence la suivante");
        assertEquals(m.b(), next(Tournament.fromJson(t.toJson())).starts(), "gardé après un redémarrage");
        t.report(m, null, rng);
        t.report(m, m.b(), rng);
        assertEquals(m.a(), m.starts());
        t.report(m, null, rng);
        assertNull(m.winner(), "deux nuls, mais pas de suite");
        t.report(m, m.b(), rng);
        assertEquals(m.b(), t.winner().orElseThrow());
        t = started(2, 1, 1);
        m = next(t);
        t.report(m, null, rng);
        assertTrue(m.playable());
        t.report(m, null, rng);
        assertTrue(t.finished(), "deux nuls de suite : tirage au sort");
    }

    @Test void forfeitCountsNowOrLater() {
        Tournament t = started(4, 1, 2);
        var first = t.rounds().getFirst().get(0);
        var second = t.rounds().getFirst().get(1);
        UUID finalist = first.a();
        t.report(first, finalist, rng);
        t.forfeit(finalist);                                          // il attend son adversaire
        assertFalse(t.finished());
        assertTrue(t.pardon(finalist) && t.out().isEmpty() && !t.pardon(finalist), "forfait annulé pendant l'attente");
        t.forfeit(finalist);
        t.report(second, second.b(), rng);
        assertEquals(second.b(), t.winner().orElseThrow());
    }

    @Test void correctionReplaysWhatDependedOnIt() {
        Tournament t = started(8, 1, 3);
        var quarter = t.rounds().get(0).get(0);
        UUID wrong = quarter.a(), right = quarter.b();
        for (int i = 0; i < 4; i++) t.report(t.rounds().get(0).get(i), t.rounds().get(0).get(i).a(), rng);
        var semi = t.rounds().get(1).get(0);
        var otherSemi = t.rounds().get(1).get(1);
        t.report(semi, wrong, rng);
        t.report(otherSemi, otherSemi.a(), rng);
        t.setWinner(quarter, right);
        assertTrue(semi.playable() && semi.has(right) && !semi.has(wrong), "demi-finale à rejouer");
        var finale = t.rounds().get(2).getFirst();
        assertFalse(finale.playable() && finale.has(wrong));
        assertEquals(otherSemi.a(), otherSemi.winner(), "l'autre moitié ne change pas");
        t.report(semi, right, rng);
        assertTrue(finale.playable() && finale.has(right));
    }

    @Test void rewardedPlacesAndForfeitCorrection() {
        Tournament t = started(5, 1, 6);
        for (Tournament.Match m; (m = next(t)) != null; ) t.report(m, m.a(), rng);
        var last = t.rounds().getLast().getFirst();
        assertEquals(Set.of(last.a()), t.placed(1));
        assertEquals(Set.of(last.b()), t.placed(2));
        assertEquals(5, t.placed(0).size());
        Tournament u = started(4, 1, 6);
        var m = next(u);
        u.forfeit(m.a());
        u.setWinner(m, m.a());
        assertEquals(m.a(), m.winner());
        assertTrue(u.out().isEmpty(), "l'admin annule un forfait");
    }

    private Tournament withPlaces(int players, int... places) {
        Tournament t = new Tournament("Places", free(1), java.util.Arrays.stream(places).mapToObj(p -> new Reward(p, false, Reward.Kind.MONEY, 1, "")).toList());
        for (int i = 1; i <= players; i++) t.register(id(i));
        t.start(rng);
        return t;
    }

    @Test void thirdPlaceMatchAndSharedPlaces() {
        Tournament t = withPlaces(9, 3, 4, 5, 9);
        var finale = t.rounds().getLast().getFirst();
        var third = t.rounds().getLast().get(1);
        while (finale.winner() == null) t.report(t.playable().getFirst(), t.playable().getFirst().a(), rng);
        assertFalse(t.finished(), "la petite finale reste à jouer");
        assertTrue(third.playable() && t.active(third.a()) && t.active(third.b()));
        t = Tournament.fromJson(t.toJson());
        var again = t.rounds().getLast().get(1);
        t.report(again, again.b(), rng);
        assertTrue(t.finished());
        assertEquals(Set.of(third.b()), t.placed(3));
        assertEquals(Set.of(third.a()), t.placed(4));
        assertEquals(4, t.placed(5).size());
        assertEquals(1, t.placed(9).size(), "un seul match réel au premier tour");
        assertEquals(Set.of(), t.placed(17));
    }

    @Test void thirdPlaceFollowsCorrectionsAndForfeits() {
        Tournament t = withPlaces(4, 3);
        var semi = t.rounds().getFirst().get(0);
        var other = t.rounds().getFirst().get(1);
        var third = t.rounds().getLast().get(1);
        t.report(semi, semi.a(), rng);
        t.report(other, other.a(), rng);
        t.report(third, third.a(), rng);
        t.setWinner(semi, semi.b());
        assertTrue(third.playable() && third.has(semi.a()), "à rejouer avec le nouveau perdant");
        t.forfeit(semi.a());
        assertEquals(other.b(), third.winner(), "forfait : la 3e place revient à l'autre");
        Tournament three = withPlaces(3, 3, 4);
        assertEquals(1, three.rounds().getLast().size(), "pas de petite finale à trois");
        while (!three.finished()) three.report(three.playable().getFirst(), three.playable().getFirst().a(), rng);
        assertEquals(1, three.placed(3).size());
        assertEquals(1, withPlaces(4, 1).rounds().getLast().size(), "pas de petite finale sans prix de 3e ou 4e");
    }

    @Test void adminUndoesAForfeitedSemiFinal() {
        for (boolean otherFirst : new boolean[]{false, true}) {             // la petite finale attend, ou se décide d'office
            Tournament t = withPlaces(4, 3);
            var semi = t.rounds().getFirst().get(0);
            var other = t.rounds().getFirst().get(1);
            UUID quitter = semi.a();
            if (otherFirst) t.report(other, other.a(), rng);
            t.forfeit(quitter);
            t = Tournament.fromJson(t.toJson());                           // le forfait survit à un redémarrage
            semi = t.rounds().getFirst().get(0);
            assertFalse(t.pardon(quitter), "le pardon seul ne rendrait pas la demi-finale");
            assertEquals(semi, t.correctable(quitter).orElseThrow());
            t.setWinner(semi, quitter);
            assertEquals(quitter, semi.winner());
        }
        Tournament t = withPlaces(4, 3);
        var semi = t.rounds().getFirst().get(0);
        var other = t.rounds().getFirst().get(1);
        t.report(semi, semi.b(), rng);
        t.report(other, other.a(), rng);
        t.forfeit(semi.a());
        assertEquals(t.rounds().getLast().get(1), t.correctable(semi.a()).orElseThrow(), "abandon en petite finale : c'est elle qu'on corrige");
    }

    @Test void readsSavesOfTheFirstVersion() {
        AcademyState s = new AcademyState(java.time.LocalDate.of(2026, 12, 23));
        s.gifts.add(Gift.card(id(1), 46986414, 2));
        var json = s.toJson();
        json.remove("presets");
        var gift = json.getAsJsonArray("gifts").get(0).getAsJsonObject();
        gift.remove("ref");
        gift.addProperty("card", 46986414L);
        assertEquals("46986414", AcademyState.fromJson(json).gifts.getFirst().ref());
    }

    @Test void savedAndReloaded() {
        Tournament t = started(6, 3, 4);
        var m = next(t);
        t.report(m, m.a(), rng);
        t.forfeit(m.b());
        assertEquals(t.toJson(), Tournament.fromJson(t.toJson()).toJson());
        AcademyState s = new AcademyState(java.time.LocalDate.of(2026, 12, 23));
        s.tournament = t;
        s.arena = new Place("minecraft:overworld", 1, 64, 2, 90, 0);
        s.returns.put(id(1), s.arena);
        s.presets.put("Sans Fusion", limits(Set.of("fusion"), new Range(0, 1500), Range.ANY, Range.ANY, Set.of(7L)));
        assertEquals(s.toJson(), AcademyState.fromJson(s.toJson()).toJson());
    }

    private static final CardData VANILLA = monster(1, MonsterFrame.NORMAL, Attribute.DARK, MonsterRace.SPELLCASTER, 7, 2500, 2100),
            EFFECT = monster(2, MonsterFrame.EFFECT, Attribute.LIGHT, MonsterRace.DRAGON, 4, MonsterData.UNKNOWN_STAT, 0),
            FUSION = monster(3, MonsterFrame.FUSION, Attribute.WIND, MonsterRace.DRAGON, 6, 1800, 900),
            FIELD = CardData.spell(4, "Terrain", SpellType.FIELD, "x"), COUNTER = CardData.trap(5, "Contre", TrapType.COUNTER, "x");

    private static CardData monster(long id, MonsterFrame f, Attribute a, MonsterRace r, int level, int atk, int def) {
        return CardData.monster(id, "M" + id, new MonsterData(f, Set.of(), a, r, level, atk, def), "Matériels");
    }

    @Test void everyRuleRefusesTheRightCards() {
        Map<String, List<CardData>> expected = Map.of("fusion", List.of(FUSION), "normal", List.of(VANILLA), "effect", List.of(EFFECT),
                "race_dragon", List.of(EFFECT, FUSION), "attribute_dark", List.of(VANILLA), "spell", List.of(FIELD), "spell_field", List.of(FIELD),
                "spell_equip", List.of(), "trap_counter", List.of(COUNTER), "trap", List.of(COUNTER));
        expected.forEach((rule, cards) -> assertEquals(cards, refused(limits(Set.of(rule), Range.ANY, Range.ANY, Range.ANY, Set.of())), rule));
        assertEquals(List.of(VANILLA), refused(limits(Set.of(), new Range(Rules.NONE, 1800), Range.ANY, Range.ANY, Set.of())), "ATK « ? » acceptée");
        assertEquals(List.of(EFFECT, FUSION), refused(limits(Set.of(), Range.ANY, new Range(1000, Rules.NONE), Range.ANY, Set.of())));
        assertEquals(List.of(VANILLA, EFFECT), refused(limits(Set.of(), Range.ANY, Range.ANY, new Range(5, 6), Set.of())));
    }

    private static List<CardData> refused(Rules l) {
        return java.util.stream.Stream.of(VANILLA, EFFECT, FUSION, FIELD, COUNTER).filter(c -> l.refusal(c) != null).toList();
    }

    @Test void deckProblemsNameTheCards() {
        Rules l = rules(Set.of("fusion"), Range.ANY, Range.ANY, Range.ANY, new Range(40, 45), Set.of(), 1);
        Deck deck = new Deck("d", "Deck", Collections.nCopies(46, 1L), List.of(3L), List.of(5L));
        assertEquals(List.of(new Rules.Problem(0, "main"), new Rules.Problem(3, "fusion")),
                l.check(deck, i -> i == 1 ? VANILLA : FUSION));
    }

    @Test void banlistModes() {
        Deck deck = new Deck("d", "Deck", List.of(1L, 1L, 2L, 2L, 2L, 4L), List.of(), List.of());
        for (Rules.Banlist mode : Rules.Banlist.values()) {
            Rules r = new Rules(Set.of(), Range.ANY, Range.ANY, Range.ANY, Range.ANY, Map.of(1L, 2, 2L, 1, 4L, 0), 0, 1, mode);
            assertEquals(r, Rules.fromJson(r.toJson()));
            assertEquals(mode == Rules.Banlist.SERVER ? List.of() : List.of(new Rules.Problem(2, "card_1"), new Rules.Problem(4, "card")),
                    r.check(deck, i -> i == 1 ? VANILLA : i == 2 ? EFFECT : FIELD), mode.name());
        }
        // deux illustrations de la même carte comptent ensemble
        Rules one = new Rules(Set.of(), Range.ANY, Range.ANY, Range.ANY, Range.ANY, Map.of(99L, 1), 0, 1, Rules.Banlist.CUSTOM);
        assertEquals(List.of(new Rules.Problem(1, "card_1")), one.check(new Deck("d", "Deck", List.of(1L, 99L), List.of(), List.of()), i -> VANILLA));
    }

    @Test void readsRulesSavedBeforeTheBanlistChoice() {
        var json = free(1).toJson();
        json.remove("limits");
        json.remove("banlist");
        json.add("cards", com.google.gson.JsonParser.parseString("[4]"));
        assertEquals(Map.of(4L, 0), Rules.fromJson(json).cards());
    }

    @Test void badDraftsAreRefused() {
        var json = started(2, 1, 1).toJson();
        json.getAsJsonObject("rules").getAsJsonArray("banned").add("n'importe quoi");
        assertThrows(RuntimeException.class, () -> Tournament.fromDraft(json));
        assertThrows(RuntimeException.class, () -> new Reward(1, false, Reward.Kind.CARD, 1000, "1"));
        assertThrows(RuntimeException.class, () -> new Tournament(" ", free(1), List.of()));
    }
}
