package com.ygoacademy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;

/** Réglages de {@code config/ygoacademy.json}, relus avec {@code /academie recharger}. */
public final class AcademyConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile AcademyConfig current = new AcademyConfig();

    /** Fuseau des classements du jour et de la semaine. */
    public String fuseau_horaire = "Europe/Paris";
    public int teleportation_delai_secondes = 30;
    /** Joueurs affichés par dortoir sur un hologramme. */
    public int hologramme_joueurs_par_dortoir = 5;
    /** Joueur attendu mais déconnecté : forfait après ce délai. */
    public int tournoi_absence_minutes = 5;
    /** Temps pour se préparer avant chaque duel de tournoi. */
    public int tournoi_delai_duel_secondes = 15;

    public static AcademyConfig get() { return current; }
    public ZoneId zone() { return ZoneId.of(fuseau_horaire); }

    /** @return false si le fichier est illisible : les réglages en cours sont gardés, le fichier n'est pas touché */
    public static boolean load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("ygoacademy.json");
        try {
            if (!Files.exists(file)) Files.writeString(file, GSON.toJson(new AcademyConfig()));
            AcademyConfig read = GSON.fromJson(Files.readString(file), AcademyConfig.class);
            read.zone();                                                       // fuseau inconnu : refusé ici
            read.teleportation_delai_secondes = Math.max(0, read.teleportation_delai_secondes);
            read.hologramme_joueurs_par_dortoir = Math.clamp(read.hologramme_joueurs_par_dortoir, 0, 20);
            read.tournoi_absence_minutes = Math.max(1, read.tournoi_absence_minutes);
            read.tournoi_delai_duel_secondes = Math.max(0, read.tournoi_delai_duel_secondes);
            current = read;
            return true;
        } catch (IOException | RuntimeException e) {
            AcademyMod.LOG.error("config/ygoacademy.json illisible, réglages précédents gardés", e);
            return false;
        }
    }
}
