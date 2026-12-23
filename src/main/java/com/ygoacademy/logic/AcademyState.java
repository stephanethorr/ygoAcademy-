package com.ygoacademy.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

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
    /** Tournoi en cours, ou le dernier terminé ; {@code null} s'il n'y en a pas. */
    public Tournament tournament;
    /** Lieu du tournoi, {@code null} si non défini, et où était chaque joueur avant d'y être téléporté. */
    public Place arena;
    public final Map<UUID, Place> returns = new HashMap<>();
    /** Jeux de règles enregistrés, par nom. */
    public final Map<String, Rules> presets = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    /** Tournois programmés, par numéro. */
    public final Map<Integer, Schedule> schedules = new TreeMap<>();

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
        if (tournament != null) o.add("tournament", tournament.toJson());
        if (arena != null) o.add("arena", arena.toJson());
        JsonObject back = new JsonObject();
        returns.forEach((u, p) -> back.add(u.toString(), p.toJson()));
        o.add("returns", back);
        JsonObject rules = new JsonObject();
        presets.forEach((name, l) -> rules.add(name, l.toJson()));
        o.add("presets", rules);
        JsonArray planned = new JsonArray();
        schedules.values().forEach(p -> planned.add(p.toJson()));
        o.add("schedules", planned);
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
        if (o.has("tournament")) s.tournament = Tournament.fromJson(o.getAsJsonObject("tournament"));
        if (o.has("arena")) s.arena = Place.fromJson(o.getAsJsonObject("arena"));
        if (o.has("returns")) o.getAsJsonObject("returns").entrySet().forEach(e -> s.returns.put(UUID.fromString(e.getKey()), Place.fromJson(e.getValue().getAsJsonObject())));
        if (o.has("presets")) o.getAsJsonObject("presets").entrySet().forEach(e -> s.presets.put(e.getKey(), Rules.fromJson(e.getValue().getAsJsonObject())));
        if (o.has("schedules")) for (JsonElement e : o.getAsJsonArray("schedules")) {
            Schedule p = Schedule.fromJson(e.getAsJsonObject());
            s.schedules.put(p.id(), p);
        }
        return s;
    }
}
