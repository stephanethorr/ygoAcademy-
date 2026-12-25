package com.ygoacademy.logic;

import com.google.gson.JsonObject;

/**
 * Récompense prévue à la création du tournoi.
 *
 * @param place 1 = vainqueur, 2 = finaliste, 3 et 4 = petite finale, 5 / 9 / 17 = éliminés en quarts (5e-8e), huitièmes (9e-16e)
 *              ou seizièmes (17e-32e), 0 = tous les participants
 * @param dorm  false = au joueur ; true = à tout son dortoir (points : une fois au dortoir ; le reste : à chaque membre)
 * @param ref   numéro de carte ou booster, vide pour l'argent et les points
 */
public record Reward(int place, boolean dorm, Kind kind, long amount, String ref) {
    public enum Kind { MONEY, POINTS, CARD, BOOSTER }

    /** Dans l'ordre affiché. */
    public static final java.util.List<Integer> PLACES = java.util.List.of(1, 2, 3, 4, 5, 9, 17, 0);

    public Reward {
        if (!PLACES.contains(place)) throw new IllegalArgumentException("place " + place);
        long max = kind == Kind.CARD || kind == Kind.BOOSTER ? 99 : Points.MAX;
        if (amount < 1 || amount > max) throw new IllegalArgumentException("amount " + amount);
        if (kind == Kind.CARD) Long.parseLong(ref);
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("place", place);
        o.addProperty("dorm", dorm);
        o.addProperty("kind", kind.name());
        o.addProperty("amount", amount);
        o.addProperty("ref", ref);
        return o;
    }

    public static Reward fromJson(JsonObject o) {
        return new Reward(o.get("place").getAsInt(), o.get("dorm").getAsBoolean(), Kind.valueOf(o.get("kind").getAsString()),
                o.get("amount").getAsLong(), o.get("ref").getAsString());
    }
}
