package com.ygoacademy.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.ygocraft.core.deck.Deck;
import com.ygocraft.engine.card.Attribute;
import com.ygocraft.engine.card.CardData;
import com.ygocraft.engine.card.MonsterData;
import com.ygocraft.engine.card.MonsterFrame;
import com.ygocraft.engine.card.MonsterRace;
import com.ygocraft.engine.card.SpellType;
import com.ygocraft.engine.card.TrapType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.LongFunction;

/**
 * Règles d'un tournoi, en plus de celles du serveur.
 *
 * @param banned catégories interdites, parmi {@link #CATEGORIES}, {@link #ATTRIBUTES} et {@link #RACES}
 * @param ranges {@code atk}, {@code def}, {@code level}, {@code main} : bornes comprises, {@link #NONE} = pas de borne
 * @param cards  banlist personnalisée : carte → exemplaires permis (0, 1 ou 2)
 * @param lp     LP de départ, 0 = ceux du serveur
 * @param bestOf 1 ou 3 manches
 * @param banlist celle du serveur, {@code cards}, ou les deux
 */
public record Rules(Set<String> banned, Range atk, Range def, Range level, Range main, Map<Long, Integer> cards, int lp, int bestOf, Banlist banlist) {
    public enum Banlist { SERVER, CUSTOM, BOTH }

    public static final int NONE = -1, MAX_CARDS = 500, MAX_LP = 99_999;
    public static final List<String> CATEGORIES = List.of("fusion", "ritual", "synchro", "xyz", "link", "pendulum", "effect", "normal",
            "spell", "spell_normal", "spell_quick_play", "spell_continuous", "spell_equip", "spell_field", "spell_ritual",
            "trap", "trap_normal", "trap_continuous", "trap_counter");
    public static final List<String> ATTRIBUTES = names("attribute_", Attribute.values()), RACES = names("race_", MonsterRace.values());

    public record Range(int min, int max) {
        public static final Range ANY = new Range(NONE, NONE);
        boolean allows(int v) { return (min == NONE || v >= min) && (max == NONE || v <= max); }
    }

    /** Carte refusée et pourquoi ({@code reason} = catégorie, « atk », « def », « level », « card » ou « card_1 » / « card_2 » exemplaires) ; {@code cardId} 0 = taille du deck. */
    public record Problem(long cardId, String reason) {}

    public Rules {
        if (bestOf != 1 && bestOf != 3) throw new IllegalArgumentException("bestOf");
        if (lp < 0 || lp > MAX_LP) throw new IllegalArgumentException("lp");
        banned = Set.copyOf(banned);
        cards = Map.copyOf(cards);
        if (cards.values().stream().anyMatch(n -> n < 0 || n > 2)) throw new IllegalArgumentException("cards");
    }

    private static List<String> names(String prefix, Enum<?>[] values) {
        return java.util.Arrays.stream(values).map(v -> prefix + lower(v)).toList();
    }

    private static String lower(Enum<?> e) { return e.name().toLowerCase(java.util.Locale.ROOT); }

    /** Raison du refus de cette carte, hors banlist, ou {@code null}. */
    public String refusal(CardData c) {
        List<String> is = new ArrayList<>();
        MonsterData m = c.monster();
        if (c.isMonster()) {
            if (m.frame() != MonsterFrame.EFFECT && m.frame() != MonsterFrame.PENDULUM) is.add(lower(m.frame()));
            if (m.isPendulum()) is.add("pendulum");
            if (c.needsScript()) is.add("effect");
            is.add("attribute_" + lower(m.attribute()));
            is.add("race_" + lower(m.race()));
        }
        if (c.isSpell()) { is.add("spell"); is.add("spell_" + lower(c.spellType())); }
        if (c.isTrap()) { is.add("trap"); is.add("trap_" + lower(c.trapType())); }
        for (String s : is) if (banned.contains(s)) return s;
        if (!c.isMonster()) return null;
        // ATK / DEF « ? » : aucune borne ne s'applique ; un Lien n'a pas de DEF, un Xyz ou un Lien pas de Niveau
        if (m.atk() != MonsterData.UNKNOWN_STAT && !atk.allows(m.atk())) return "atk";
        if (!m.isLink() && m.def() != MonsterData.UNKNOWN_STAT && !def.allows(m.def())) return "def";
        return m.hasLevel() && !level.allows(m.level()) ? "level" : null;
    }

    /** Tout ce qui ne va pas dans ce deck (le Side Deck ne sert pas en tournoi). Vide = accepté. */
    public List<Problem> check(Deck deck, LongFunction<CardData> catalog) {
        List<Problem> out = new ArrayList<>();
        if (!main.allows(deck.main().size())) out.add(new Problem(0, "main"));
        // plusieurs illustrations d'une carte comptent ensemble : tout se compare par c.id()
        Map<Long, Integer> limits = new HashMap<>(), copies = new LinkedHashMap<>();
        if (banlist != Banlist.SERVER) cards.forEach((id, n) -> { if (catalog.apply(id) != null) limits.merge(catalog.apply(id).id(), n, Math::min); });
        for (List<Long> part : List.of(deck.main(), deck.extra()))
            for (long id : part) {
                CardData c = catalog.apply(id);
                if (c != null) copies.merge(c.id(), 1, Integer::sum);
                else if (!out.contains(new Problem(id, "card"))) out.add(new Problem(id, "card"));
            }
        copies.forEach((id, n) -> {
            int limit = limits.getOrDefault(id, Integer.MAX_VALUE);
            String why = n > limit ? limit == 0 ? "card" : "card_" + limit : refusal(catalog.apply(id));
            if (why != null) out.add(new Problem(id, why));
        });
        return out;
    }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        JsonArray b = new JsonArray();
        JsonObject c = new JsonObject();
        new TreeSet<>(banned).forEach(b::add);
        new TreeMap<>(cards).forEach((id, n) -> c.addProperty(Long.toString(id), n));
        o.add("banned", b);
        o.add("limits", c);
        o.addProperty("banlist", banlist.name());
        write(o, "atk", atk);
        write(o, "def", def);
        write(o, "level", level);
        write(o, "main", main);
        o.addProperty("lp", lp);
        o.addProperty("best_of", bestOf);
        return o;
    }

    private static void write(JsonObject o, String key, Range r) {
        JsonArray a = new JsonArray();
        a.add(r.min());
        a.add(r.max());
        o.add(key, a);
    }

    /** @throws RuntimeException si une valeur n'est pas permise (le texte peut venir d'un client) */
    public static Rules fromJson(JsonObject o) {
        Set<String> banned = new TreeSet<>();
        for (var e : o.getAsJsonArray("banned")) {
            String s = e.getAsString();
            if (!CATEGORIES.contains(s) && !ATTRIBUTES.contains(s) && !RACES.contains(s)) throw new IllegalArgumentException(s);
            banned.add(s);
        }
        Map<Long, Integer> cards = new HashMap<>();
        if (o.has("limits")) o.getAsJsonObject("limits").entrySet().forEach(e -> cards.put(Long.parseLong(e.getKey()), e.getValue().getAsInt()));
        else for (var e : o.getAsJsonArray("cards")) cards.put(e.getAsLong(), 0);          // sauvegardes d'avant le choix de la banlist
        if (cards.size() > MAX_CARDS) throw new IllegalArgumentException("too many cards");
        return new Rules(banned, read(o, "atk"), read(o, "def"), read(o, "level"), read(o, "main"), cards,
                o.get("lp").getAsInt(), o.get("best_of").getAsInt(),
                o.has("banlist") ? Banlist.valueOf(o.get("banlist").getAsString()) : Banlist.BOTH);
    }

    private static Range read(JsonObject o, String key) {
        JsonArray a = o.getAsJsonArray(key);
        Range r = new Range(a.get(0).getAsInt(), a.get(1).getAsInt());
        if (r.min() < NONE || r.max() < NONE || r.max() != NONE && r.min() > r.max()) throw new IllegalArgumentException(key);
        return r;
    }
}
