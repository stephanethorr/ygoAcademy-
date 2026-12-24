package com.ygoacademy.logic;

import com.google.gson.JsonObject;

import java.time.LocalDate;

/** Une ligne du palmarès : noms figés au moment de la victoire. */
public record Champion(LocalDate date, String tournament, String winners) {
    public static final int KEPT = 100;

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("date", date.toString());
        o.addProperty("tournament", tournament);
        o.addProperty("winners", winners);
        return o;
    }

    public static Champion fromJson(JsonObject o) {
        return new Champion(LocalDate.parse(o.get("date").getAsString()), o.get("tournament").getAsString(), o.get("winners").getAsString());
    }
}
