package com.ygoacademy;

import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Place;
import com.ygocraft.mod.api.YgoApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Points d'arrivée des dortoirs et téléportation. */
public final class Dorms {
    private Dorms() {}

    private static final Map<UUID, Long> lastTeleport = new HashMap<>();

    static void init() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> lastTeleport.clear());
    }

    public static Place placeOf(ServerPlayer p) {
        return new Place(p.level().dimension().identifier().toString(), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
    }

    /** Dimension de cette position, ou {@code null} si elle n'existe plus. */
    static ServerLevel level(MinecraftServer server, Place place) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(place.dimension())));
    }

    static boolean dueling(UUID player) { return YgoApi.get().isDueling(player); }

    static void teleport(ServerPlayer player, ServerLevel level, Place place) {
        player.teleportTo(level, place.x(), place.y(), place.z(), Set.of(), place.yaw(), place.pitch(), true);
    }

    /** @return l'erreur à afficher, ou {@code null} si le joueur est arrivé */
    public static Component teleportHome(ServerPlayer player) {
        Dorm dorm = AcademyStore.state().roster.dormOf(player.getUUID()).orElse(null);
        if (dorm == null) return Component.translatable("ygoacademy.dorm.error.no_team");
        Place place = AcademyStore.state().dormPlaces.get(dorm);
        ServerLevel level = place == null ? null : level(player.level().getServer(), place);
        if (level == null) return Component.translatable("ygoacademy.dorm.error.not_set", Teams.name(dorm));
        if (dueling(player.getUUID())) return Component.translatable("ygoacademy.dorm.error.dueling");
        long now = System.nanoTime() / 1_000_000_000L;
        Long last = lastTeleport.get(player.getUUID());
        long wait = last == null ? 0 : last + AcademyConfig.get().teleportation_delai_secondes - now;
        if (wait > 0) return Component.translatable("ygoacademy.dorm.error.cooldown", wait);
        teleport(player, level, place);
        lastTeleport.put(player.getUUID(), now);
        return null;
    }
}
