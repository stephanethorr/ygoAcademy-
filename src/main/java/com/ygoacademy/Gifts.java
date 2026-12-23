package com.ygoacademy;

import com.ygoacademy.logic.Gift;
import com.ygocraft.core.booster.BoosterDefinition;
import com.ygocraft.mod.api.YgoApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Argent, cartes et boosters : chaque don passe par la file sauvegardée, puis part dès que le profil YGOCraft du joueur est chargé. */
public final class Gifts {
    private Gifts() {}

    static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> { if (server.getTickCount() % 20 == 0) deliver(server); });
    }

    public static void send(MinecraftServer server, List<Gift> gifts) {
        AcademyStore.state().gifts.addAll(gifts);
        AcademyStore.changed();
        deliver(server);
    }

    private static void deliver(MinecraftServer server) {
        List<Gift> queue = AcademyStore.state().gifts;
        if (queue.isEmpty()) return;
        List<Gift> done = new ArrayList<>();
        for (Gift g : queue) {
            ServerPlayer player = server.getPlayerList().getPlayer(g.player());
            if (player != null && give(player, g)) done.add(g);
        }
        if (queue.removeAll(done)) AcademyStore.changed();
    }

    /**
     * YGOCraft retient le numéro du don : jamais remis deux fois, même après un crash.
     * @return false si le don doit rester en attente (profil pas encore chargé, carte ou booster absent ou verrouillé)
     */
    private static boolean give(ServerPlayer player, Gift g) {
        YgoApi api = YgoApi.get();
        UUID id = player.getUUID();
        var profile = api.onlineProfile(id).orElse(null);
        if (profile == null) return false;
        int count = g.kind() == Gift.Kind.MONEY ? 0 : (int) g.amount();
        var booster = g.kind() == Gift.Kind.BOOSTER ? booster(g.ref()).orElse(null) : null;
        if (g.kind() == Gift.Kind.BOOSTER && booster == null) return false;
        long before = profile.wallet();
        var result = api.grantOnce(id, g.id().toString(), g.kind() == Gift.Kind.MONEY ? g.amount() : 0,
                g.kind() == Gift.Kind.CARD ? Map.of(Long.parseLong(g.ref()), count) : Map.of(),
                booster == null ? Map.of() : Map.of(booster.id(), count), "ygoacademy");
        if (result == YgoApi.GrantResult.ALREADY_APPLIED) return true;
        if (result != YgoApi.GrantResult.APPLIED) return false;
        player.sendSystemMessage(switch (g.kind()) {
            case MONEY -> Component.translatable(g.amount() >= 0 ? "ygoacademy.gift.money" : "ygoacademy.gift.money_taken",
                    Math.abs(profile.wallet() - before));                                 // 0 et plafond de YGOCraft compris
            case CARD -> Component.translatable("ygoacademy.gift.card", count, AcademyNet.cardName(Long.parseLong(g.ref())));
            case BOOSTER -> Component.translatable("ygoacademy.gift.booster", count, booster.name());
        });
        AcademyMod.LOG.info("Gift {} to {}: {} {} {}", g.id(), player.getScoreboardName(), g.kind(), g.amount(), g.ref());
        return true;
    }

    /** Booster que l'on peut donner, par son identifiant ou par le code de son extension (« LOB », anciennes sauvegardes comprises). */
    static Optional<BoosterDefinition> booster(String ref) {
        List<BoosterDefinition> all = YgoApi.get().giveableBoosters();
        return all.stream().filter(d -> d.id().equals(ref)).findFirst()
                .or(() -> all.stream().filter(d -> d.sets().size() == 1 && d.sets().getFirst().equalsIgnoreCase(ref)).findFirst());
    }
}
