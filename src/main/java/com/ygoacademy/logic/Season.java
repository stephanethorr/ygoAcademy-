package com.ygoacademy.logic;

import com.google.gson.JsonObject;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Une saison (un mois) terminée.
 *
 * @param points score de chaque dortoir
 * @param best   meilleur joueur, vide si personne n'a marqué
 */
public record Season(YearMonth month, Map<Dorm, Long> points, String best) {
    public static final int KEPT = 60;

    /** Dortoirs en tête ; aucun si personne n'a marqué. */
    public List<Dorm> winners() {
        long top = points.values().stream().mapToLong(Long::longValue).max().orElse(0);
        List<Dorm> out = new ArrayList<>();
        if (top > 0) points.forEach((d, p) -> { if (p == top) out.add(d); });
        return out;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject(), scores = new JsonObject();
        points.forEach((d, p) -> scores.addProperty(d.name(), p));
        o.addProperty("month", month.toString());
        o.add("points", scores);
        o.addProperty("best", best);
        return o;
    }

    public static Season fromJson(JsonObject o) {
        Map<Dorm, Long> points = new EnumMap<>(Dorm.class);
        o.getAsJsonObject("points").entrySet().forEach(e -> points.put(Dorm.valueOf(e.getKey()), e.getValue().getAsLong()));
        return new Season(YearMonth.parse(o.get("month").getAsString()), points, o.get("best").getAsString());
    }
}
