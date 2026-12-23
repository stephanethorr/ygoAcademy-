package com.ygoacademy.logic;

import com.google.gson.JsonObject;

import java.util.UUID;

/**
 * Un don à remettre à un joueur, tout de suite ou à sa prochaine connexion.
 *
 * @param amount montant (négatif = retrait) ou nombre d'exemplaires
 * @param ref    numéro de carte ou code d'extension, vide pour de l'argent
 */
public record Gift(UUID id, UUID player, Kind kind, long amount, String ref) {
    public enum Kind { MONEY, CARD, BOOSTER }

    public static Gift money(UUID player, long amount) { return new Gift(UUID.randomUUID(), player, Kind.MONEY, amount, ""); }
    public static Gift card(UUID player, long cardId, int count) { return new Gift(UUID.randomUUID(), player, Kind.CARD, count, Long.toString(cardId)); }
    public static Gift booster(UUID player, String set, int count) { return new Gift(UUID.randomUUID(), player, Kind.BOOSTER, count, set); }

    public JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("id", id.toString());
        o.addProperty("player", player.toString());
        o.addProperty("kind", kind.name());
        o.addProperty("amount", amount);
        o.addProperty("ref", ref);
        return o;
    }

    /** « card » : dons enregistrés par la toute première version. */
    public static Gift fromJson(JsonObject o) {
        return new Gift(UUID.fromString(o.get("id").getAsString()), UUID.fromString(o.get("player").getAsString()),
                Kind.valueOf(o.get("kind").getAsString()), o.get("amount").getAsLong(), (o.has("ref") ? o.get("ref") : o.get("card")).getAsString());
    }
}
