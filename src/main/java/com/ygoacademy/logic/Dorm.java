package com.ygoacademy.logic;

import java.util.Locale;
import java.util.Optional;

/** Les trois dortoirs. {@code command} = couleur tapée dans les commandes, {@code team} = nom tapé dans {@code /academie team}, {@code rgb} = couleur des écrans et hologrammes. */
public enum Dorm {
    RED("rouge", "slifer", 0xFF5555),
    YELLOW("jaune", "ra", 0xFFFF55),
    BLUE("bleu", "obelisque", 0x5C8DFF);

    private final String command, team;
    private final int rgb;

    Dorm(String command, String team, int rgb) { this.command = command; this.team = team; this.rgb = rgb; }

    public String command() { return command; }
    public String team() { return team; }
    public int rgb() { return rgb; }
    /** Nom affiché : Slifer, Ra, Obélisque. */
    public String translationKey() { return "ygoacademy.dorm." + name().toLowerCase(Locale.ROOT); }

    public static Optional<Dorm> byCommand(String word) {
        for (Dorm d : values()) if (d.command.equalsIgnoreCase(word)) return Optional.of(d);
        return Optional.empty();
    }
}
