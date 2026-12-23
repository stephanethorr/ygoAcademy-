package com.ygoacademy;

import com.ygoacademy.logic.AcademyState;
import com.ygoacademy.logic.Place;
import com.ygoacademy.logic.Tournament;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Lieu du tournoi : y amener les inscrits, puis leur proposer de revenir où ils étaient. */
final class Arena {
    private Arena() {}

    /** Déjà sur place : l'endroit où revenir reste celui d'avant la première venue. */
    private static final double ON_SITE = 64;

    private static AcademyState state() { return AcademyStore.state(); }

    /** Amène les inscrits connectés encore en course. @return combien sont venus */
    static int gather(MinecraftServer server, Tournament t) {
        return (int) server.getPlayerList().getPlayers().stream().filter(p -> t.active(p.getUUID())).filter(p -> bring(p) == null).count();
    }

    /** @return l'erreur à afficher, ou {@code null} si le joueur est arrivé */
    static Component bring(ServerPlayer player) {
        Place arena = state().arena;
        ServerLevel level = arena == null ? null : Dorms.level(player.level().getServer(), arena);
        if (level == null) return Component.translatable("ygoacademy.arena.error.not_set");
        if (Dorms.dueling(player.getUUID())) return Component.translatable("ygoacademy.dorm.error.dueling");
        move(player, level, arena);
        return null;
    }

    /** Téléporte en retenant d'où le joueur venait, pour le retour. */
    static void move(ServerPlayer player, ServerLevel level, Place arena) {
        boolean onSite = player.level() == level && player.distanceToSqr(arena.x(), arena.y(), arena.z()) < ON_SITE * ON_SITE;
        if (!onSite || !state().returns.containsKey(player.getUUID())) state().returns.put(player.getUUID(), Dorms.placeOf(player));
        AcademyStore.changed();
        Dorms.teleport(player, level, arena);
    }

    /** @return l'erreur à afficher, ou {@code null} si le joueur est revenu où il était */
    static Component back(ServerPlayer player) {
        Place place = state().returns.get(player.getUUID());
        if (place == null) return Component.translatable("ygoacademy.arena.error.no_return");
        if (Dorms.dueling(player.getUUID())) return Component.translatable("ygoacademy.dorm.error.dueling");
        state().returns.remove(player.getUUID());
        AcademyStore.changed();
        ServerLevel level = Dorms.level(player.level().getServer(), place);
        if (level == null) return Component.translatable("ygoacademy.arena.error.lost");
        Dorms.teleport(player, level, place);
        return null;
    }

    /** Message cliquable, seulement pour qui a été amené au tournoi. */
    static void offerReturn(ServerPlayer player) {
        if (!state().returns.containsKey(player.getUUID())) return;
        player.sendSystemMessage(Component.translatable("ygoacademy.arena.offer").append(Component.translatable("ygoacademy.arena.offer_button")
                .withStyle(s -> s.withColor(ChatFormatting.AQUA).withUnderlined(true).withClickEvent(new ClickEvent.RunCommand("/academie tournoi retour")))));
    }
}
