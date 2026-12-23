package com.ygoacademy;

import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Roster;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.TeamColor;

import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Dortoirs des joueurs. Leur couleur et leur nom ([Slifer] Pseudo) passent par les équipes de Minecraft, qui s'appliquent
 * toutes seules au-dessus de la tête, dans la liste des joueurs et dans le chat.
 */
public final class Teams {
    private Teams() {}

    static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(Teams::sync);
        ServerPlayConnectionEvents.JOIN.register((listener, sender, server) -> onJoin(listener.getPlayer()));
    }

    private static Roster roster() { return AcademyStore.state().roster; }

    public static MutableComponent name(Dorm dorm) {
        return Component.translatable(dorm.translationKey()).withStyle(s -> s.withColor(dorm.rgb()));
    }

    private static void onJoin(ServerPlayer player) {
        UUID id = player.getUUID();
        boolean renamed = roster().remember(id, player.getScoreboardName());
        Optional<Dorm> placed = roster().placeNewcomer(id, new SplittableRandom());
        if (renamed || placed.isPresent()) changed(player.level().getServer());
        placed.ifPresent(d -> welcome(player, d));
    }

    private static void welcome(ServerPlayer player, Dorm dorm) {
        player.sendSystemMessage(Component.translatable("ygoacademy.team.welcome", name(dorm)));
    }

    /** Après toute modification des équipes. */
    static void changed(MinecraftServer server) {
        AcademyStore.changed();
        sync(server);
    }

    public static void distribute(MinecraftServer server) {
        List<ServerPlayer> online = server.getPlayerList().getPlayers();
        roster().distribute(online.stream().map(ServerPlayer::getUUID).toList(), new SplittableRandom());
        changed(server);
        for (ServerPlayer p : online) roster().dormOf(p.getUUID()).ifPresent(d -> welcome(p, d));
    }

    /** Recopie les dortoirs dans les équipes de Minecraft ; ne touche que les trois équipes de l'add-on. */
    private static void sync(MinecraftServer server) {
        var board = server.getScoreboard();
        for (Dorm d : Dorm.values()) {
            String id = "ygoacademy_" + d.command();
            PlayerTeam team = board.getPlayerTeam(id);
            if (team == null) team = board.addPlayerTeam(id);
            team.setDisplayName(Component.translatable(d.translationKey()));
            team.setColor(Optional.of(switch (d) {
                case RED -> TeamColor.RED;
                case YELLOW -> TeamColor.YELLOW;
                case BLUE -> TeamColor.BLUE;
            }));
            team.setPlayerPrefix(Component.literal("[").append(Component.translatable(d.translationKey())).append("] ")
                    .withStyle(s -> s.withColor(d.rgb()).withBold(true)));
            List<String> members = roster().members(d).stream().map(roster()::name).toList();
            for (String old : List.copyOf(team.getPlayers())) if (!members.contains(old)) board.removePlayerFromTeam(old, team);
            for (String name : members) if (!team.getPlayers().contains(name)) board.addPlayerToTeam(name, team);
        }
    }
}
