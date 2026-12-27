package com.ygoacademy.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Period;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Écran de l'académie : classements et tournoi pour tous, et trois onglets d'administration. Il n'affiche que ce que le serveur envoie, et
 * agit seulement par les commandes {@code /academie}.
 */
public final class AcademyScreen extends BaseScreen {
    public enum Tab { RANKING, TOURNAMENT, GIVE, TEAMS, HOLOGRAMS }
    private enum Kind { POINTS, MONEY, CARD, BOOSTER }

    private static final int ROW = 12;

    private JsonObject view;
    private Tab tab = Tab.RANKING;
    private Period period;
    private Kind kind = Kind.POINTS;
    /** Cible choisie : pseudo, ou mot de commande d'un dortoir. */
    private String targetPlayer;
    private Dorm targetDorm;
    private boolean targetAll;                                     // « Tout le monde » (onglet Donner)
    private String playerFilter = "", amount = "10";
    private final Map<String, String> cards = new LinkedHashMap<>(), boosters = new LinkedHashMap<>();
    private final TournamentView tournament = new TournamentView(this);
    /** Gardé tant que cet écran est ouvert : revenir en arrière ne perd pas le tournoi en préparation. */
    private TournamentEditor editor;

    public AcademyScreen(JsonObject view, Period period) {
        super(Component.translatable("ygoacademy.ui.title"));
        this.view = view;
        this.period = period;
    }

    @Override
    void receiveView(JsonObject json) {
        if (json.equals(view)) return;                             // rien de neuf : garder la saisie en cours
        view = json;
        refresh();
    }

    JsonObject view() { return view; }

    void openDecks() { minecraft.gui.setScreen(new DeckScreen(this)); }

    /** Modifie un tournoi programmé. */
    void openEditor(com.google.gson.JsonObject schedule) { minecraft.gui.setScreen(new TournamentEditor(this, schedule)); }

    void openSeasonEditor() { minecraft.gui.setScreen(new TournamentEditor(this, view.getAsJsonArray("season_rewards"))); }

    void openEditor() {
        if (editor == null) editor = new TournamentEditor(this);
        minecraft.gui.setScreen(editor);
    }

    private boolean admin() { return view.get("admin").getAsBoolean(); }
    private Dorm myDorm() { return view.has("dorm") ? Dorm.valueOf(view.get("dorm").getAsString()) : null; }

    @Override
    protected void init() {
        frame();
        if (!admin() && tab != Tab.TOURNAMENT) tab = Tab.RANKING;
        List<Choice> tabs = new ArrayList<>();
        for (Tab t : admin() ? Tab.values() : new Tab[]{Tab.RANKING, Tab.TOURNAMENT})
            tabs.add(new Choice(tr("ui.tab." + t.name().toLowerCase(Locale.ROOT)), Ui.GOLD, tab == t, () -> show(t)));
        row(x + PAD, y + 24, w - 2 * PAD, tabs);
        switch (tab) {
            case RANKING -> initRanking();
            case TOURNAMENT -> tournament.init();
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

    private int rightX() { return x + PAD + leftW() + 8; }
    private int leftW() { return Math.min(130, w / 3); }
    private int rightW() { return x + w - PAD - rightX(); }

    private boolean honours;                                       // palmarès affiché à la place du classement
    private static final int HONOUR_LINE = 11;

    private List<Component> honourLines() {
        List<Component> out = new ArrayList<>();
        out.add(tr("champions.title").withColor(Ui.GOLD));
        for (JsonElement e : view.getAsJsonArray("champions")) {
            JsonObject c = e.getAsJsonObject();
            out.add(tr("champions.line", shortDate(c.get("date").getAsString()), c.get("winners").getAsString(), c.get("tournament").getAsString()));
        }
        if (out.size() == 1) out.add(tr("champions.none").withColor(Ui.DIM));
        out.add(Component.literal(" "));
        out.add(tr(view.get("season").getAsBoolean() ? "season.title_on" : "season.title_off").withColor(Ui.GOLD));
        for (JsonElement e : view.getAsJsonArray("season_rewards"))
            out.add(Component.literal("• ").append(TournamentView.what(e.getAsJsonObject())));
        for (JsonElement e : view.getAsJsonArray("seasons")) {
            JsonObject x = e.getAsJsonObject();
            var line = Component.literal(x.get("month").getAsString() + " :");
            for (var p : x.getAsJsonObject("points").entrySet())
                line.append(" ").append(dormName(Dorm.valueOf(p.getKey()))).append(" " + number(p.getValue().getAsLong()));
            out.add(line);
            if (!x.get("best").getAsString().isEmpty()) out.add(tr("season.best", x.get("best").getAsString()).withColor(Ui.DIM));
        }
        return out;
    }

    private static String shortDate(String iso) { return iso.substring(8) + "/" + iso.substring(5, 7); }

    private void initRanking() {
        int pw = 58, by = top;
        button(x + PAD + 3 * (pw + 3), by, pw, tr("ui.honours"), Ui.GOLD, honours, true, () -> { honours = !honours; scroll = 0; refresh(); });
        if (honours && admin()) {
            boolean on = view.get("season").getAsBoolean();
            row(x + PAD, bottom() - BTN, w - 2 * PAD, List.of(confirm(on ? "ui.season_stop" : "ui.season_start", true, () -> command("saison " + (on ? "arreter" : "activer"))),
                    new Choice(tr("ui.season_rewards"), Ui.GOLD, false, this::openSeasonEditor)));
        }
        for (Period p : Period.values())
            button(x + PAD + p.ordinal() * (pw + 3), by, pw, Component.translatable(p.translationKey()), Ui.GOLD, !honours && period == p, true, () -> {
                honours = false;
                period = p;
                scroll = 0;
                refresh();
            });
        Dorm mine = myDorm();
        boolean ready = mine != null && view.get("home").getAsBoolean();
        int bw = Math.min(130, w - 2 * PAD - 4 * (pw + 3));
        button(x + w - PAD - bw, by, bw, tr("ui.my_dorm"), mine == null ? Ui.GOLD : Ui.color(mine), false, ready, () -> {
            command("dortoir");
            onClose();
        });
    }

    private void initTargets(boolean dorms) {
        int listTop = top + BTN + 4;
        box(x + PAD, top, leftW(), tr("ui.search_player"), playerFilter, 32, s -> { playerFilter = s; scroll = 0; refresh(); });
        int visible = (bottom() - listTop) / (BTN + 2);
        List<Object> targets = new ArrayList<>();
        if (dorms && playerFilter.isBlank()) {
            targets.add("all");
            targets.addAll(List.of(Dorm.values()));
        }
        for (JsonElement e : view.getAsJsonArray("players"))
            if (e.getAsJsonObject().get("name").getAsString().toLowerCase(Locale.ROOT).contains(playerFilter.toLowerCase(Locale.ROOT))) targets.add(e.getAsJsonObject());
        scroll = Math.clamp(scroll, 0, Math.max(0, targets.size() - visible));
        for (int i = 0; i < Math.min(visible, targets.size()); i++) {
            Object t = targets.get(scroll + i);
            int ry = listTop + i * (BTN + 2);
            if (t.equals("all")) {
                button(x + PAD, ry, leftW(), tr("everyone"), Ui.GOLD, targetAll, true, () -> { targetAll = true; targetDorm = null; targetPlayer = null; refresh(); });
            } else if (t instanceof Dorm d) {
                button(x + PAD, ry, leftW(), tr("ui.whole_dorm", dormName(d)), Ui.color(d), d == targetDorm, true, () -> { targetDorm = d; targetPlayer = null; targetAll = false; refresh(); });
            } else {
                JsonObject p = (JsonObject) t;
                String name = p.get("name").getAsString();
                int color = p.has("dorm") ? Ui.color(Dorm.valueOf(p.get("dorm").getAsString())) : Ui.GOLD;
                button(x + PAD, ry, leftW(), Component.literal(name), color, name.equals(targetPlayer), true, () -> { targetPlayer = name; targetDorm = null; targetAll = false; refresh(); });
            }
        }
    }

    private void initGive() {
        initTargets(true);
        int rx = rightX(), rw = rightW();
        List<Choice> kinds = new ArrayList<>();
        for (Kind k : Kind.values())
            kinds.add(new Choice(tr("ui.kind." + k.name().toLowerCase(Locale.ROOT)), Ui.GOLD, kind == k, () -> {
                kind = k;
                refresh();
            }));
        row(rx, top, rw, kinds);
        box(rx, top + 34, 70, tr("ui.amount"), amount, 12, s -> { amount = s; refresh(); });
        boolean everyone = targetAll && admin();
        boolean ok = (targetPlayer != null || targetDorm != null || everyone) && amount.matches(kind == Kind.CARD || kind == Kind.BOOSTER ? "[1-9]\\d?" : "[1-9]\\d{0,11}");
        int bx = rx + 74, by = top + 34, bw = (rw - 74 - 6) / 3;
        String target = targetPlayer != null ? "joueur " + targetPlayer + " " : targetDorm != null ? "dortoir " + targetDorm.command() + " " : everyone ? "tous " : "";
        switch (kind) {
            case POINTS -> {
                button(bx, by, bw, tr("ui.give"), Ui.GO, false, ok, () -> command("points donner " + target + amount));
                button(bx + bw + 3, by, bw, tr("ui.take"), Ui.STOP, false, ok, () -> command("points retirer " + target + amount));
                button(bx + 2 * (bw + 3), by, bw, tr("ui.set"), Ui.GOLD, false, ok || amount.equals("0") && !target.isEmpty(), () -> command("points fixer " + target + amount));
            }
            case MONEY -> {
                button(bx, by, bw, tr("ui.give"), Ui.GO, false, ok, () -> command("argent donner " + target + amount));
                button(bx + bw + 3, by, bw, tr("ui.take"), Ui.STOP, false, ok, () -> command("argent retirer " + target + amount));
            }
            case CARD, BOOSTER -> {
                boolean card = kind == Kind.CARD;
                Map<String, String> chosen = card ? cards : boosters;
                button(bx, by, rw - 74, tr("ui.give_n", chosen.size()), Ui.GO, false, ok && !chosen.isEmpty(), () -> {
                    for (String ref : chosen.keySet()) command((card ? "carte" : "booster") + " donner " + target + amount + " " + ref);
                    chosen.clear();
                    refresh();
                });
                picker(card, rx, by + BTN + 4, rw, bottom(), chosen);
            }
        }
    }

    private void initTeams() {
        initTargets(false);
        int rx = rightX(), rw = rightW(), quarter = (rw - 9) / 4, half = (rw - 3) / 2;
        List<Choice> arrivals = new ArrayList<>();
        for (Dorm d : Dorm.values()) {
            button(rx + d.ordinal() * (quarter + 3), top + 14, quarter, dormName(d), Ui.color(d), false, targetPlayer != null,
                    () -> command("team " + d.team() + " " + targetPlayer));
            arrivals.add(new Choice(dormName(d), Ui.color(d), view.getAsJsonArray("places").contains(new com.google.gson.JsonPrimitive(d.name())), () -> command("dortoir set " + d.command())));
        }
        arrivals.add(new Choice(tr("ui.tab.tournament"), Ui.GOLD, view.get("arena").getAsBoolean(), () -> command("tournoi set")));
        row(rx, top + 54, rw, arrivals);
        button(rx + 3 * (quarter + 3), top + 14, quarter, tr("ui.remove"), Ui.GOLD, false, targetPlayer != null, () -> command("team retirer " + targetPlayer));
        confirmButton(rx, top + 94, half, "ui.distribute", "team repartir confirmer");
        confirmButton(rx + half + 3, top + 94, half, "ui.reset", "team reinitialiser confirmer");
    }

    private void initHolograms() {
        int quarter = (w - 2 * PAD - 9) / 4, listTop = top + 36, visible = (bottom() - listTop) / (BTN + 3);
        for (Period p : Period.values())
            button(x + PAD + p.ordinal() * (quarter + 3), top + 13, quarter, Component.translatable(p.translationKey()), Ui.GOLD, false, true,
                    () -> command("hologramme creer " + p.command()));
        button(x + PAD + 3 * (quarter + 3), top + 13, quarter, tr("period.champions"), Ui.GOLD, false, true, () -> command("hologramme creer champions"));
        JsonArray list = view.getAsJsonArray("holograms");
        scroll = Math.clamp(scroll, 0, Math.max(0, list.size() - visible));
        for (int i = 0; i < Math.min(visible, list.size()); i++) {
            int id = list.get(scroll + i).getAsJsonObject().get("id").getAsInt(), ry = listTop + i * (BTN + 3);
            button(x + w - PAD - 163, ry, 80, tr("ui.move_here"), Ui.GOLD, false, true, () -> command("hologramme deplacer " + id));
            button(x + w - PAD - 80, ry, 80, tr("ui.delete"), Ui.STOP, false, true, () -> command("hologramme supprimer " + id));
        }
    }

    @Override
    void wheel(int step, double mouseX) {
        if (tab == Tab.TOURNAMENT) tournament.wheel(step, mouseX);
        else if (tab == Tab.GIVE && mouseX >= rightX()) pickerScroll = Math.max(0, pickerScroll + step);
        else scroll = Math.max(0, scroll + step);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        return tab == Tab.TOURNAMENT && tournament.drag(dx, dy) || super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        return super.mouseClicked(e, twice) || tab == Tab.TOURNAMENT && tournament.click(e.x(), e.y());
    }

    // ------------------------------------------------------------------ dessin

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        drawFrame(g, title);
        switch (tab) {
            case RANKING -> drawRanking(g);
            case TOURNAMENT -> tournament.draw(g, mouseX, mouseY);
            case GIVE -> {
                g.text(font, Ui.cut(font, tr("ui.explain." + kind.name().toLowerCase(Locale.ROOT)).getString(), rightW()), rightX(), top + 21, Ui.DIM, false);
                if (kind == Kind.POINTS || kind == Kind.MONEY) drawTarget(g, top + 58, "ui.pick_target");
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
        if (tab == Tab.TOURNAMENT && tournament.picking()) drawFooter(g, tr("ui.pick_in_tree"), Ui.DIM);
        else drawFooter(g, mine != null ? tr("ui.your_dorm", dormName(mine)) : tr(view.get("started").getAsBoolean() ? "dorm.error.no_team" : "ui.no_teams"),
                mine != null ? Ui.color(mine) : Ui.DIM);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void drawTarget(GuiGraphicsExtractor g, int ty, String none) {
        boolean dorm = targetDorm != null && tab == Tab.GIVE;
        boolean all = targetAll && tab == Tab.GIVE, nobody = targetPlayer == null && !dorm && !all;
        String text = nobody ? tr(none).getString()
                : tr("ui.target", all ? tr("everyone") : dorm ? tr("ui.whole_dorm", dormName(targetDorm)) : targetPlayer).getString();
        g.text(font, Ui.cut(font, text, rightW()), rightX(), ty, nobody ? Ui.DIM : Ui.TEXT, false);
    }

    private void drawHolograms(GuiGraphicsExtractor g) {
        int listTop = top + 36, visible = (bottom() - listTop) / (BTN + 3);
        JsonArray list = view.getAsJsonArray("holograms");
        if (list.isEmpty()) g.centeredText(font, tr("hologram.none"), x + w / 2, listTop + 20, Ui.DIM);
        for (int i = 0; i < Math.min(visible, list.size()); i++) {
            JsonObject o = list.get(scroll + i).getAsJsonObject();
            int ry = listTop + i * (BTN + 3);
            Ui.slot(g, x + PAD, ry, w - 2 * PAD - 166, BTN);
            Component line = tr("hologram.line", o.get("id").getAsInt(), Component.translatable(o.has("period") ? Period.valueOf(o.get("period").getAsString()).translationKey() : "ygoacademy.period.champions"), o.get("where").getAsString());
            g.text(font, Ui.cut(font, line.getString(), w - 2 * PAD - 174), x + PAD + 4, ry + 4, Ui.TEXT, false);
        }
    }

    private void drawRanking(GuiGraphicsExtractor g) {
        if (honours) {
            int ly = top + BTN + 5, height = bottom() - ly - (admin() ? BTN + 3 : 0), visible = (height - 6) / HONOUR_LINE;
            Ui.slot(g, x + PAD, ly, w - 2 * PAD, height);
            List<Component> lines = honourLines();
            scroll = Math.clamp(scroll, 0, Math.max(0, lines.size() - visible));
            for (int i = 0; i < Math.min(visible, lines.size()); i++)
                g.text(font, Ui.cut(font, lines.get(scroll + i).getString(), w - 2 * PAD - 10), x + PAD + 5, ly + 5 + i * HONOUR_LINE,
                        lines.get(scroll + i).getStyle().getColor() == null ? Ui.TEXT : 0xFF000000 | lines.get(scroll + i).getStyle().getColor().getValue(), false);
            return;
        }
        int gy = top + BTN + 5, colW = (w - 2 * PAD - 8) / 3, listTop = gy + 34, visible = (bottom() - listTop - 4) / ROW;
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
            g.fill(cx + 1, gy + 1, cx + colW - 1, gy + 30, Ui.shade(color, 45));
            g.fill(cx + 1, gy + 1, cx + colW - 1, gy + 3, Ui.shade(color, 75));
            g.fill(cx + 1, gy + 28, cx + colW - 1, gy + 30, Ui.shade(color, 28));
            g.fill(cx + 1, gy + 30, cx + colW - 1, gy + 31, Ui.GOLD_DARK);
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
