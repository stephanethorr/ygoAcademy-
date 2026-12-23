package com.ygoacademy;

import com.ygoacademy.logic.Gift;
import com.ygocraft.engine.card.CardData;
import com.ygocraft.mod.api.YgoApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Argent et cartes : chaque don passe par la file sauvegardée, puis part dès que le profil YGOCraft du joueur est chargé. */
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

    // shortcut: un crash dans les secondes qui suivent un don peut le perdre ou le doubler ; passer à YgoApi.grantOnce (besoin B4)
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

    /** @return false si le don doit rester en attente (profil pas encore chargé, carte absente du serveur) */
    private static boolean give(ServerPlayer player, Gift g) {
        YgoApi api = YgoApi.get();
        UUID id = player.getUUID();
        var profile = api.onlineProfile(id).orElse(null);
        if (profile == null) return false;
        switch (g.kind()) {
            case MONEY -> {
                long before = profile.wallet();
                api.addCurrency(id, Math.max(g.amount(), -before), "ygoacademy");        // un retrait s'arrête à 0
                long delta = profile.wallet() - before;                                   // plafond de YGOCraft compris
                player.sendSystemMessage(Component.translatable(g.amount() >= 0 ? "ygoacademy.gift.money" : "ygoacademy.gift.money_taken",
                        Math.abs(delta)));
            }
            case CARD -> {
                CardData card = api.cards().find(Long.parseLong(g.ref())).orElse(null);
                if (card == null) return false;
                api.grantCards(id, Long.parseLong(g.ref()), (int) g.amount(), "ygoacademy");
                player.sendSystemMessage(Component.translatable("ygoacademy.gift.card", g.amount(), card.name()));
            }
            case BOOSTER -> { return false; }          // shortcut: YGOCraft ne sait pas encore donner un booster, le don attend (besoin B3)
        }
        AcademyMod.LOG.info("Gift {} to {}: {} {} {}", g.id(), player.getScoreboardName(), g.kind(), g.amount(), g.ref());
        return true;
    }
}
