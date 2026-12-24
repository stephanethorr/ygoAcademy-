package com.ygoacademy.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ygoacademy.RuleText;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Reward;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.ygoacademy.client.BaseScreen.BTN;
import static com.ygoacademy.client.BaseScreen.PAD;
import static com.ygoacademy.client.BaseScreen.tr;

/** Onglet « Tournoi » : règles, récompenses et inscrits, puis l'arbre. */
final class TournamentView {
    private static final int GAP = 16, BOX = 25, PITCH = 32, LINE = 11;

    private final AcademyScreen s;
    private Boolean tree;                                          // null = l'arbre dès que le tournoi est lancé
    private String selected;
    private final DeckPreview decks;
    private boolean preview;                                       // « Mes decks » affiché
    private boolean planning;                                      // liste des tournois programmés
    private int col() { return data().get("duo").getAsBoolean() ? 150 : 104; }
    private int textScroll, playerScroll;
    private double panX, panY;

    TournamentView(AcademyScreen screen) { s = screen; decks = new DeckPreview(screen); }

    boolean showingDecks() { return preview && data() != null; }

    void drawOver(GuiGraphicsExtractor g, int mouseX) { if (showingDecks() && !planning) decks.drawDetail(g, mouseX, s.width, s.height); }

    boolean receiveDecks(JsonObject json) { return decks.receive(json); }

    private JsonObject data() { return s.view().getAsJsonObject("tournament"); }
    private boolean admin() { return s.view().get("admin").getAsBoolean(); }
    private boolean started() { return data().get("started").getAsBoolean(); }
    private boolean showTree() { return !planning && data() != null && started() && (tree == null || tree); }
    private JsonArray schedules() { return s.view().getAsJsonArray("schedules"); }
    private int left() { return s.x + PAD; }
    private int width() { return s.w - 2 * PAD; }
    private int contentTop() { return s.top + BTN + 18; }

    void init() {
        List<BaseScreen.Choice> row = new ArrayList<>();
        JsonObject t = data();
        boolean over = t == null || t.has("winner");
        if (planning) {
            initSchedules();
            return;
        }
        if (showingDecks()) {
            s.row(left(), s.top, width(), List.of(new BaseScreen.Choice(tr("ui.back"), Ui.GOLD, false, () -> { preview = false; s.refresh(); })));
            decks.init(left(), contentTop(), width());
            return;
        }
        if (t != null) {
            if (started()) for (boolean page : new boolean[]{true, false})
                row.add(new BaseScreen.Choice(tr(page ? "ui.tree" : "ui.infos"), Ui.GOLD, showTree() == page, () -> { tree = page; s.refresh(); }));
            else {
                boolean in = t.get("registered").getAsBoolean();
                row.add(new BaseScreen.Choice(tr(in ? "ui.unregister" : "ui.register"), in ? 0xFFFF6666 : 0xFF55DD77, false,
                        () -> s.command(in ? "tournoi desinscription" : "tournoi inscription")));
            }
            if (t.get("playing").getAsBoolean()) row.add(s.confirm("ui.give_up", true, () -> s.command("tournoi abandonner")));
        }
        if (admin()) {
            if (t != null && !started()) row.add(new BaseScreen.Choice(tr("ui.launch"), 0xFF55DD77, false, t.get("count").getAsInt() >= t.get("min").getAsInt(), () -> s.command("tournoi lancer")));
            if (!over && showTree()) {
                row.add(new BaseScreen.Choice(tr("ui.win"), 0xFF55DD77, false, selected != null, () -> s.command("tournoi gagnant " + selected)));
                row.add(new BaseScreen.Choice(tr("ui.forfeit"), 0xFFFF6666, false, selected != null, () -> s.command("tournoi forfait " + selected)));
            }
            if (!over) row.add(s.confirm("ui.cancel_tournament", true, () -> s.command("tournoi annuler confirmer")));
            if (over) row.add(new BaseScreen.Choice(tr("ui.create_tournament"), Ui.GOLD, false, s::openEditor));
        }
        if (over || !started()) row.add(new BaseScreen.Choice(tr("ui.scheduled", schedules().size()), Ui.GOLD, false, () -> { planning = true; textScroll = 0; s.refresh(); }));
        boolean away = s.view().get("away").getAsBoolean(), arena = s.view().get("arena").getAsBoolean();
        if (away) s.button(left(), s.y + 4, 62, tr("ui.go_back"), 0xFF7FB8FF, false, true, () -> { s.command("tournoi retour"); s.onClose(); });
        else if (arena && !over && t.get("registered").getAsBoolean()) s.button(left(), s.y + 4, 62, tr("ui.go_arena"), 0xFF7FB8FF, false, true, () -> { s.command("tournoi aller"); s.onClose(); });
        if (admin() && arena && !over) s.button(left() + width() - 62, s.y + 4, 62, tr("ui.gather"), 0xFF7FB8FF, false, true, () -> s.command("tournoi rassembler"));
        if (!row.isEmpty()) s.row(left(), s.top, width(), row);
        if (!over && !showTree()) s.button(playersX(), s.bottom() - BTN, left() + width() - playersX(), tr("ui.my_decks"), 0xFF7FB8FF, false, true,
                () -> { preview = true; s.request("decks", ""); s.refresh(); });
    }

    private static final int ROW = 38;

    private void initSchedules() {
        List<BaseScreen.Choice> top = new ArrayList<>();
        top.add(new BaseScreen.Choice(tr("ui.back"), Ui.GOLD, false, () -> { planning = false; textScroll = 0; s.refresh(); }));
        if (admin()) top.add(new BaseScreen.Choice(tr("ui.create_tournament"), 0xFF55DD77, false, s::openEditor));
        s.row(left(), s.top, width(), top);
        JsonArray list = schedules();
        textScroll = Math.clamp(textScroll, 0, Math.max(0, list.size() - visibleSchedules()));
        for (int i = 0; admin() && i < Math.min(visibleSchedules(), list.size()); i++) {
            JsonObject p = list.get(textScroll + i).getAsJsonObject();
            int id = p.get("id").getAsInt(), y = contentTop() + i * ROW + 3;
            s.button(left() + width() - 86, y, 62, tr("ui.edit"), 0xFF7FB8FF, false, true, () -> s.openEditor(p));
            s.button(left() + width() - 21, y, 18, Component.literal("✕"), 0xFFFF6666, false, true, () -> s.command("tournoi programme supprimer " + id));
        }
    }

    private int visibleSchedules() { return (s.bottom() - contentTop()) / ROW; }

    private void drawSchedules(GuiGraphicsExtractor g, Font font) {
        g.text(font, tr("ui.scheduled_title"), left(), s.top + BTN + 6, Ui.GOLD, false);
        JsonArray list = schedules();
        if (list.isEmpty()) g.centeredText(font, tr("ui.no_schedule"), s.x + s.w / 2, contentTop() + 20, Ui.DIM);
        for (int i = 0; i < Math.min(visibleSchedules(), list.size()); i++) {
            JsonObject p = list.get(textScroll + i).getAsJsonObject();
            int y = contentTop() + i * ROW;
            int bw = width() - (admin() ? 90 : 0);
            Ui.slot(g, left(), y, bw, ROW - 2);
            MutableComponent prizes = Component.empty();
            for (JsonElement r : p.getAsJsonObject("draft").getAsJsonArray("rewards"))
                prizes.append(prizes.getSiblings().isEmpty() ? "" : ", ").append(who(r.getAsJsonObject())).append(" : ").append(what(r.getAsJsonObject()));
            g.text(font, Ui.cut(font, prizes.getSiblings().isEmpty() ? tr("ui.no_reward").getString() : prizes.getString(), bw - 10), left() + 5, y + 25, Ui.GOLD, false);
            g.text(font, Ui.cut(font, p.getAsJsonObject("draft").get("name").getAsString(), bw - 10), left() + 5, y + 3, Ui.TEXT, false);
            MutableComponent when = tr("ui.when." + p.get("repeat").getAsString().toLowerCase(Locale.ROOT)).append(" · ").append(tr("ui.next", p.get("when").getAsString()));
            g.text(font, Ui.cut(font, when.getString(), bw - 10), left() + 5, y + 14, Ui.DIM, false);
        }
    }

    /** L'admin peut choisir un joueur dans l'arbre. */
    boolean picking() { return data() != null && !preview && admin() && showTree() && !data().has("winner"); }

    void wheel(int step, double mouseX) {
        if (planning) { textScroll += step; s.refresh(); return; }
        if (data() == null) return;
        if (preview) { decks.wheel(step, mouseX, s.shiftHeld()); return; }
        if (showTree()) panY += step * 20;
        else if (mouseX > playersX()) playerScroll += step;
        else textScroll += step * 2;
    }

    boolean drag(double dx, double dy) {
        if (data() == null || preview || !showTree()) return false;
        panX -= dx;
        panY -= dy;
        return true;
    }

    /** L'admin choisit un joueur dans l'arbre ; un inscrit sans équipe en invite un autre dans la liste. */
    boolean click(double mx, double my) {
        if (planning || preview || data() == null || my < contentTop() || my >= s.bottom()) return false;
        if (!showTree()) return invite(mx, my);
        if (!admin()) return false;
        JsonArray rounds = data().getAsJsonArray("rounds");
        for (int r = 0; r < rounds.size(); r++)
            for (int i = 0; i < rounds.get(r).getAsJsonArray().size(); i++) {
                double inX = mx - matchX(r), inY = my - matchY(r, i);
                if (inX < 0 || inX >= col() || inY < 0 || inY >= BOX) continue;
                JsonElement p = rounds.get(r).getAsJsonArray().get(i).getAsJsonObject().get(inY < 13 ? "a" : "b");
                selected = p == null ? null : p.getAsJsonObject().get("name").getAsString();
                s.refresh();
                return true;
            }
        return false;
    }

    private int playersX() { return left() + (int) (width() * 0.62); }

    private boolean invite(double mx, double my) {
        JsonArray players = data().getAsJsonArray("players");
        int i = (int) Math.floor((my - contentTop() - 5) / LINE), at = playerScroll + i;
        if (mx < playersX() || mx >= left() + width() || i < 0 || at >= players.size()) return false;
        JsonObject p = players.get(at).getAsJsonObject();
        if (!p.has("free")) return false;
        s.command("tournoi equipe " + p.get("name").getAsString());
        return true;
    }

    // ------------------------------------------------------------------ dessin

    void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Font font = s.getFont();
        JsonObject t = data();
        if (planning) {
            drawSchedules(g, font);
            return;
        }
        if (t == null) {
            g.centeredText(font, tr("tournament.none"), s.x + s.w / 2, s.top + 60, Ui.DIM);
            return;
        }
        MutableComponent status = t.has("winner") ? tr("ui.winner", t.getAsJsonObject("winner").get("label").getAsString())
                : tr(started() ? "ui.running" : "ui.registration", t.get("count").getAsInt());
        int sw = font.width(status);
        g.text(font, status, left() + width() - sw, s.top + BTN + 6, t.has("winner") ? Ui.GOLD : Ui.DIM, false);
        g.text(font, Ui.cut(font, t.get("name").getAsString(), width() - sw - 8), left(), s.top + BTN + 6, Ui.GOLD, false);
        if (preview) decks.draw(g, font, mouseX, mouseY);
        else if (showTree()) drawTree(g, font, t.getAsJsonArray("rounds"));
        else drawInfos(g, font, t);
    }

    private void drawInfos(GuiGraphicsExtractor g, Font font, JsonObject t) {
        int lw = (int) (width() * 0.62) - 4, rx = left() + lw + 4, rw = width() - lw - 4, ct = contentTop(), hgt = s.bottom() - ct;
        Ui.slot(g, left(), ct, lw, hgt);
        int ph = t.has("winner") ? hgt : hgt - BTN - 3;
        Ui.slot(g, rx, ct, rw, ph);
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (Component c : describe(t)) lines.addAll(font.split(c, lw - 10));
        int visible = (hgt - 6) / LINE;
        textScroll = Math.clamp(textScroll, 0, Math.max(0, lines.size() - visible));
        for (int i = 0; i < Math.min(visible, lines.size()); i++) g.text(font, lines.get(textScroll + i), left() + 5, ct + 5 + i * LINE, Ui.TEXT, false);
        scrollBar(g, left() + lw - 3, ct, hgt, textScroll, visible, lines.size());
        JsonArray players = t.getAsJsonArray("players");
        int rows = (ph - 6) / LINE;
        playerScroll = Math.clamp(playerScroll, 0, Math.max(0, players.size() - rows));
        if (players.isEmpty()) g.centeredText(font, Ui.cut(font, tr("ui.empty").getString(), rw - 6), rx + rw / 2, ct + 8, Ui.DIM);
        for (int i = 0; i < Math.min(rows, players.size()); i++) {
            JsonObject p = players.get(playerScroll + i).getAsJsonObject();
            String label = p.get("label").getAsString();
            if (p.has("free")) label = (p.get("invites_me").getAsBoolean() ? "✔ " : p.get("invited").getAsBoolean() ? "… " : "+ ") + label;
            g.text(font, Ui.cut(font, label, rw - 12), rx + 5, ct + 5 + i * LINE, color(p), false);
        }
        scrollBar(g, rx + rw - 3, ct, ph, playerScroll, rows, players.size());
    }

    private static void scrollBar(GuiGraphicsExtractor g, int bx, int by, int hgt, int at, int visible, int total) {
        if (total <= visible) return;
        int size = Math.max(8, hgt * visible / total);
        int pos = (hgt - size) * at / (total - visible);
        g.fill(bx, by + pos, bx + 2, by + pos + size, Ui.GOLD_DARK);
    }

    private static List<Component> describe(JsonObject t) {
        JsonObject rules = t.getAsJsonObject("rules");
        List<Component> out = new ArrayList<>();
        if (t.has("auto_start")) out.add(tr("ui.auto_start", t.get("auto_start").getAsString()).withColor(Ui.GOLD));
        if (t.get("duo").getAsBoolean()) {
            boolean random = t.get("random_teams").getAsBoolean();
            out.add(tr(random ? "ui.duo_random" : "ui.duo_chosen").withColor(Ui.GOLD));
            if (!random && !t.get("started").getAsBoolean()) out.add(tr("ui.duo_help").withColor(Ui.DIM));
            out.add(Component.literal(" "));
        }
        out.add(tr("ui.rules_title").withColor(Ui.GOLD));
        out.addAll(rulesText(rules));
        out.add(Component.literal(" "));
        if (t.get("win_points").getAsInt() > 0) out.add(tr("ui.win_points_line", t.get("win_points").getAsInt()));
        out.add(Component.literal(" "));
        out.add(tr("ui.rewards_title").withColor(Ui.GOLD));
        JsonArray rewards = t.getAsJsonArray("rewards");
        if (rewards.isEmpty()) out.add(tr("ui.no_reward").withColor(Ui.DIM));
        for (JsonElement r : rewards) out.add(Component.literal("• ").append(who(r.getAsJsonObject())).append(" : ").append(what(r.getAsJsonObject())));
        return out;
    }

    static List<Component> rulesText(JsonObject rules) {
        List<Component> out = new ArrayList<>();
        out.add(tr(rules.get("best_of").getAsInt() == 3 ? "ui.best_of_3" : "ui.best_of_1"));
        if (rules.get("lp").getAsInt() > 0) out.add(tr("ui.lp_line", BaseScreen.number(rules.get("lp").getAsInt())));
        for (String k : List.of("main", "atk", "def", "level")) {
            int min = rules.getAsJsonArray(k).get(0).getAsInt(), max = rules.getAsJsonArray(k).get(1).getAsInt();
            if (min >= 0 && max >= 0) out.add(tr("ui.range_both", RuleText.name(k), min, max));
            else if (min >= 0) out.add(tr("ui.range_min", RuleText.name(k), min));
            else if (max >= 0) out.add(tr("ui.range_max", RuleText.name(k), max));
        }
        String mode = rules.get("banlist").getAsString();
        out.add(tr("ui.banlist_line", tr("ui.banlist." + mode.toLowerCase(Locale.ROOT))));
        MutableComponent banned = Component.empty();
        for (JsonElement e : rules.getAsJsonArray("banned")) banned.append(banned.getSiblings().isEmpty() ? "" : ", ").append(RuleText.name(e.getAsString()));
        if (!banned.getSiblings().isEmpty()) out.add(tr("ui.banned", banned));
        if (!mode.equals("SERVER")) for (int limit = 0; limit < 3; limit++) {
            List<String> names = new ArrayList<>();
            for (var e : rules.getAsJsonObject("limits").entrySet()) if (e.getValue().getAsInt() == limit) names.add(rules.getAsJsonObject("names").get(e.getKey()).getAsString());
            if (!names.isEmpty()) out.add(tr("ui.limit_" + limit, String.join(", ", names)));
        }
        return out;
    }

    /** « 1er », « Dortoir du 1er »… */
    static MutableComponent who(JsonObject reward) {
        MutableComponent place = tr("reward.place." + reward.get("place").getAsInt());
        return reward.get("dorm").getAsBoolean() ? tr("reward.dorm_of", place) : place;
    }

    static MutableComponent what(JsonObject reward) {
        String amount = BaseScreen.number(reward.get("amount").getAsLong());
        String kind = Reward.Kind.valueOf(reward.get("kind").getAsString()).name().toLowerCase(Locale.ROOT);
        return tr("reward.what." + kind, amount, reward.get("label").getAsString());
    }

    private static int color(JsonObject player) { return player.has("dorm") ? Ui.color(Dorm.valueOf(player.get("dorm").getAsString())) : Ui.TEXT; }

    // ------------------------------------------------------------------ arbre

    private int matchX(int round) { return left() + 4 + round * (col() + GAP) - (int) panX; }
    private int matchY(int round, int i) { return contentTop() + 4 + (int) ((i + 0.5) * (PITCH << round)) - PITCH / 2 - (int) panY; }

    private void drawTree(GuiGraphicsExtractor g, Font font, JsonArray rounds) {
        int ct = contentTop(), first = rounds.get(0).getAsJsonArray().size();
        panX = Math.clamp(panX, 0, Math.max(0, rounds.size() * (col() + GAP) - GAP + 8 - width()));
        panY = Math.clamp(panY, 0, Math.max(0, first * PITCH + 4 - (s.bottom() - ct)));
        Ui.slot(g, left(), ct, width(), s.bottom() - ct);
        g.enableScissor(left() + 1, ct + 1, left() + width() - 1, s.bottom() - 1);
        for (int r = 0; r < rounds.size(); r++) {
            JsonArray round = rounds.get(r).getAsJsonArray();
            for (int i = 0; i < round.size(); i++) {
                int mx = matchX(r), my = matchY(r, i), mid = my + BOX / 2;
                if (r > 0) {
                    int from = matchY(r - 1, 2 * i) + BOX / 2, to = matchY(r - 1, 2 * i + 1) + BOX / 2, jx = mx - GAP / 2;
                    g.fill(mx - GAP, from, jx, from + 1, Ui.GOLD_DARK);
                    g.fill(mx - GAP, to, jx, to + 1, Ui.GOLD_DARK);
                    g.fill(jx, from, jx + 1, to + 1, Ui.GOLD_DARK);
                    g.fill(jx, mid, mx, mid + 1, Ui.GOLD_DARK);
                }
                JsonObject m = round.get(i).getAsJsonObject();
                boolean now = m.has("a") && m.has("b") && !m.has("won");
                g.fill(mx, my, mx + col(), my + BOX, Ui.NIGHT);
                line(g, font, m, "a", mx, my + 1, r);
                line(g, font, m, "b", mx, my + 13, r);
                g.fill(mx, mid, mx + col(), mid + 1, Ui.SLOT_LINE);
                g.outline(mx, my, col(), BOX, now ? Ui.GOLD : Ui.SLOT_LINE);
            }
        }
        g.disableScissor();
    }

    private void line(GuiGraphicsExtractor g, Font font, JsonObject m, String side, int lx, int ly, int round) {
        if (!m.has(side)) {
            g.text(font, tr(round == 0 ? "ui.bye" : "ui.waiting"), lx + 5, ly + 2, 0xFF5A648A, false);
            return;
        }
        JsonObject p = m.getAsJsonObject(side);
        String name = p.get("name").getAsString(), label = p.get("label").getAsString(), won = m.has("won") ? m.get("won").getAsString() : null;
        boolean lost = won != null && !won.equals(side);
        int color = color(p);
        if (name.equals(selected)) g.fill(lx + 1, ly, lx + col() - 1, ly + 11, 0xFF3A4678);
        g.fill(lx + 1, ly, lx + 3, ly + 11, lost ? Ui.shade(color, 40) : color);
        String score = side.equals(won) ? "✔" : data().getAsJsonObject("rules").get("best_of").getAsInt() == 3 && m.has("b") ? m.get("wins_" + side).getAsString() : "";
        g.text(font, Ui.cut(font, label, col() - 14 - font.width(score)), lx + 6, ly + 2, lost ? 0xFF6A7290 : Ui.TEXT, false);
        g.text(font, score, lx + col() - 4 - font.width(score), ly + 2, Ui.GOLD, false);
    }
}
