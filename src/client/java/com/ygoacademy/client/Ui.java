package com.ygoacademy.client;

import com.ygoacademy.logic.Dorm;
import com.ygocraft.mod.client.api.Theme;
import com.ygocraft.mod.client.duel.DuelLayout.Rect;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** Style commun des écrans de l'académie : celui de YGOCraft ({@link Theme}, « Tombeau du Pharaon »), et les couleurs des trois dortoirs. */
final class Ui {
    private Ui() {}

    static final int GOLD = Theme.GOLD, GOLD_DARK = Theme.GOLD_DARK, TEXT = Theme.TEXT, DIM = Theme.DIM, FADED = 0xFF8A7A66;
    /** Boutons : ce qui agit (lapis), ce qui retire ou supprime (ocre) ; {@link #GOLD} = ordinaire ; autre couleur = liseré à gauche. */
    static final int GO = 0xFF2F5FC4, STOP = 0xFFB5432A;

    static int color(Dorm d) { return 0xFF000000 | d.rgb(); }

    /** Couleur assombrie : {@code percent} de l'originale, opaque. */
    static int shade(int color, int percent) {
        int r = (color >> 16 & 255) * percent / 100, g = (color >> 8 & 255) * percent / 100, b = (color & 255) * percent / 100;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) { Theme.panel(g, new Rect(x, y, w, h), true); }

    static void slot(GuiGraphicsExtractor g, int x, int y, int w, int h) { Theme.inset(g, new Rect(x, y, w, h)); }

    /** Blason de 11 × 13 du dortoir, avec son rang. */
    static void crest(GuiGraphicsExtractor g, Font font, int x, int y, int color, String mark) {
        for (int row = 0; row < 13; row++) {
            int inset = row < 8 ? 0 : row - 7;
            g.fill(x + inset, y + row, x + 11 - inset, y + row + 1, GOLD);
            if (row > 0 && inset < 5) g.fill(x + inset + 1, y + row, x + 10 - inset, y + row + 1, shade(color, 100 - row * 4));
        }
        g.text(font, mark, x + 6 - font.width(mark) / 2, y + 2, Theme.INK, false);
    }

    static String cut(Font font, String s, int width) {
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, width - font.width("…")) + "…";
    }

    /** Bouton de pierre ; {@code accent} = son rôle ou son liseré ({@link #GO}), {@code selected} = choix en cours. */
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
            var style = accent == STOP ? Theme.Style.DANGER : selected ? Theme.Style.ON : accent == GO ? Theme.Style.MAIN : Theme.Style.STD;
            boolean edge = accent != GOLD && accent != GO && accent != STOP;
            Rect r = new Rect(getX(), getY(), getWidth(), getHeight());
            Theme.buttonBack(g, r, style, active, active && isHoveredOrFocused());
            if (edge) g.fill(r.x() + 2, r.y() + 2, r.x() + 6, r.y() + r.h() - 2, active ? accent : shade(accent, 45));
            Theme.label(g, net.minecraft.client.Minecraft.getInstance().font, getMessage(), edge ? new Rect(r.x() + 5, r.y(), r.w() - 5, r.h()) : r,
                    !active ? 0xFF9A8B78 : style == Theme.Style.STD ? 0xFF3A2712 : 0xFFFFF6DF, active && style != Theme.Style.STD);
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
