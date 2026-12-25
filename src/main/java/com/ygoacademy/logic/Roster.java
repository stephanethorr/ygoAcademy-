package com.ygoacademy.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.random.RandomGenerator;

/** Qui est dans quel dortoir (joueurs hors ligne compris), et le dernier pseudo connu de chacun. */
public final class Roster {
    private boolean started;
    private final Map<UUID, Dorm> dorms = new HashMap<>();
    private final Map<UUID, String> names = new HashMap<>();
    /** Joueurs retirés par un admin : ils ne sont pas replacés tout seuls à leur prochaine connexion. */
    private final Set<UUID> removed = new HashSet<>();

    public boolean started() { return started; }
    public Optional<Dorm> dormOf(UUID player) { return Optional.ofNullable(dorms.get(player)); }
    public String name(UUID player) { return names.getOrDefault(player, player.toString().substring(0, 8)); }
    public Collection<UUID> known() { return Collections.unmodifiableCollection(names.keySet()); }
    public Collection<String> knownNames() { return Collections.unmodifiableCollection(names.values()); }

    /** @return true si le pseudo était inconnu ou a changé */
    public boolean remember(UUID player, String name) {
        names.entrySet().removeIf(e -> e.getValue().equalsIgnoreCase(name) && !e.getKey().equals(player));   // pseudo repris par un autre
        return !name.equals(names.put(player, name));
    }

    public Optional<UUID> findByName(String name) {
        return names.entrySet().stream().filter(e -> e.getValue().equalsIgnoreCase(name)).map(Map.Entry::getKey).findFirst();
    }

    /** Membres d'un dortoir, triés par pseudo. */
    public List<UUID> members(Dorm dorm) {
        return dorms.entrySet().stream().filter(e -> e.getValue() == dorm).map(Map.Entry::getKey)
                .sorted(java.util.Comparator.comparing((UUID u) -> name(u).toLowerCase(java.util.Locale.ROOT)).thenComparing(u -> u)).toList();
    }

    public int size(Dorm dorm) { return (int) dorms.values().stream().filter(d -> d == dorm).count(); }

    /**
     * Répartit au hasard les joueurs connectés, puis les membres hors ligne déjà connus : au plus 1 joueur d'écart, à la fois
     * entre les connectés et au total.
     */
    public void distribute(Collection<UUID> online, RandomGenerator rng) {
        Set<UUID> offline = new LinkedHashSet<>(dorms.keySet());
        offline.removeAll(online);
        dorms.clear();
        removed.clear();
        started = true;
        for (Collection<UUID> group : List.of(online, offline)) {
            List<UUID> shuffled = new ArrayList<>(new LinkedHashSet<>(group));
            Collections.sort(shuffled);
            Collections.shuffle(shuffled, java.util.Random.from(rng));
            for (UUID u : shuffled) dorms.put(u, leastFilled(rng));
        }
    }

    /** Nouveau joueur : placé parmi les dortoirs les moins remplis. Vide s'il n'y a rien à faire. */
    public Optional<Dorm> placeNewcomer(UUID player, RandomGenerator rng) {
        if (!started || dorms.containsKey(player) || removed.contains(player)) return Optional.empty();
        Dorm d = leastFilled(rng);
        dorms.put(player, d);
        return Optional.of(d);
    }

    private Dorm leastFilled(RandomGenerator rng) {
        Map<Dorm, Integer> sizes = new EnumMap<>(Dorm.class);
        for (Dorm d : Dorm.values()) sizes.put(d, size(d));
        int min = Collections.min(sizes.values());
        List<Dorm> choices = sizes.entrySet().stream().filter(e -> e.getValue() == min).map(Map.Entry::getKey).toList();
        return choices.get(rng.nextInt(choices.size()));
    }

    /** Changement par un admin. N'active pas le placement automatique : seule la répartition le fait. */
    public void assign(UUID player, Dorm dorm) {
        dorms.put(player, dorm);
        removed.remove(player);
    }

    /** @return false si ce joueur n'avait pas de dortoir */
    public boolean remove(UUID player) {
        if (dorms.remove(player) == null) return false;
        removed.add(player);
        return true;
    }

    /** Plus aucune équipe, comme avant la première répartition. Les points ne changent pas. */
    public void reset() {
        started = false;
        dorms.clear();
        removed.clear();
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("started", started);
        JsonObject d = new JsonObject(), n = new JsonObject();
        dorms.forEach((u, dorm) -> d.addProperty(u.toString(), dorm.name()));
        names.forEach((u, name) -> n.addProperty(u.toString(), name));
        JsonArray r = new JsonArray();
        removed.forEach(u -> r.add(u.toString()));
        o.add("dorms", d);
        o.add("names", n);
        o.add("removed", r);
        return o;
    }

    public static Roster fromJson(JsonObject o) {
        Roster r = new Roster();
        r.started = o.get("started").getAsBoolean();
        o.getAsJsonObject("dorms").entrySet().forEach(e -> r.dorms.put(UUID.fromString(e.getKey()), Dorm.valueOf(e.getValue().getAsString())));
        o.getAsJsonObject("names").entrySet().forEach(e -> r.names.put(UUID.fromString(e.getKey()), e.getValue().getAsString()));
        for (JsonElement e : o.getAsJsonArray("removed")) r.removed.add(UUID.fromString(e.getAsString()));
        return r;
    }
}
