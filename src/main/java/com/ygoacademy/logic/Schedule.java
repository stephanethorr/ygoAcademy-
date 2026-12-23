package com.ygoacademy.logic;

import com.google.gson.JsonObject;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.MonthDay;

/**
 * Un tournoi programmé : une fois, chaque jour ou chaque semaine.
 *
 * @param draft       le tournoi tel que préparé à l'écran (nom, règles, récompenses, format)
 * @param day         jour de la semaine, seulement pour « chaque semaine »
 * @param openMinutes ouverture des inscriptions avant le lancement
 * @param next        prochain lancement, à l'heure du fuseau des réglages
 */
public record Schedule(int id, JsonObject draft, Repeat repeat, DayOfWeek day, LocalTime time, int openMinutes, LocalDateTime next) {
    public enum Repeat { ONCE, DAILY, WEEKLY }

    public static final int MAX = 20, MAX_OPEN = 24 * 60;

    public Schedule {
        if (openMinutes < 1 || openMinutes > MAX_OPEN) throw new IllegalArgumentException("open " + openMinutes);
        if (repeat == Repeat.WEEKLY && day == null) throw new IllegalArgumentException("day");
        if (repeat != Repeat.WEEKLY) day = null;
    }

    /** Premier moment strictement après {@code from} qui respecte l'heure et le jour. */
    public static LocalDateTime after(LocalDateTime from, DayOfWeek day, LocalTime time) {
        LocalDateTime t = from.toLocalDate().atTime(time);
        while (!t.isAfter(from) || day != null && t.getDayOfWeek() != day) t = t.plusDays(1);
        return t;
    }

    /** Prochain « jj/mm » à cette heure, cette année ou une suivante. */
    public static LocalDateTime on(LocalDateTime from, String date, LocalTime time) {
        String[] d = date.split("/");
        MonthDay when = MonthDay.of(Integer.parseInt(d[1]), Integer.parseInt(d[0]));
        for (int year = from.getYear(); ; year++) {
            if (!when.isValidYear(year)) continue;                  // 29 février
            LocalDateTime t = when.atYear(year).atTime(time);
            if (t.isAfter(from)) return t;
        }
    }

    /** L'heure de s'inscrire est venue. */
    public boolean due(LocalDateTime now) { return !now.isBefore(next.minusMinutes(openMinutes)); }

    /** La fois suivante, après le lancement prévu et après maintenant (serveur resté éteint) ; {@code null} s'il n'y en a pas. */
    public Schedule following(LocalDateTime now) {
        if (repeat == Repeat.ONCE) return null;
        return new Schedule(id, draft, repeat, day, time, openMinutes, after(now.isAfter(next) ? now : next, day, time));
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.add("draft", draft);
        o.addProperty("repeat", repeat.name());
        if (day != null) o.addProperty("day", day.name());
        o.addProperty("time", time.toString());
        o.addProperty("open", openMinutes);
        o.addProperty("next", next.toString());
        return o;
    }

    public static Schedule fromJson(JsonObject o) {
        return new Schedule(o.get("id").getAsInt(), o.getAsJsonObject("draft"), Repeat.valueOf(o.get("repeat").getAsString()),
                o.has("day") ? DayOfWeek.valueOf(o.get("day").getAsString()) : null, LocalTime.parse(o.get("time").getAsString()),
                o.get("open").getAsInt(), LocalDateTime.parse(o.get("next").getAsString()));
    }
}
