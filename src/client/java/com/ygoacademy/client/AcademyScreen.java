package com.ygoacademy.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ygoacademy.AcademyNet;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Period;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Écran de l'académie : classements pour tous, et trois onglets d'administration. Il n'affiche que ce que le serveur envoie, et
 * agit seulement par les commandes {@code /academie}.
 */
public final class AcademyScreen extends Screen {
    public enum Tab { RANKING, GIVE, TEAMS, HOLOGRAMS }
    private enum Kind { POINTS, MONEY, CARD }

    private static final int PAD = 8, BTN = 16, ROW = 12, MESSAGE_TICKS = 120;

    private JsonObject view;
    private Tab tab = Tab.RANKING;
    private Period period;
    private Kind kind = Kind.POINTS;
    /** Cible choisie : pseudo, ou mot de commande d'un dortoir. */
    private String targetPlayer;
    private Dorm targetDorm;
    private String playerFilter = "", cardFilter = "", amount = "10";
    private JsonArray cards = new JsonArray();
    private long card;
    private String confirming;
    private int scroll, cardScroll, ticks, messageTicks;
    private Component message;
    private int x, y, w, h, top;                                   // cadre ; top = sous les onglets

    public AcademyScreen(JsonObject view, Period period) {
        super(Component.translatable("ygoacademy.ui.title"));
        this.view = view;
        this.period = period;
    }

    void receive(JsonObject json) {
        if (json.get("type").getAsString().equals("cards")) {
            if (!json.get("query").getAsString().equals(cardFilter)) return;             // réponse à une recherche déjà remplacée
            cards = json.getAsJsonArray("cards");
            cardScroll = 0;
        } else if (json.equals(view)) return;                                            // rien de neuf : garder la saisie en cours
        else view = json;
        rebuildKeepingFocus();
    }

    void showMessage(Component m) { message = m; messageTicks = MESSAGE_TICKS; }

    private static MutableComponent tr(String key, Object... args) { return Component.translatable("ygoacademy." + key, args); }
    private static MutableComponent dormName(Dorm d) { return Component.translatable(d.translationKey()); }
    private static String number(long n) { return String.format(Locale.ROOT, "%,d", n).replace(',', ' '); }
    private boolean admin() { return view.get("admin").getAsBoolean(); }
    private Dorm myDorm() { return view.has("dorm") ? Dorm.valueOf(view.get("dorm").getAsString()) : null; }

    private void command(String command) { minecraft.player.connection.sendCommand("academie " + command); request("refresh", ""); }
    private void request(String what, String arg) { ClientPlayNetworking.send(new AcademyNet.Request(what, arg)); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (++ticks % 20 == 0) request("refresh", "");
        if (messageTicks > 0) messageTicks--;
    }

    // ------------------------------------------------------------------ mise en page

    private EditBox focusedBox;
    private String focusedName;

    private void rebuildKeepingFocus() {
        String name = getFocused() instanceof EditBox ? focusedName() : null;
        int cursor = getFocused() instanceof EditBox b ? b.getCursorPosition() : 0;
        focusedName = name;
        focusedBox = null;
        rebuildWidgets();
        if (focusedBox != null) {
            setFocused(focusedBox);
            focusedBox.moveCursorTo(cursor, false);
        }
        focusedName = null;
    }

    private String focusedName() { return getFocused() instanceof EditBox b ? b.getMessage().getString() : null; }

    private void refresh() { rebuildKeepingFocus(); }

    private void button(int bx, int by, int bw, Component label, int accent, boolean selected, boolean active, Runnable press) {
        var b = new Ui.Btn(bx, by, bw, BTN, label, accent, selected, press);
        b.active = active;
        addRenderableWidget(b);
    }

    /** Bouton à deux clics pour ce qui ne s'annule pas. */
    private void confirmButton(int bx, int by, int bw, String key, String command) {
        boolean sure = key.equals(confirming);
        button(bx, by, bw, tr(sure ? "ui.sure" : key), sure ? 0xFFFF5555 : Ui.GOLD, sure, true, () -> {
            confirming = sure ? null : key;
            if (sure) command(command);
            refresh();
        });
    }

    private void box(int bx, int by, int bw, String hintKey, String value, int max, java.util.function.Consumer<String> changed) {
        EditBox e = new EditBox(font, bx, by, bw, BTN, tr(hintKey));
        e.setMaxLength(max);
        e.setHint(tr(hintKey).withStyle(EditBox.SEARCH_HINT_STYLE));
        e.setValue(value);
        e.setResponder(changed);
        addRenderableWidget(e);
        if (tr(hintKey).getString().equals(focusedName)) focusedBox = e;
    }

    @Override
    protected void init() {
        w = Math.min(width - 12, 420);
        h = Math.min(height - 12, 250);
        x = (width - w) / 2;
        y = (height - h) / 2;
        top = y + 46;
        if (!admin()) tab = Tab.RANKING;
        List<Tab> tabs = admin() ? List.of(Tab.values()) : List.of();
        int tw = tabs.isEmpty() ? 0 : (w - 2 * PAD - 3 * (tabs.size() - 1)) / tabs.size();
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            button(x + PAD + i * (tw + 3), y + 24, tw, tr("ui.tab." + t.name().toLowerCase(Locale.ROOT)), Ui.GOLD, tab == t, true, () -> show(t));
        }
        switch (tab) {
            case RANKING -> initRanking();
            case GIVE -> initGive();
            case TEAMS -> initTeams();
            case HOLOGRAMS -> initHolograms();
        }
    }

    public void show(Tab t) {
        tab = t;
        scroll = 0;
        confirming = null;
        refresh();
    }

    private int bottom() { return y + h - 22; }                    // au-dessus de la ligne de message
    private int rightX() { return x + PAD + leftW() + 8; }
    private int leftW() { return Math.min(130, w / 3); }
    private int rightW() { return x + w - PAD - rightX(); }

    private void initRanking() {
        int pw = 58, by = admin() ? top : y + 24;
        for (Period p : Period.values())
            button(x + PAD + p.ordinal() * (pw + 3), by, pw, Component.translatable(p.translationKey()), Ui.GOLD, period == p, true, () -> {
                period = p;
                scroll = 0;
                refresh();
            });
        Dorm mine = myDorm();
        boolean ready = mine != null && view.get("home").getAsBoolean();
        int bw = Math.min(130, w - 2 * PAD - 3 * (pw + 3));
        button(x + w - PAD - bw, by, bw, tr("ui.my_dorm"), mine == null ? Ui.GOLD : Ui.color(mine), false, ready, () -> {
            command("dortoir");
            onClose();
        });
    }

    private void initTargets(boolean dorms) {
        int listTop = top + BTN + 4;
        box(x + PAD, top, leftW(), "ui.search_player", playerFilter, 32, s -> { playerFilter = s; scroll = 0; refresh(); });
        int visible = (bottom() - listTop) / (BTN + 2);
        List<Object> targets = new ArrayList<>();
        if (dorms && playerFilter.isBlank()) targets.addAll(List.of(Dorm.values()));
        for (JsonElement e : view.getAsJsonArray("players"))
            if (e.getAsJsonObject().get("name").getAsString().toLowerCase(Locale.ROOT).contains(playerFilter.toLowerCase(Locale.ROOT))) targets.add(e.getAsJsonObject());
        scroll = Math.clamp(scroll, 0, Math.max(0, targets.size() - visible));
        for (int i = 0; i < Math.min(visible, targets.size()); i++) {
            Object t = targets.get(scroll + i);
            int ry = listTop + i * (BTN + 2);
            if (t instanceof Dorm d) {
                button(x + PAD, ry, leftW(), tr("ui.whole_dorm", dormName(d)), Ui.color(d), d == targetDorm, true, () -> { targetDorm = d; targetPlayer = null; refresh(); });
            } else {
                JsonObject p = (JsonObject) t;
                String name = p.get("name").getAsString();
                int color = p.has("dorm") ? Ui.color(Dorm.valueOf(p.get("dorm").getAsString())) : 0xFF8890A8;
                button(x + PAD, ry, leftW(), Component.literal(name), color, name.equals(targetPlayer), true, () -> { targetPlayer = name; targetDorm = null; refresh(); });
            }
        }
    }

    private void initGive() {
        initTargets(true);
        int rx = rightX(), rw = rightW(), kw = (rw - 6) / 3;
        for (Kind k : Kind.values())
            button(rx + k.ordinal() * (kw + 3), top, kw, tr("ui.kind." + k.name().toLowerCase(Locale.ROOT)), Ui.GOLD, kind == k, true, () -> {
                kind = k;
                if (k == Kind.CARD) request("cards", cardFilter);
                refresh();
            });
        box(rx, top + 34, 70, "ui.amount", amount, 12, s -> { amount = s; refresh(); });
        boolean ok = (targetPlayer != null || targetDorm != null) && amount.matches(kind == Kind.CARD ? "[1-9]\\d?" : "[1-9]\\d{0,11}");
        int bx = rx + 74, by = top + 34, bw = (rw - 74 - 6) / 3;
        String target = targetPlayer != null ? "joueur " + targetPlayer + " " : targetDorm != null ? "dortoir " + targetDorm.command() + " " : "";
        switch (kind) {
            case POINTS -> {
                button(bx, by, bw, tr("ui.give"), 0xFF55DD77, false, ok, () -> command("points donner " + target + amount));
                button(bx + bw + 3, by, bw, tr("ui.take"), 0xFFFF6666, false, ok, () -> command("points retirer " + target + amount));
                button(bx + 2 * (bw + 3), by, bw, tr("ui.set"), Ui.GOLD, false, ok || amount.equals("0") && !target.isEmpty(), () -> command("points fixer " + target + amount));
            }
            case MONEY -> {
                button(bx, by, bw, tr("ui.give"), 0xFF55DD77, false, ok, () -> command("argent donner " + target + amount));
                button(bx + bw + 3, by, bw, tr("ui.take"), 0xFFFF6666, false, ok, () -> command("argent retirer " + target + amount));
            }
            case CARD -> {
                button(bx, by, bw, tr("ui.give"), 0xFF55DD77, false, ok && card != 0, () -> command("carte donner " + target + amount + " " + card));
                box(rx, by + BTN + 4, rw, "ui.search_card", cardFilter, 60, s -> { cardFilter = s; card = 0; request("cards", s); });
                int listTop = by + 2 * (BTN + 4), visible = Math.max(0, (bottom() - listTop) / (BTN + 2));
                cardScroll = Math.clamp(cardScroll, 0, Math.max(0, cards.size() - visible));
                for (int i = 0; i < Math.min(visible, cards.size()); i++) {
                    JsonObject c = cards.get(cardScroll + i).getAsJsonObject();
                    long id = c.get("id").getAsLong();
                    button(rx, listTop + i * (BTN + 2), rw, Component.literal(cardName(c)), 0xFFB98A5A, id == card, true, () -> { card = id; refresh(); });
                }
            }
        }
    }

    private static String cardName(JsonObject c) {
        List<String> names = new ArrayList<>();
        for (JsonElement n : c.getAsJsonArray("names")) if (!names.contains(n.getAsString())) names.add(n.getAsString());
        return String.join(" / ", names);
    }

    private void initTeams() {
        initTargets(false);
        int rx = rightX(), rw = rightW(), quarter = (rw - 9) / 4, third = (rw - 6) / 3, half = (rw - 3) / 2;
        for (Dorm d : Dorm.values()) {
            button(rx + d.ordinal() * (quarter + 3), top + 14, quarter, dormName(d), Ui.color(d), false, targetPlayer != null,
                    () -> command("equipe changer " + targetPlayer + " " + d.command()));
            button(rx + d.ordinal() * (third + 3), top + 54, third, dormName(d), Ui.color(d), view.getAsJsonArray("places").contains(new com.google.gson.JsonPrimitive(d.name())),
                    true, () -> command("dortoir set " + d.command()));
        }
        button(rx + 3 * (quarter + 3), top + 14, quarter, tr("ui.remove"), 0xFF8890A8, false, targetPlayer != null, () -> command("equipe retirer " + targetPlayer));
        confirmButton(rx, top + 94, half, "ui.distribute", "repartir confirmer");
        confirmButton(rx + half + 3, top + 94, half, "ui.reset", "equipe reinitialiser confirmer");
    }

    private void initHolograms() {
        int third = (w - 2 * PAD - 6) / 3, listTop = top + 36, visible = (bottom() - listTop) / (BTN + 3);
        for (Period p : Period.values())
            button(x + PAD + p.ordinal() * (third + 3), top + 13, third, Component.translatable(p.translationKey()), Ui.GOLD, false, true,
                    () -> command("hologramme creer " + p.command()));
        JsonArray list = view.getAsJsonArray("holograms");
        scroll = Math.clamp(scroll, 0, Math.max(0, list.size() - visible));
        for (int i = 0; i < Math.min(visible, list.size()); i++) {
            int id = list.get(scroll + i).getAsJsonObject().get("id").getAsInt(), ry = listTop + i * (BTN + 3);
            button(x + w - PAD - 163, ry, 80, tr("ui.move_here"), Ui.GOLD, false, true, () -> command("hologramme deplacer " + id));
            button(x + w - PAD - 80, ry, 80, tr("ui.delete"), 0xFFFF6666, false, true, () -> command("hologramme supprimer " + id));
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int step = scrollY > 0 ? -1 : 1;
        if (tab == Tab.GIVE && kind == Kind.CARD && mouseX >= rightX()) cardScroll = Math.max(0, cardScroll + step);
        else scroll = Math.max(0, scroll + step);
        refresh();
        return true;
    }

    // ------------------------------------------------------------------ dessin

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        Ui.panel(g, x, y, w, h);
        g.centeredText(font, title, x + w / 2, y + 9, Ui.GOLD);
        int tw = font.width(title) / 2 + 8;
        g.fill(x + PAD, y + 13, x + w / 2 - tw, y + 14, Ui.GOLD_DARK);
        g.fill(x + w / 2 + tw, y + 13, x + w - PAD, y + 14, Ui.GOLD_DARK);
        switch (tab) {
            case RANKING -> drawRanking(g);
            case GIVE -> {
                g.text(font, Ui.cut(font, tr("ui.explain." + kind.name().toLowerCase(Locale.ROOT)).getString(), rightW()), rightX(), top + 21, Ui.DIM, false);
                if (kind != Kind.CARD) drawTarget(g, top + 58, "ui.pick_target");
            }
            case TEAMS -> {
                label(g, "ui.move_to", rightX(), top + 3);
                label(g, "ui.arrival", rightX(), top + 43);
                label(g, "ui.everyone", rightX(), top + 83);
                drawTarget(g, top + 118, "ui.pick_player");
            }
            case HOLOGRAMS -> {
                label(g, "ui.create_here", x + PAD, top + 2);
                drawHolograms(g);
            }
        }
        Dorm mine = myDorm();
        Component footer = messageTicks > 0 ? message : mine != null ? tr("ui.your_dorm", dormName(mine))
                : tr(view.get("started").getAsBoolean() ? "dorm.error.no_team" : "ui.no_teams");
        g.centeredText(font, Ui.cut(font, footer.getString(), w - 2 * PAD), x + w / 2, y + h - 14, messageTicks > 0 ? Ui.TEXT : mine != null ? Ui.color(mine) : Ui.DIM);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void label(GuiGraphicsExtractor g, String key, int lx, int ly) { g.text(font, tr(key), lx, ly, Ui.GOLD, false); }

    private void drawTarget(GuiGraphicsExtractor g, int ty, String none) {
        boolean dorm = targetDorm != null && tab == Tab.GIVE;
        String text = targetPlayer == null && !dorm ? tr(none).getString()
                : tr("ui.target", dorm ? tr("ui.whole_dorm", dormName(targetDorm)) : targetPlayer).getString();
        g.text(font, Ui.cut(font, text, rightW()), rightX(), ty, targetPlayer == null && !dorm ? Ui.DIM : Ui.TEXT, false);
    }

    private void drawHolograms(GuiGraphicsExtractor g) {
        int listTop = top + 36, visible = (bottom() - listTop) / (BTN + 3);
        JsonArray list = view.getAsJsonArray("holograms");
        if (list.isEmpty()) g.centeredText(font, tr("hologram.none"), x + w / 2, listTop + 20, Ui.DIM);
        for (int i = 0; i < Math.min(visible, list.size()); i++) {
            JsonObject o = list.get(scroll + i).getAsJsonObject();
            int ry = listTop + i * (BTN + 3);
            Ui.slot(g, x + PAD, ry, w - 2 * PAD - 166, BTN);
            Component line = tr("hologram.line", o.get("id").getAsInt(), Component.translatable(Period.valueOf(o.get("period").getAsString()).translationKey()), o.get("where").getAsString());
            g.text(font, Ui.cut(font, line.getString(), w - 2 * PAD - 174), x + PAD + 4, ry + 4, Ui.TEXT, false);
        }
    }

    private void drawRanking(GuiGraphicsExtractor g) {
        int gy = (admin() ? top : y + 24) + BTN + 5, colW = (w - 2 * PAD - 8) / 3, listTop = gy + 34, visible = (bottom() - listTop - 4) / ROW;
        JsonArray dorms = view.getAsJsonObject("rankings").getAsJsonArray(period.name());
        int longest = 0;
        for (JsonElement e : dorms) longest = Math.max(longest, lines(e.getAsJsonObject()).size());
        scroll = Math.clamp(scroll, 0, Math.max(0, longest - visible));
        String me = minecraft.player.getScoreboardName();
        for (int c = 0; c < dorms.size(); c++) {
            JsonObject d = dorms.get(c).getAsJsonObject();
            Dorm dorm = Dorm.valueOf(d.get("dorm").getAsString());
            int color = Ui.color(dorm), cx = x + PAD + c * (colW + 4);
            Ui.slot(g, cx, gy, colW, bottom() - gy);
            g.fillGradient(cx + 1, gy + 1, cx + colW - 1, gy + 30, Ui.shade(color, 55), Ui.shade(color, 22));
            g.fill(cx + 1, gy + 30, cx + colW - 1, gy + 31, color);
            Ui.crest(g, font, cx + 6, gy + 9, color, d.get("rank").getAsString());
            g.text(font, dormName(dorm), cx + 22, gy + 6, Ui.TEXT, true);
            g.text(font, Ui.cut(font, tr("ui.points", number(d.get("points").getAsLong())).getString(), colW - 26), cx + 22, gy + 18, Ui.GOLD, true);
            List<JsonObject> lines = lines(d);
            if (lines.isEmpty()) g.centeredText(font, Ui.cut(font, tr("ui.empty").getString(), colW - 6), cx + colW / 2, listTop + 6, Ui.DIM);
            for (int i = 0; i < visible && scroll + i < lines.size(); i++) {
                JsonObject p = lines.get(scroll + i);
                int ry = listTop + i * ROW;
                boolean own = !p.has("rank");
                String points = number(p.get("points").getAsLong()), name = own ? tr("ui.dorm_line").getString() : p.get("rank").getAsInt() + ". " + p.get("name").getAsString();
                if (!own && p.get("name").getAsString().equals(me)) g.fill(cx + 2, ry - 2, cx + colW - 2, ry + ROW - 3, Ui.shade(color, 35));
                g.text(font, Ui.cut(font, name, colW - 14 - font.width(points)), cx + 5, ry, own ? Ui.DIM : Ui.TEXT, false);
                g.text(font, points, cx + colW - 5 - font.width(points), ry, own ? Ui.DIM : Ui.GOLD, false);
            }
        }
    }

    /** Joueurs du dortoir, puis la ligne « Dortoir » si des points lui ont été donnés directement. */
    private static List<JsonObject> lines(JsonObject dorm) {
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement p : dorm.getAsJsonArray("players")) out.add(p.getAsJsonObject());
        if (dorm.get("own").getAsLong() != 0) {
            JsonObject own = new JsonObject();
            own.add("points", dorm.get("own"));
            out.add(own);
        }
        return out;
    }
}
