package com.ygoacademy;

import com.google.gson.JsonParser;
import com.ygoacademy.logic.AcademyState;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** État de l'académie du monde ouvert : {@code <monde>/ygoacademy/academy.json}, écrit hors du thread serveur. */
public final class AcademyStore {
    private AcademyStore() {}

    private static AcademyState state;
    private static Path file;
    private static ExecutorService writer;
    private static volatile boolean dirty;
    private static int revision;

    public static AcademyState state() { return state; }
    /** Change à chaque modification : les hologrammes ne se redessinent que si besoin. */
    public static int revision() { return revision; }

    public static void changed() { dirty = true; revision++; }

    public static LocalDate today() { return LocalDate.now(AcademyConfig.get().zone()); }

    static void init() {
        ServerLifecycleEvents.SERVER_STARTING.register(AcademyStore::load);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 20 != 0) return;
            if (state.points.rollover(today())) changed();
            save();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> close());
    }

    private static void load(MinecraftServer server) {
        AcademyConfig.load();
        writer = Executors.newSingleThreadExecutor(r -> new Thread(r, "YGO Academy save"));
        file = server.getWorldPath(LevelResource.ROOT).resolve("ygoacademy").resolve("academy.json");
        dirty = false;
        try {
            Files.createDirectories(file.getParent());
            state = Files.exists(file) ? AcademyState.fromJson(JsonParser.parseString(Files.readString(file)).getAsJsonObject())
                    : new AcademyState(today());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            // ne jamais repartir de zéro en silence : l'admin choisit (réparer le fichier ou le déplacer)
            throw new IllegalStateException("Sauvegarde illisible, répare ou déplace ce fichier : " + file, e);
        }
        AcademyMod.LOG.info("YGO Academy: state loaded");
    }

    private static void save() {
        if (!dirty) return;
        dirty = false;
        String json = state.toJson().toString();
        Path target = file;
        writer.execute(() -> {
            try {
                Path tmp = target.resolveSibling("academy.json.tmp");
                Files.writeString(tmp, json);
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                AcademyMod.LOG.error("Could not save {}", target, e);
                dirty = true;                                               // nouvel essai à la prochaine seconde
            }
        });
    }

    private static void close() {
        if (writer == null) return;
        save();
        writer.shutdown();
        try {
            if (!writer.awaitTermination(30, TimeUnit.SECONDS)) AcademyMod.LOG.error("Save still running after 30 s");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        writer = null;
    }
}
