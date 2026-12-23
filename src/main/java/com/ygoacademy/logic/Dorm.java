package com.ygoacademy.logic;

import java.util.Locale;
import java.util.Optional;

/** Les trois dortoirs. {@code command} = mot tapé dans les commandes, {@code rgb} = couleur des écrans et hologrammes. */
public enum Dorm {
    RED("rouge", 0xFF5555),
    YELLOW("jaune", 0xFFFF55),
    BLUE("bleu", 0x5C8DFF);

    private final String command;
    private final int rgb;

    Dorm(String command, int rgb) { this.command = command; this.rgb = rgb; }

    public String command() { return command; }
    public int rgb() { return rgb; }
    /** Nom affiché : Slifer, Ra, Obélisque. */
    public String translationKey() { return "ygoacademy.dorm." + name().toLowerCase(Locale.ROOT); }

    public static Optional<Dorm> byCommand(String word) {
        for (Dorm d : values()) if (d.command.equalsIgnoreCase(word)) return Optional.of(d);
        return Optional.empty();
    }
}
