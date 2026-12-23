package com.ygoacademy.logic;

import com.google.gson.JsonObject;

/** Une position enregistrée : dimension, coordonnées et orientation. */
public record Place(String dimension, double x, double y, double z, float yaw, float pitch) {
    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("dimension", dimension);
        o.addProperty("x", x);
        o.addProperty("y", y);
        o.addProperty("z", z);
        o.addProperty("yaw", yaw);
        o.addProperty("pitch", pitch);
        return o;
    }

    public static Place fromJson(JsonObject o) {
        return new Place(o.get("dimension").getAsString(), o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble(),
                o.get("yaw").getAsFloat(), o.get("pitch").getAsFloat());
    }
}
