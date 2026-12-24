package com.ygoacademy;

import com.ygoacademy.logic.AcademyState;
import com.ygoacademy.logic.Period;
import com.ygoacademy.logic.Points;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Classements en texte flottant. L'état sauvegardé fait foi : l'entité n'est jamais écrite dans le monde, donc jamais en double. */
public final class Holograms {
    private Holograms() {}

    private static final class Floating extends Display.TextDisplay {
        Floating(Level level) {
            super(EntityTypes.TEXT_DISPLAY, level);
            setBillboardConstraints(BillboardConstraints.VERTICAL);
            setBrightnessOverride(Brightness.FULL_BRIGHT);
            setBackgroundColor(0xB0101424);
            setLineWidth(400);
            setViewRange(1.5f);
        }

        @Override public boolean shouldBeSaved() { return false; }
    }

    private static final Map<Integer, Floating> shown = new HashMap<>();
    private static int drawnRevision = -1;

    static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> { if (server.getTickCount() % 20 == 0) update(server); });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { shown.clear(); drawnRevision = -1; });
    }

    /** Fait réapparaître les hologrammes des chunks chargés et remet les textes à jour. */
    static void update(MinecraftServer server) {
        AcademyState state = AcademyStore.state();
        shown.entrySet().removeIf(e -> {
            if (!state.holograms.containsKey(e.getKey())) e.getValue().discard();
            return e.getValue().isRemoved();
        });
        boolean redraw = drawnRevision != AcademyStore.revision();
        drawnRevision = AcademyStore.revision();
        for (AcademyState.Hologram h : state.holograms.values()) {
            Floating entity = shown.get(h.id());
            var at = h.place();
            if (entity != null && (entity.getX() != at.x() || entity.getY() != at.y() || entity.getZ() != at.z()
                    || entity.level() != Dorms.level(server, at))) {
                entity.discard();
                entity = null;
            }
            boolean fresh = entity == null;
            if (fresh) {
                ServerLevel level = Dorms.level(server, at);
                if (level == null || !level.areEntitiesLoaded(ChunkPos.pack(BlockPos.containing(at.x(), at.y(), at.z())))) continue;
                entity = new Floating(level);
                entity.setPos(at.x(), at.y(), at.z());
            }
            if (fresh || redraw) entity.setText(h.period() == null ? champions() : text(h.period()));
            if (fresh && entity.level().addFreshEntity(entity)) shown.put(h.id(), entity);
        }
    }

    /** Les derniers vainqueurs de tournois. */
    static MutableComponent champions() {
        var list = AcademyStore.state().champions;
        MutableComponent all = Component.empty().append(Component.translatable("ygoacademy.champions.title").withStyle(s -> s.withColor(0xFFC83D).withBold(true)));
        if (list.isEmpty()) all.append("\n\n").append(Component.translatable("ygoacademy.champions.none"));
        for (int i = list.size() - 1; i >= Math.max(0, list.size() - 10); i--) {
            var c = list.get(i);
            all.append("\n").append(Component.translatable("ygoacademy.champions.line", DATE.format(c.date()), c.winners(), c.tournament()));
        }
        return all;
    }

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yy");

    /** Classement complet en texte : hologrammes, et réponse à la console. */
    static MutableComponent text(Period period) {
        AcademyState state = AcademyStore.state();
        int top = AcademyConfig.get().hologramme_joueurs_par_dortoir;
        MutableComponent out = Component.translatable("ygoacademy.ranking.title", Component.translatable(period.translationKey()))
                .withStyle(s -> s.withColor(0xFFC83D).withBold(true));
        MutableComponent all = Component.empty().append(out);
        for (Points.DormLine dorm : state.points.ranking(period, state.roster)) {
            all.append("\n\n").append(Component.translatable("ygoacademy.ranking.dorm", dorm.rank(),
                    Component.translatable(dorm.dorm().translationKey()), number(dorm.points())).withStyle(s -> s.withColor(dorm.dorm().rgb()).withBold(true)));
            List<Points.PlayerLine> players = dorm.players();
            for (Points.PlayerLine p : players.subList(0, Math.min(top, players.size())))
                all.append("\n").append(Component.translatable("ygoacademy.ranking.player", p.rank(), state.roster.name(p.player()), number(p.points())));
            if (players.size() > top)
                all.append("\n").append(Component.translatable("ygoacademy.ranking.more", players.size() - top).withStyle(s -> s.withColor(0xA0A8B8)));
        }
        return all;
    }

    /** 12500 → « 12 500 ». */
    static String number(long n) { return String.format(java.util.Locale.ROOT, "%,d", n).replace(',', ' '); }
}
