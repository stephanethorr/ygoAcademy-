package com.ygoacademy.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.ygocraft.mod.client.api.Theme;
import com.ygocraft.mod.client.api.YgoClientApi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** « Mes decks » : les decks du joueur à gauche, le verdict et les cartes au milieu, la fiche de la carte survolée à droite. */
public final class DeckScreen extends BaseScreen {
    private static final int CARD_W = 24, CARD_H = 35, LINE = 11;          // cartes en 59:86

    private final AcademyScreen parent;
    private JsonArray decks;
    private int chosen = -1, listScroll, deckScroll, max, ct, list, mid, midW, side;
    /** Dernière carte survolée : sa fiche reste affichée, pour pouvoir en faire défiler le texte. */
    private long shown;

    DeckScreen(AcademyScreen parent) {
        super(tr("ui.my_decks"));
        this.parent = parent;
    }

    @Override
    void receiveDecks(JsonObject json) {
        JsonArray now = json.getAsJsonArray("decks");
        if (now.equals(decks)) return;
        decks = now;
        refresh();
    }

    @Override void receiveView(JsonObject json) { parent.receiveView(json); }

    @Override
    public void tick() {
        super.tick();
        if (minecraft.player.tickCount % 20 == 0) request("decks", "");
    }

    @Override public void onClose() { minecraft.gui.setScreen(parent); }

    @Override
    protected void init() {
        w = Math.min(width - 12, 540);
        h = Math.min(height - 12, 320);
        x = (width - w) / 2;
        y = (height - h) / 2;
        ct = y + 24;
        list = w < 400 ? 80 : 100;                                 // petite fenêtre : colonnes resserrées
        side = Math.clamp(w * 36 / 100, 112, 190);
        mid = x + PAD + list + 4;
        midW = x + w - PAD - side - 4 - mid;
        button(x + PAD, y + 4, 50, tr("ui.back"), Ui.GOLD, false, true, this::onClose);
        if (decks == null) request("decks", "");
        if (decks == null || decks.isEmpty()) return;
        if (chosen < 0 || chosen >= decks.size()) {                // à l'ouverture : le deck actif
            chosen = 0;
            for (int i = 0; i < decks.size(); i++) if (deck(i).get("active").getAsBoolean()) chosen = i;
        }
        JsonObject picked = deck(chosen);
        boolean usable = !picked.get("active").getAsBoolean() && picked.getAsJsonArray("problems").isEmpty();
        String id = picked.get("id").getAsString();
        button(x + PAD, bottom() - BTN, list, tr("ui.deck_use"), Ui.GO, false, usable, () -> { command("tournoi deck " + id); request("decks", ""); });
        int visible = (bottom() - BTN - 3 - ct) / (BTN + 2);
        listScroll = Math.clamp(listScroll, 0, Math.max(0, decks.size() - visible));
        for (int i = 0; i < Math.min(visible, decks.size()); i++) {
            int at = listScroll + i;
            JsonObject d = deck(at);
            boolean ok = d.getAsJsonArray("problems").isEmpty();
            String mark = (ok ? "✔ " : "✕ ") + (d.get("active").getAsBoolean() ? "★ " : "");
            button(x + PAD, ct + i * (BTN + 2), list, Component.literal(mark + d.get("name").getAsString()), ok ? Theme.GREEN : Theme.RED,
                    at == chosen, true, () -> { chosen = at; deckScroll = 0; refresh(); });
        }
    }

    private JsonObject deck(int i) { return decks.get(i).getAsJsonObject(); }

    @Override
    void wheel(int step, double mouseX) {
        if (mouseX < mid) listScroll = Math.max(0, listScroll + step);
        else if (mouseX < mid + midW) deckScroll = Math.clamp(deckScroll + step * 18, 0, max);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawFrame(g, title);
        int ph = bottom() - ct, sx = x + w - PAD - side;
        Ui.slot(g, mid, ct, midW, ph);
        Ui.slot(g, sx, ct, side, ph);
        if (decks == null || decks.isEmpty())
            g.centeredText(font, tr(decks == null ? "ui.decks_loading" : "ui.decks_none"), mid + midW / 2, ct + 12, Ui.DIM);
        else if (chosen >= 0 && chosen < decks.size()) drawDeck(g, mouseX, mouseY);
        if (shown == 0) {
            int ly = ct + 12;
            for (FormattedCharSequence line : font.split(tr("ui.deck_hover"), side - 12)) {
                g.text(font, line, sx + 6, ly, Ui.DIM, false);
                ly += LINE;
            }
        }
        drawFooter(g, Component.empty(), Ui.DIM);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (shown != 0) drawSheet(g, shown, sx + 2, ct + 2, side - 4, ph - 4, "ui.deck_scroll_hint");
    }

    private void drawDeck(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int px = mid, pw = midW, ph = bottom() - ct;
        JsonObject d = deck(chosen);
        JsonArray problems = d.getAsJsonArray("problems");
        Set<Long> bad = new HashSet<>();
        for (JsonElement e : d.getAsJsonArray("bad")) bad.add(e.getAsLong());
        g.enableScissor(px + 1, ct + 1, px + pw - 1, ct + ph - 1);
        int cy = ct + 5 - deckScroll;
        for (FormattedCharSequence line : font.split(tr(problems.isEmpty() ? "ui.deck_ok" : "ui.deck_refused"), pw - 10)) {
            g.text(font, line, px + 5, cy, problems.isEmpty() ? Theme.GREEN : Theme.RED, false);
            cy += LINE;
        }
        boolean active = d.get("active").getAsBoolean();
        for (FormattedCharSequence line : font.split(tr(active ? "ui.deck_active" : "ui.deck_inactive"), pw - 10)) {
            g.text(font, line, px + 5, cy, active ? Ui.GOLD : Ui.DIM, false);
            cy += LINE;
        }
        for (JsonElement p : problems) {
            Component problem = ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, p).getOrThrow();
            for (FormattedCharSequence line : font.split(Component.literal("• ").append(problem), pw - 10)) {
                g.text(font, line, px + 5, cy, 0xFFFFB0B0, false);
                cy += LINE;
            }
        }
        int perRow = Math.max(1, (pw - 8) / (CARD_W + 2));
        for (String part : List.of("main", "extra", "side")) {
            List<Long> cards = new ArrayList<>();
            for (JsonElement e : d.getAsJsonArray(part)) cards.add(e.getAsLong());
            if (cards.isEmpty()) continue;
            g.text(font, Ui.cut(font, tr("ui.deck_" + part, cards.size()).getString(), pw - 10), px + 5, cy + 3, Ui.GOLD, false);
            cy += LINE + 4;
            for (int i = 0; i < cards.size(); i++) {
                long id = cards.get(i);
                int cx = px + 5 + i % perRow * (CARD_W + 2), ry = cy + i / perRow * (CARD_H + 2);
                if (ry + CARD_H < ct || ry > ct + ph) continue;      // hors du cadre : ni dessinée ni chargée
                YgoClientApi.drawFullCard(g, id, cx, ry, CARD_W, CARD_H);
                if (bad.contains(id)) {
                    g.fill(cx, ry, cx + CARD_W, ry + CARD_H, 0x60FF2020);
                    g.outline(cx - 1, ry - 1, CARD_W + 2, CARD_H + 2, 0xFFFF4040);
                }
                if (mouseX >= cx && mouseX < cx + CARD_W && mouseY >= Math.max(ry, ct) && mouseY < Math.min(ry + CARD_H, ct + ph)) shown = id;
            }
            cy += (cards.size() + perRow - 1) / perRow * (CARD_H + 2);
        }
        g.disableScissor();
        max = Math.max(0, cy + deckScroll + 3 - (ct + ph));
        deckScroll = Math.min(deckScroll, max);
    }
}
