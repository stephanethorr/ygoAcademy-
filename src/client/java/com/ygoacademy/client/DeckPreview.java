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
    private static final int LIST = 110, CARD_W = 24, CARD_H = 35, LINE = 11;          // cartes en 59:86
    private static final int DETAIL_W = 170, DETAIL_H = 270, DETAIL_STEP = 12;

    private final AcademyScreen s;
    private JsonArray decks;
    private int chosen = -1, listScroll, scroll, max, x, y, w;

    private long hovered, detailed;
    private int textScroll, textMax;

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
        if (decks.isEmpty()) return;
        JsonObject picked = deck(chosen);
        boolean usable = !picked.get("active").getAsBoolean() && picked.getAsJsonArray("problems").isEmpty();
        String id = picked.get("id").getAsString();
        s.button(x, s.bottom() - BTN, LIST, tr("ui.deck_use"), Ui.GOLD, false, usable, () -> { s.command("tournoi deck " + id); s.request("decks", ""); });
        int visible = (s.bottom() - BTN - 3 - y) / (BTN + 2);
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

    /** Sur une carte, Maj + molette fait défiler son texte. */
    void wheel(int step, double mouseX, boolean shift) {
        if (shift && hovered != 0) textScroll = Math.clamp(textScroll + step * DETAIL_STEP, 0, textMax);
        else if (mouseX < x + LIST) listScroll = Math.max(0, listScroll + step);
        else scroll = Math.clamp(scroll + step * 18, 0, max);
    }

    void draw(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        hovered = 0;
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
                YgoClientApi.drawFullCard(g, id, cx, ry, CARD_W, CARD_H);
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
    }

    /** La fiche de la carte survolée, comme dans la création de deck, du côté opposé à la souris. À dessiner en dernier. */
    void drawDetail(GuiGraphicsExtractor g, int mouseX, int screenWidth, int screenHeight) {
        if (hovered == 0) return;
        if (hovered != detailed) { detailed = hovered; textScroll = 0; }
        int dw = DETAIL_W, dh = Math.min(DETAIL_H, screenHeight - 8);
        int dx = mouseX > screenWidth / 2 ? 4 : screenWidth - dw - 4;
        textMax = YgoClientApi.drawCardDetail(g, hovered, dx, (screenHeight - dh) / 2, dw, dh, textScroll);
        textScroll = Math.clamp(textScroll, 0, textMax);
        if (textMax > 0) g.text(s.getFont(), tr("ui.deck_scroll_hint"), dx + 2, (screenHeight + dh) / 2 - 9, Ui.GOLD, true);
    }
}
