package com.ygoacademy.logic;

import com.google.gson.JsonObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Points de dortoir (rien à voir avec l'argent de YGOCraft). Chaque gain est rangé dans le dortoir où il a été gagné : changer
 * d'équipe ne le déplace pas. Les points donnés au dortoir lui-même sont rangés à part ({@link #DORM_ITSELF}).
 */
public final class Points {
    /** Ligne « Dortoir » : points qui ne viennent d'aucun joueur. */
    public static final UUID DORM_ITSELF = new UUID(0, 0);
    /** Borne des montants et des scores : aucun débordement possible. */
    public static final long MAX = 1_000_000_000_000L;

    public record PlayerLine(int rank, UUID player, long points) {}
    /** @param own points donnés au dortoir lui-même */
    public record DormLine(int rank, Dorm dorm, long points, long own, List<PlayerLine> players) {}

    private final Map<Period, Map<Dorm, Map<UUID, Long>>> scores = new EnumMap<>(Period.class);
    private LocalDate day, week;

    public Points(LocalDate today) {
        for (Period p : Period.values()) clear(p);
        day = today;
        week = monday(today);
    }

    private static LocalDate monday(LocalDate d) { return d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); }

    /** À appeler avec la date du fuseau choisi. @return true si le jour ou la semaine vient de repartir à zéro */
    public boolean rollover(LocalDate today) {
        boolean changed = false;
        if (today.isAfter(day)) { clear(Period.DAY); day = today; changed = true; }
        if (monday(today).isAfter(week)) { clear(Period.WEEK); week = monday(today); changed = true; }
        return changed;
    }

    public void clear(Period period) {
        Map<Dorm, Map<UUID, Long>> m = new EnumMap<>(Dorm.class);
        for (Dorm d : Dorm.values()) m.put(d, new HashMap<>());
        scores.put(period, m);
    }

    /** Ajoute (ou retire, si négatif) dans les trois périodes. */
    public void add(Dorm dorm, UUID who, long amount) {
        for (Period p : Period.values()) put(p, dorm, who, get(p, dorm, who) + clamp(amount));
    }

    /** Fixe les points rapportés par ce joueur à ce dortoir, pour une seule période. */
    public void setPlayer(Period period, Dorm dorm, UUID player, long value) { put(period, dorm, player, value); }

    /** Fixe le score du dortoir : l'écart va sur la ligne « Dortoir », les points des joueurs ne changent pas. */
    public void setDorm(Period period, Dorm dorm, long value) {
        put(period, dorm, DORM_ITSELF, clamp(value) - (total(period, dorm) - get(period, dorm, DORM_ITSELF)));
    }

    public long get(Period period, Dorm dorm, UUID who) { return scores.get(period).get(dorm).getOrDefault(who, 0L); }

    public long total(Period period, Dorm dorm) {
        return scores.get(period).get(dorm).values().stream().mapToLong(Long::longValue).sum();
    }

    private void put(Period p, Dorm d, UUID who, long value) {
        Map<UUID, Long> m = scores.get(p).get(d);
        long v = clamp(value);
        if (v == 0) m.remove(who); else m.put(who, v);
    }

    private static long clamp(long v) { return Math.clamp(v, -MAX, MAX); }

    /** Classement des dortoirs, et dans chacun des joueurs (membres actuels à 0 point compris). À égalité, même rang. */
    public List<DormLine> ranking(Period period, Roster roster) {
        List<Dorm> order = new ArrayList<>(List.of(Dorm.values()));
        order.sort(Comparator.comparingLong((Dorm d) -> total(period, d)).reversed().thenComparing(d -> d));
        List<DormLine> out = new ArrayList<>();
        for (Dorm d : order) {
            long points = total(period, d);
            int rank = 1 + (int) order.stream().filter(o -> total(period, o) > points).count();
            Set<UUID> who = new HashSet<>(roster.members(d));
            who.addAll(scores.get(period).get(d).keySet());
            who.remove(DORM_ITSELF);
            List<UUID> sorted = new ArrayList<>(who);
            sorted.sort(Comparator.comparingLong((UUID u) -> get(period, d, u)).reversed()
                    .thenComparing(u -> roster.name(u).toLowerCase(java.util.Locale.ROOT)).thenComparing(u -> u));
            List<PlayerLine> players = new ArrayList<>();
            for (int i = 0; i < sorted.size(); i++) {
                long pts = get(period, d, sorted.get(i));
                boolean tie = i > 0 && players.get(i - 1).points() == pts;
                players.add(new PlayerLine(tie ? players.get(i - 1).rank() : i + 1, sorted.get(i), pts));
            }
            out.add(new DormLine(rank, d, points, get(period, d, DORM_ITSELF), List.copyOf(players)));
        }
        return out;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("day", day.toString());
        o.addProperty("week", week.toString());
        scores.forEach((p, byDorm) -> {
            JsonObject po = new JsonObject();
            byDorm.forEach((d, m) -> {
                JsonObject dorm = new JsonObject();
                m.forEach((u, v) -> dorm.addProperty(u.toString(), v));
                po.add(d.name(), dorm);
            });
            o.add(p.name(), po);
        });
        return o;
    }

    public static Points fromJson(JsonObject o) {
        Points pts = new Points(LocalDate.parse(o.get("day").getAsString()));
        pts.week = LocalDate.parse(o.get("week").getAsString());
        for (Period p : Period.values())
            for (Dorm d : Dorm.values())
                o.getAsJsonObject(p.name()).getAsJsonObject(d.name()).entrySet()
                        .forEach(e -> pts.put(p, d, UUID.fromString(e.getKey()), e.getValue().getAsLong()));
        return pts;
    }
}
