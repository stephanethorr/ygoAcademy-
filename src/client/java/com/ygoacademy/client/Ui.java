package com.ygoacademy.client;

import com.ygoacademy.logic.Dorm;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** Style commun des écrans de l'académie : bleu nuit, filets or, couleurs des trois dortoirs. */
final class Ui {
    private Ui() {}

    static final int GOLD = 0xFFFFC83D, GOLD_DARK = 0xFF8A6A1E, TEXT = 0xFFFFFFFF, DIM = 0xFFA0A8B8,
            NIGHT = 0xF20B1024, NIGHT_LIGHT = 0xF21A2344, SLOT = 0xFF111832, SLOT_LINE = 0xFF2C3868;

    static int color(Dorm d) { return 0xFF000000 | d.rgb(); }

    /** Couleur assombrie : {@code percent} de l'originale, opaque. */
    static int shade(int color, int percent) {
        int r = (color >> 16 & 255) * percent / 100, g = (color >> 8 & 255) * percent / 100, b = (color & 255) * percent / 100;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x + 3, y + 3, x + w + 3, y + h + 3, 0x70000000);
        g.fillGradient(x, y, x + w, y + h, NIGHT_LIGHT, NIGHT);
        g.outline(x, y, w, h, GOLD);
        g.outline(x + 2, y + 2, w - 4, h - 4, GOLD_DARK);
    }

    static void slot(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, SLOT);
        g.outline(x, y, w, h, SLOT_LINE);
    }

    /** Blason de 11 × 13 du dortoir, avec son rang. */
    static void crest(GuiGraphicsExtractor g, Font font, int x, int y, int color, String mark) {
        for (int row = 0; row < 13; row++) {
            int inset = row < 8 ? 0 : row - 7;
            g.fill(x + inset, y + row, x + 11 - inset, y + row + 1, GOLD);
            if (row > 0 && inset < 5) g.fill(x + inset + 1, y + row, x + 10 - inset, y + row + 1, shade(color, 100 - row * 4));
        }
        g.text(font, mark, x + 6 - font.width(mark) / 2, y + 2, 0xFF101424, false);
    }

    static String cut(Font font, String s, int width) {
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, width - font.width("…")) + "…";
    }

    /** Bouton plat ; {@code accent} = couleur du filet et du survol, {@code selected} = choix en cours. */
    static final class Btn extends AbstractButton {
        private final Runnable press;
        private final int accent;
        private final boolean selected;

        Btn(int x, int y, int w, int h, Component label, int accent, boolean selected, Runnable press) {
            super(x, y, w, h, label);
            this.accent = accent;
            this.selected = selected;
            this.press = press;
        }

        @Override public void onPress(InputWithModifiers input) { press.run(); }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            boolean lit = active && isHoveredOrFocused();
            int base = active ? accent : 0xFF4A5068;
            g.fillGradient(x, y, x + w, y + h, shade(base, selected ? 60 : lit ? 45 : 28), shade(base, selected ? 38 : lit ? 28 : 15));
            g.outline(x, y, w, h, selected || lit ? base : shade(base, 60));
            g.centeredText(font, cut(font, getMessage().getString(), w - 6), x + w / 2, y + (h - 8) / 2, active ? TEXT : 0xFF7A8096);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
