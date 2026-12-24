package com.ygoacademy.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.ygocraft.mod.client.api.YgoClientApi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.ygoacademy.client.BaseScreen.BTN;
import static com.ygoacademy.client.BaseScreen.tr;

/** « Mes decks » : à gauche les decks du joueur, à droite le verdict, les raisons du refus et les cartes. */
final class DeckPreview {
    private static final int LIST = 110, CARD_W = 24, CARD_H = 35, LINE = 11;

    private final AcademyScreen s;
    private JsonArray decks;
    private int chosen = -1, listScroll, scroll, max, x, y, w;

    DeckPreview(AcademyScreen screen) { s = screen; }

    /** @return vrai si l'écran doit être reconstruit */
    boolean receive(JsonObject json) {
        JsonArray now = json.getAsJsonArray("decks");
        if (now.equals(decks)) return false;
        decks = now;
        return true;
    }

    void init(int left, int top, int width) {
        x = left;
        y = top;
        w = width;
        if (decks == null) return;
        if (chosen < 0 || chosen >= decks.size()) {                // à l'ouverture : le deck actif
            chosen = 0;
            for (int i = 0; i < decks.size(); i++) if (deck(i).get("active").getAsBoolean()) chosen = i;
        }
        int visible = (s.bottom() - y) / (BTN + 2);
        listScroll = Math.clamp(listScroll, 0, Math.max(0, decks.size() - visible));
        for (int i = 0; i < Math.min(visible, decks.size()); i++) {
            int at = listScroll + i;
            JsonObject d = deck(at);
            boolean ok = d.getAsJsonArray("problems").isEmpty();
            String mark = (ok ? "✔ " : "✕ ") + (d.get("active").getAsBoolean() ? "★ " : "");
            s.button(x, y + i * (BTN + 2), LIST, Component.literal(mark + d.get("name").getAsString()), ok ? 0xFF55DD77 : 0xFFFF6666,
                    at == chosen, true, () -> { chosen = at; scroll = 0; s.refresh(); });
        }
    }

    private JsonObject deck(int i) { return decks.get(i).getAsJsonObject(); }

    void wheel(int step, double mouseX) {
        if (mouseX < x + LIST) listScroll = Math.max(0, listScroll + step);
        else scroll = Math.clamp(scroll + step * 18, 0, max);
    }

    void draw(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        int px = x + LIST + 4, pw = w - LIST - 4, ph = s.bottom() - y;
        Ui.slot(g, px, y, pw, ph);
        if (decks == null || decks.isEmpty()) {
            g.centeredText(font, tr(decks == null ? "ui.decks_loading" : "ui.decks_none"), px + pw / 2, y + 12, Ui.DIM);
            return;
        }
        if (chosen < 0 || chosen >= decks.size()) return;
        JsonObject d = deck(chosen);
        JsonArray problems = d.getAsJsonArray("problems");
        Set<Long> bad = new HashSet<>();
        for (JsonElement e : d.getAsJsonArray("bad")) bad.add(e.getAsLong());
        g.enableScissor(px + 1, y + 1, px + pw - 1, y + ph - 1);
        int cy = y + 5 - scroll;
        g.text(font, tr(problems.isEmpty() ? "ui.deck_ok" : "ui.deck_refused"), px + 5, cy, problems.isEmpty() ? 0xFF55DD77 : 0xFFFF6666, false);
        cy += LINE;
        boolean active = d.get("active").getAsBoolean();
        g.text(font, Ui.cut(font, tr(active ? "ui.deck_active" : "ui.deck_inactive").getString(), pw - 10), px + 5, cy, active ? Ui.GOLD : Ui.DIM, false);
        cy += LINE;
        for (JsonElement p : problems) {
            Component problem = ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, p).getOrThrow();
            List<FormattedCharSequence> lines = font.split(Component.literal("• ").append(problem), pw - 12);
            for (FormattedCharSequence line : lines) {
                g.text(font, line, px + 5, cy, 0xFFFFB0B0, false);
                cy += LINE;
            }
        }
        long hovered = 0;
        int perRow = (pw - 8) / (CARD_W + 2);
        for (String part : List.of("main", "extra", "side")) {
            List<Long> cards = new ArrayList<>();
            for (JsonElement e : d.getAsJsonArray(part)) cards.add(e.getAsLong());
            if (cards.isEmpty()) continue;
            g.text(font, tr("ui.deck_" + part, cards.size()), px + 5, cy + 3, Ui.GOLD, false);
            cy += LINE + 4;
            for (int i = 0; i < cards.size(); i++) {
                long id = cards.get(i);
                int cx = px + 5 + i % perRow * (CARD_W + 2), ry = cy + i / perRow * (CARD_H + 2);
                if (ry + CARD_H < y || ry > y + ph) continue;      // hors du cadre : ni dessinée ni chargée
                YgoClientApi.drawCard(g, id, cx, ry, CARD_W, CARD_H);
                if (bad.contains(id)) {
                    g.fill(cx, ry, cx + CARD_W, ry + CARD_H, 0x60FF2020);
                    g.outline(cx - 1, ry - 1, CARD_W + 2, CARD_H + 2, 0xFFFF4040);
                }
                if (mouseX >= cx && mouseX < cx + CARD_W && mouseY >= Math.max(ry, y) && mouseY < Math.min(ry + CARD_H, y + ph)) hovered = id;
            }
            cy += (cards.size() + perRow - 1) / perRow * (CARD_H + 2);
        }
        g.disableScissor();
        max = Math.max(0, cy + scroll + 3 - (y + ph));
        scroll = Math.min(scroll, max);
        if (hovered != 0) g.setTooltipForNextFrame(font, Component.literal(YgoClientApi.cardName(hovered)), mouseX, mouseY);
    }
}
