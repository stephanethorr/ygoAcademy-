package com.ygoacademy;

import net.minecraft.network.chat.Component;

/** Nom affiché d'une règle de {@link com.ygoacademy.logic.Rules} ; Types, Attributs et cadres reprennent les mots de YGOCraft. */
public final class RuleText {
    private RuleText() {}

    /** Nom court, sous un titre « Magies » ou « Pièges ». */
    public static Component shortName(String rule) {
        for (String[] p : new String[][]{{"attribute_", "attribute"}, {"race_", "race"}, {"spell_", "spell_type"}, {"trap_", "trap_type"}})
            if (rule.startsWith(p[0])) return Component.translatable("ygocraft." + p[1] + "." + rule.substring(p[0].length()));
        return switch (rule) {
            case "spell", "trap", "atk", "def", "level", "main", "card", "card_1", "card_2", "effect", "normal" -> Component.translatable("ygoacademy.rule." + rule);
            default -> Component.translatable("ygocraft.frame." + rule);
        };
    }

    /** Nom compréhensible seul : « Magie Terrain ». */
    public static Component name(String rule) {
        if (rule.startsWith("spell_")) return Component.translatable("ygoacademy.rule.spell_of", shortName(rule));
        return rule.startsWith("trap_") ? Component.translatable("ygoacademy.rule.trap_of", shortName(rule)) : shortName(rule);
    }
}
