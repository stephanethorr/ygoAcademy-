package com.ygoacademy;

import com.ygoacademy.logic.Dorm;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;

import java.util.List;
import java.util.UUID;

/** Ce qui rend un tournoi vivant : rappels avec un son, grand titre et feux d'artifice pour les vainqueurs. */
final class Party {
    private Party() {}

    /** Les fusées explosent bien au-dessus : une explosion à moins de 5 blocs blesserait. */
    private static final int HEIGHT = 8;

    static void remind(MinecraftServer server, String tournament, int minutes) {
        Component text = Component.translatable(minutes == 1 ? "ygoacademy.remind.one" : "ygoacademy.remind", tournament, minutes)
                .withStyle(ChatFormatting.GOLD);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.sendSystemMessage(text);
            p.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_BELL, SoundSource.MASTER, p.getX(), p.getY(), p.getZ(), 1, 1, 0));
        }
    }

    static void victory(MinecraftServer server, String winners, String tournament, List<UUID> players) {
        var title = new ClientboundSetTitleTextPacket(Component.literal(winners).withStyle(ChatFormatting.GOLD));
        var subtitle = new ClientboundSetSubtitleTextPacket(Component.translatable("ygoacademy.victory", tournament));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.connection.send(subtitle);
            p.connection.send(title);
        }
        for (UUID id : players) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p == null) continue;
            int color = AcademyStore.state().roster.dormOf(id).map(Dorm::rgb).orElse(0xFFC83D);
            ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
            rocket.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(
                    new FireworkExplosion(FireworkExplosion.Shape.LARGE_BALL, IntList.of(color & 0xFFFFFF), IntList.of(0xFFFFFF), true, true))));
            for (int dx = -3; dx <= 3; dx += 3)
                p.level().addFreshEntity(new FireworkRocketEntity(p.level(), p.getX() + dx, p.getY() + HEIGHT, p.getZ(), rocket.copy()));
        }
    }
}
