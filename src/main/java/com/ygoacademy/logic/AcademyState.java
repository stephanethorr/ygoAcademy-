package com.ygoacademy.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Tout ce que l'add-on sauvegarde, en un seul fichier. Thread serveur uniquement. */
public final class AcademyState {
    public static final int FORMAT = 1;

    /** Un classement en texte flottant. */
    public record Hologram(int id, Period period, Place place) {}

    public final Roster roster;
    public final Points points;
    public final Map<Dorm, Place> dormPlaces = new EnumMap<>(Dorm.class);
    public final Map<Integer, Hologram> holograms = new TreeMap<>();
    public final List<Gift> gifts = new ArrayList<>();

    public AcademyState(LocalDate today) { this(new Roster(), new Points(today)); }

    private AcademyState(Roster roster, Points points) { this.roster = roster; this.points = points; }

    /** Nouvel hologramme, avec le plus petit numéro libre. */
    public Hologram addHologram(Period period, Place place) {
        int id = 1;
        while (holograms.containsKey(id)) id++;
        Hologram h = new Hologram(id, period, place);
        holograms.put(id, h);
        return h;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("format", FORMAT);
        o.add("roster", roster.toJson());
        o.add("points", points.toJson());
        JsonObject places = new JsonObject();
        dormPlaces.forEach((d, p) -> places.add(d.name(), p.toJson()));
        o.add("dorm_places", places);
        JsonArray holos = new JsonArray(), pending = new JsonArray();
        holograms.values().forEach(h -> {
            JsonObject e = new JsonObject();
            e.addProperty("id", h.id());
            e.addProperty("period", h.period().name());
            e.add("place", h.place().toJson());
            holos.add(e);
        });
        gifts.forEach(g -> pending.add(g.toJson()));
        o.add("holograms", holos);
        o.add("gifts", pending);
        return o;
    }

    public static AcademyState fromJson(JsonObject o) {
        int format = o.get("format").getAsInt();
        if (format != FORMAT) throw new IllegalArgumentException("unknown save format " + format);
        AcademyState s = new AcademyState(Roster.fromJson(o.getAsJsonObject("roster")), Points.fromJson(o.getAsJsonObject("points")));
        o.getAsJsonObject("dorm_places").entrySet().forEach(e -> s.dormPlaces.put(Dorm.valueOf(e.getKey()), Place.fromJson(e.getValue().getAsJsonObject())));
        for (JsonElement e : o.getAsJsonArray("holograms")) {
            JsonObject h = e.getAsJsonObject();
            int id = h.get("id").getAsInt();
            s.holograms.put(id, new Hologram(id, Period.valueOf(h.get("period").getAsString()), Place.fromJson(h.getAsJsonObject("place"))));
        }
        for (JsonElement e : o.getAsJsonArray("gifts")) s.gifts.add(Gift.fromJson(e.getAsJsonObject()));
        return s;
    }
}
