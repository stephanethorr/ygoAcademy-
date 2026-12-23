package com.ygoacademy.logic;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class LogicTest {
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 12, 23);

    private static UUID id(int n) { return new UUID(1, n); }
    private static List<UUID> ids(int from, int to) { return IntStream.range(from, to).mapToObj(LogicTest::id).toList(); }

    private static int gap(Roster r, List<UUID> among) {
        int[] n = new int[3];
        for (UUID u : among) n[r.dormOf(u).orElseThrow().ordinal()]++;
        return IntStream.of(n).max().getAsInt() - IntStream.of(n).min().getAsInt();
    }

    @Test void distributionIsBalancedForAnyNumberOfPlayers() {
        for (int n = 0; n <= 40; n++)
            for (int seed = 0; seed < 20; seed++) {
                Roster r = new Roster();
                r.distribute(ids(0, n), new SplittableRandom(seed));
                assertTrue(gap(r, ids(0, n)) <= 1);
            }
    }

    @Test void redistributionBalancesOnlineAndOfflineTogether() {
        for (int seed = 0; seed < 50; seed++) {
            Roster r = new Roster();
            r.distribute(ids(0, 11), new SplittableRandom(seed));
            r.distribute(ids(4, 9), new SplittableRandom(seed + 1));
            assertTrue(gap(r, ids(4, 9)) <= 1, "connectés");
            assertTrue(gap(r, ids(0, 11)) <= 1, "tous");
        }
    }

    @Test void distributionIsRandom() {
        assertEquals(3, IntStream.range(0, 50).mapToObj(s -> {
            Roster r = new Roster();
            r.distribute(ids(0, 5), new SplittableRandom(s));
            return r.dormOf(id(0)).orElseThrow();
        }).distinct().count());
    }

    @Test void newcomersFillTheSmallestDormAndKeepIt() {
        Roster r = new Roster();
        SplittableRandom rng = new SplittableRandom(1);
        assertTrue(r.placeNewcomer(id(1), rng).isEmpty(), "rien n'est lancé");
        r.assign(id(1), Dorm.RED);
        assertTrue(r.placeNewcomer(id(3), rng).isEmpty(), "un choix à la main n'active pas les équipes");
        r.distribute(List.of(), rng);
        r.assign(id(1), Dorm.RED);
        r.assign(id(2), Dorm.YELLOW);
        assertEquals(Dorm.BLUE, r.placeNewcomer(id(3), rng).orElseThrow());
        assertTrue(r.placeNewcomer(id(3), rng).isEmpty(), "garde son équipe");
        assertTrue(r.remove(id(3)));
        assertTrue(r.placeNewcomer(id(3), rng).isEmpty(), "retiré par un admin : pas replacé");
        r.reset();
        assertTrue(r.placeNewcomer(id(9), rng).isEmpty());
    }

    @Test void periodsRestartAtTheRightTime() {
        Points p = new Points(WEDNESDAY);
        p.add(Dorm.RED, id(1), 10);
        assertFalse(p.rollover(WEDNESDAY));
        assertTrue(p.rollover(LocalDate.of(2026, 12, 27)));                       // dimanche : même semaine
        assertEquals(0, p.total(Period.DAY, Dorm.RED));
        assertEquals(10, p.total(Period.WEEK, Dorm.RED));
        p.rollover(LocalDate.of(2026, 12, 28));                                   // lundi
        assertEquals(0, p.total(Period.WEEK, Dorm.RED));
        assertEquals(10, p.total(Period.TOTAL, Dorm.RED));
        assertFalse(p.rollover(WEDNESDAY), "horloge reculée : rien n'est effacé");
        p.add(Dorm.RED, id(1), 5);
        p.rollover(LocalDate.of(2027, 1, 1));                                     // nouvelle année, même semaine
        assertEquals(5, p.total(Period.WEEK, Dorm.RED));
    }

    @Test void pointsStayInTheDormWhereTheyWereEarned() {
        Roster r = new Roster();
        Points p = new Points(WEDNESDAY);
        r.assign(id(1), Dorm.RED);
        p.add(Dorm.RED, id(1), 30);
        r.assign(id(1), Dorm.BLUE);
        p.add(Dorm.BLUE, id(1), 5);
        assertEquals(30, p.total(Period.TOTAL, Dorm.RED));
        var ranking = p.ranking(Period.TOTAL, r);
        assertEquals(List.of(Dorm.RED, Dorm.BLUE, Dorm.YELLOW), ranking.stream().map(Points.DormLine::dorm).toList());
        assertEquals(30, ranking.getFirst().players().getFirst().points());
    }

    @Test void tiesShareTheSameRank() {
        Roster r = new Roster();
        Points p = new Points(WEDNESDAY);
        for (int i = 1; i <= 4; i++) r.assign(id(i), Dorm.RED);
        p.add(Dorm.RED, id(1), 7);
        p.add(Dorm.RED, id(2), 7);
        p.add(Dorm.RED, id(3), 2);
        p.add(Dorm.BLUE, Points.DORM_ITSELF, 16);
        var ranking = p.ranking(Period.DAY, r);
        assertEquals(List.of(1, 1, 3), ranking.stream().map(Points.DormLine::rank).toList());
        assertEquals(List.of(1, 1, 3, 4), ranking.getFirst().players().stream().map(Points.PlayerLine::rank).toList());
        var blue = ranking.stream().filter(l -> l.dorm() == Dorm.BLUE).findFirst().orElseThrow();
        assertEquals(16, blue.own());
        assertTrue(blue.players().isEmpty(), "la ligne « Dortoir » n'est pas un joueur");
    }

    @Test void settingADormKeepsPlayerPoints() {
        Points p = new Points(WEDNESDAY);
        p.add(Dorm.RED, id(1), 40);
        p.setDorm(Period.TOTAL, Dorm.RED, 100);
        assertEquals(100, p.total(Period.TOTAL, Dorm.RED));
        assertEquals(40, p.get(Period.TOTAL, Dorm.RED, id(1)));
        assertEquals(40, p.total(Period.WEEK, Dorm.RED), "les autres périodes ne changent pas");
        p.setPlayer(Period.TOTAL, Dorm.RED, id(1), 0);
        assertEquals(60, p.total(Period.TOTAL, Dorm.RED));
    }

    @Test void stateSurvivesARestart() {
        AcademyState s = new AcademyState(WEDNESDAY);
        s.roster.distribute(ids(0, 7), new SplittableRandom(3));
        s.roster.remember(id(1), "Jaden");
        s.roster.remove(id(2));
        s.points.add(Dorm.YELLOW, id(1), 12);
        s.points.setDorm(Period.WEEK, Dorm.BLUE, -4);
        Place here = new Place("minecraft:overworld", 1.5, 64, -3, 90, 10);
        s.dormPlaces.put(Dorm.BLUE, here);
        s.addHologram(Period.DAY, here);
        s.addHologram(Period.DAY, here);
        s.gifts.add(Gift.money(id(1), -50));
        s.gifts.add(Gift.card(id(3), 46986414L, 2));
        assertEquals(s.toJson(), AcademyState.fromJson(s.toJson()).toJson());
        s.holograms.remove(1);
        assertEquals(1, s.addHologram(Period.WEEK, here).id(), "le numéro libéré est repris");
    }

    @Test void aNameTakenByAnotherPlayerIsForgotten() {
        Roster r = new Roster();
        r.remember(id(1), "Zane");
        r.remember(id(2), "zane");
        assertEquals(id(2), r.findByName("ZANE").orElseThrow());
    }

    @Test void logicNeverImportsMinecraft() throws Exception {
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/com/ygoacademy/logic"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList())
                if (Files.readString(f).matches("(?s).*import (static )?(net\\.minecraft|net\\.fabricmc)\\..*")) bad.add(f.toString());
        }
        assertEquals(List.of(), bad);
    }
}
