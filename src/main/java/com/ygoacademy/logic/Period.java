package com.ygoacademy.logic;

import java.util.Locale;
import java.util.Optional;

/** Périodes des classements. */
public enum Period {
    TOTAL("total"), WEEK("semaine"), DAY("jour");

    private final String command;

    Period(String command) { this.command = command; }

    public String command() { return command; }
    public String translationKey() { return "ygoacademy.period." + name().toLowerCase(Locale.ROOT); }

    public static Optional<Period> byCommand(String word) {
        for (Period p : values()) if (p.command.equalsIgnoreCase(word)) return Optional.of(p);
        return Optional.empty();
    }
}
