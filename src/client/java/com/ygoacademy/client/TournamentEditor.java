package com.ygoacademy.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ygoacademy.RuleText;
import com.ygoacademy.logic.Reward;
import com.ygoacademy.logic.Rules;
import com.ygoacademy.logic.Schedule;
import com.ygoacademy.logic.Tournament;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Préparation d'un tournoi (opérateurs) : nom, règles, cartes interdites, récompenses. Le serveur revérifie tout. */
public final class TournamentEditor extends BaseScreen {
    public enum Page { GENERAL, CARDS, MONSTERS, BANNED, REWARDS, WHEN }

    private static final int BANNED = 0xFFFF5555, ALLOWED = 0xFF4FA06A, REWARD_ROW = 25;

    private final AcademyScreen parent;
    private Page page = Page.GENERAL;
    private String name = "", lp = "", amount = "1";
    private int bestOf = 1, place = 1;
    private boolean dorm, created, duo, randomTeams = true;
    private Reward.Kind kind = Reward.Kind.MONEY;
    /** « Quand » : {@code null} = tout de suite. */
    private Schedule.Repeat repeat;
    private DayOfWeek day;
    private String time = "20:00", open = "15", date = "";
    private String winPoints = "";
    private boolean season;                                        // seulement les récompenses de fin de saison
    private Integer editing;                                       // numéro du programme modifié
    /** Bornes tapées : « atk_min » → « 1000 » ; vide = pas de borne. */
    private final Map<String, String> bounds = new HashMap<>();
    private final Set<String> banned = new TreeSet<>();
    private Rules.Banlist banlist = Rules.Banlist.SERVER;
    private final Map<String, Integer> limits = new HashMap<>();
    private final Map<String, String> bannedCards = new LinkedHashMap<>(), cards = new LinkedHashMap<>(), boosters = new LinkedHashMap<>();
    private final List<JsonObject> rewards = new ArrayList<>();

    TournamentEditor(AcademyScreen parent) {
        super(tr("ui.create_tournament"));
        this.parent = parent;
    }

    /** Reprend un tournoi programmé pour le modifier. */
    TournamentEditor(AcademyScreen parent, JsonObject schedule) {
        this(parent);
        editing = schedule.get("id").getAsInt();
        repeat = Schedule.Repeat.valueOf(schedule.get("repeat").getAsString());
        day = schedule.has("day") ? DayOfWeek.valueOf(schedule.get("day").getAsString()) : null;
        time = schedule.get("time").getAsString();
        open = schedule.get("open").getAsString();
        String next = schedule.get("next").getAsString();           // aaaa-mm-jjThh:mm
        if (repeat == Schedule.Repeat.ONCE) date = next.substring(8, 10) + "/" + next.substring(5, 7);
        JsonObject draft = schedule.getAsJsonObject("draft");
        name = draft.get("name").getAsString();
        duo = draft.has("duo") && draft.get("duo").getAsBoolean();
        randomTeams = !duo || draft.get("random_teams").getAsBoolean();
        fill(draft.getAsJsonObject("rules"));
        winPoints = draft.has("win_points") && draft.get("win_points").getAsInt() > 0 ? draft.get("win_points").getAsString() : "";
        draft.getAsJsonArray("rewards").forEach(r -> rewards.add(r.getAsJsonObject()));
    }

    /** Récompenses de fin de saison : la page des prix seule, pour le dortoir vainqueur. */
    TournamentEditor(AcademyScreen parent, JsonArray current) {
        super(tr("ui.season_rewards"));
        this.parent = parent;
        season = true;
        page = Page.REWARDS;
        place = 1;
        dorm = true;
        current.forEach(r -> rewards.add(r.getAsJsonObject().deepCopy()));
    }

    @Override
    void receiveView(JsonObject json) {
        JsonObject before = parent.view();
        parent.receiveView(json);
        boolean open = json.has("tournament") && !json.getAsJsonObject("tournament").has("winner");
        if (created && open) back();
        else if (!json.get("presets").equals(before.get("presets"))) refresh();
    }

    private void back() {
        minecraft.gui.setScreen(parent);
        parent.show(AcademyScreen.Tab.TOURNAMENT);
    }

    @Override public void onClose() { back(); }

    public void show(Page p) {
        page = p;
        scroll = pickerScroll = 0;
        confirming = null;
        refresh();
    }

    @Override
    void wheel(int step, double mouseX) {
        if (page == Page.BANNED || page == Page.REWARDS && mouseX < rewardsX()) pickerScroll = Math.max(0, pickerScroll + step);
        else scroll = Math.max(0, scroll + step);
    }

    // ------------------------------------------------------------------ envoi

    private boolean valid() {
        return lp.matches("\\d{0,5}") && winPoints.matches("\\d{0,5}") && bounds.values().stream().allMatch(b -> b.matches("\\d{0,5}"));
    }

    private JsonObject rules() {
        JsonObject o = new JsonObject();
        JsonArray b = new JsonArray();
        JsonObject c = new JsonObject();
        banned.forEach(b::add);
        bannedCards.keySet().forEach(id -> c.addProperty(id, limits.get(id)));
        o.add("banned", b);
        o.add("limits", c);
        o.addProperty("banlist", banlist.name());
        for (String k : List.of("atk", "def", "level", "main")) {
            JsonArray r = new JsonArray();
            for (String side : List.of("_min", "_max")) {
                String v = bounds.getOrDefault(k + side, "");
                r.add(v.isEmpty() ? Rules.NONE : Integer.parseInt(v));
            }
            o.add(k, r);
        }
        o.addProperty("lp", lp.isEmpty() ? 0 : Integer.parseInt(lp));
        o.addProperty("best_of", bestOf);
        return o;
    }

    private void load(JsonObject rules) {
        fill(rules);
        refresh();
    }

    private void fill(JsonObject rules) {
        banned.clear();
        rules.getAsJsonArray("banned").forEach(e -> banned.add(e.getAsString()));
        bannedCards.clear();
        rules.getAsJsonObject("names").entrySet().forEach(e -> bannedCards.put(e.getKey(), e.getValue().getAsString()));
        limits.clear();
        rules.getAsJsonObject("limits").entrySet().forEach(e -> limits.put(e.getKey(), e.getValue().getAsInt()));
        banlist = Rules.Banlist.valueOf(rules.get("banlist").getAsString());
        for (String k : List.of("atk", "def", "level", "main"))
            for (int i = 0; i < 2; i++) {
                int v = rules.getAsJsonArray(k).get(i).getAsInt();
                bounds.put(k + (i == 0 ? "_min" : "_max"), v == Rules.NONE ? "" : Integer.toString(v));
            }
        lp = rules.get("lp").getAsInt() == 0 ? "" : rules.get("lp").getAsString();
        bestOf = rules.get("best_of").getAsInt();
    }

    private JsonObject named() {
        JsonObject o = new JsonObject();
        o.addProperty("name", name.strip());
        o.add("rules", rules());
        return o;
    }

    private void create() {
        if (season) {
            JsonArray prizes = new JsonArray();
            rewards.forEach(prizes::add);
            command("saison recompenses " + prizes);
            back();
            return;
        }
        JsonObject o = named();
        JsonArray list = new JsonArray();
        rewards.forEach(list::add);
        o.add("rewards", list);
        o.addProperty("duo", duo);
        o.addProperty("win_points", winPoints.isEmpty() ? 0 : Integer.parseInt(winPoints));
        o.addProperty("random_teams", randomTeams);
        if (repeat == null) {
            created = true;
            command("tournoi creer " + o);
            return;
        }
        JsonObject p = new JsonObject();
        p.add("draft", o);
        p.addProperty("repeat", repeat.name());
        if (day != null) p.addProperty("day", day.name());
        p.addProperty("time", time);
        if (repeat == Schedule.Repeat.ONCE && !date.isEmpty()) p.addProperty("date", date);
        p.addProperty("open", Integer.parseInt(open));
        if (editing != null) p.addProperty("id", editing);
        command("tournoi programmer " + p);
        back();
    }

    private boolean whenValid() {
        return repeat == null || time.matches("([01]\\d|2[0-3]):[0-5]\\d") && open.matches("[1-9]\\d{0,2}")
                && (repeat != Schedule.Repeat.ONCE || date.matches("|(0?[1-9]|[12]\\d|3[01])/(0?[1-9]|1[0-2])"));
    }

    private void initWhen() {
        List<Choice> when = new ArrayList<>();
        if (editing == null) when.add(new Choice(tr("ui.when.now"), Ui.GOLD, repeat == null, () -> { repeat = null; refresh(); }));
        for (Schedule.Repeat r : Schedule.Repeat.values())
            when.add(new Choice(tr("ui.when." + r.name().toLowerCase(Locale.ROOT)), Ui.GOLD, repeat == r, () -> {
                repeat = r;
                if (r == Schedule.Repeat.WEEKLY && day == null) day = DayOfWeek.MONDAY;
                refresh();
            }));
        row(x + PAD, top, w - 2 * PAD, when);
        if (repeat == null) return;
        int half = half(), lx = x + PAD;
        box(lx, top + 32, half, tr("ui.time"), time, 5, s -> { time = s; refresh(); });
        box(lx, top + 64, half, tr("ui.open_minutes"), open, 3, s -> { open = s; refresh(); });
        if (repeat == Schedule.Repeat.ONCE) box(lx + half + 8, top + 32, half, tr("ui.date"), date, 5, s -> { date = s; refresh(); });
        if (repeat != Schedule.Repeat.WEEKLY) return;
        Component label = day == null ? tr("ui.day.next") : tr("ui.day." + day.name().toLowerCase(Locale.ROOT));
        button(lx + half + 8, top + 32, half, label, Ui.GOLD, false, true, () -> {       // chaque clic : le jour suivant
            if (day == null) day = DayOfWeek.MONDAY;
            else day = day.plus(1);
            refresh();
        });
    }

    // ------------------------------------------------------------------ mise en page

    @Override
    protected void init() {
        frame();
        List<Choice> pages = new ArrayList<>();
        for (Page p : Page.values()) pages.add(new Choice(tr("ui.page." + p.name().toLowerCase(Locale.ROOT)), Ui.GOLD, page == p, () -> show(p)));
        if (!season) row(x + PAD, y + 24, w - 2 * PAD, pages);
        switch (page) {
            case GENERAL -> initGeneral();
            case CARDS -> initCards();
            case MONSTERS -> initMonsters();
            case BANNED -> initBanlist();
            case REWARDS -> initRewards();
            case WHEN -> initWhen();
        }
        button(x + PAD, y + 4, 52, tr("ui.back"), Ui.GOLD, false, true, this::back);
        button(x + w - PAD - 68, y + 4, 68, tr(editing != null || season ? "ui.save" : repeat != null ? "ui.schedule" : "ui.create"), 0xFF55DD77, false, season || !name.isBlank() && valid() && whenValid(), this::create);
    }

    private int half() { return (w - 2 * PAD - 8) / 2; }

    private void range(String key, int bx, int by, int bw) {
        for (int i = 0; i < 2; i++) {
            String side = i == 0 ? "_min" : "_max";
            box(bx + i * (bw / 2 + 1), by, bw / 2 - 1, tr(i == 0 ? "ui.min" : "ui.max", RuleText.name(key)), tr(i == 0 ? "ui.hint_min" : "ui.hint_max"), bounds.getOrDefault(key + side, ""), 5, s -> {
                bounds.put(key + side, s);
                refresh();
            });
        }
    }

    private void initGeneral() {
        int half = half(), lx = x + PAD, rx = lx + half + 8;
        box(lx, top + 11, half, tr("ui.tournament_name"), name, Tournament.MAX_NAME, s -> { name = s; refresh(); });
        row(lx, top + 43, half, List.of(new Choice(tr("ui.one_game"), Ui.GOLD, bestOf == 1, () -> { bestOf = 1; refresh(); }),
                new Choice(tr("ui.three_games"), Ui.GOLD, bestOf == 3, () -> { bestOf = 3; refresh(); })));
        box(lx, top + 75, half, tr("ui.lp"), lp, 5, s -> { lp = s; refresh(); });
        range("main", lx, top + 107, half);
        box(lx, top + 139, half, tr("ui.win_points"), winPoints, 5, s -> { winPoints = s; refresh(); });
        JsonObject presets = parent.view().getAsJsonObject("presets");
        List<String> names = new ArrayList<>(presets.keySet());
        row(rx, top + 11, half, List.of(new Choice(tr("ui.solo"), Ui.GOLD, !duo, () -> { duo = false; refresh(); }),
                new Choice(tr("ui.duo"), Ui.GOLD, duo, () -> { duo = true; refresh(); })));
        if (duo) row(rx, top + 29, half, List.of(new Choice(tr("ui.teams_random"), Ui.GOLD, randomTeams, () -> { randomTeams = true; refresh(); }),
                new Choice(tr("ui.teams_chosen"), Ui.GOLD, !randomTeams, () -> { randomTeams = false; refresh(); })));
        int visible = (bottom() - top - 75) / (BTN + 2);
        scroll = Math.clamp(scroll, 0, Math.max(0, names.size() - visible));
        button(rx, top + 57, half, tr("ui.save_preset"), Ui.GOLD, false, !name.isBlank() && valid(), () -> command("tournoi regles enregistrer " + named()));
        for (int i = 0; i < Math.min(visible, names.size()); i++) {
            String n = names.get(scroll + i);
            int ry = top + 75 + i * (BTN + 2);
            button(rx, ry, half - 21, Component.literal(n), 0xFF8890A8, false, true, () -> load(presets.getAsJsonObject(n)));
            button(rx + half - 18, ry, 18, Component.literal("✕"), 0xFFFF6666, false, true, () -> command("tournoi regles supprimer " + n));
        }
    }

    /** Grille d'interrupteurs : vert = autorisé, rouge et barré d'une croix = interdit. @return la hauteur utilisée */
    private int toggles(List<String> rules, int by, int columns, int step) {
        int cw = (w - 2 * PAD - 3 * (columns - 1)) / columns;
        for (int i = 0; i < rules.size(); i++) {
            String r = rules.get(i);
            boolean off = banned.contains(r);
            Component label = Component.literal(off ? "✕ " : "").append(r.equals("spell") || r.equals("trap") ? tr("ui.all_of_them") : RuleText.shortName(r));
            button(x + PAD + i % columns * (cw + 3), by + i / columns * step, cw, label, off ? BANNED : ALLOWED, off, true, () -> {
                if (off) banned.remove(r); else banned.add(r);
                refresh();
            });
        }
        return (rules.size() + columns - 1) / columns * step;
    }

    private static List<String> starting(String prefix) { return Rules.CATEGORIES.stream().filter(c -> c.startsWith(prefix)).toList(); }

    private void initCards() {
        toggles(Rules.CATEGORIES.subList(0, 8), top + 10, 4, 17);
        toggles(Rules.ATTRIBUTES, top + 54, 4, 17);
        toggles(starting("spell"), top + 98, 4, 17);
        toggles(starting("trap"), top + 142, 4, 17);
    }

    private void initMonsters() {
        int third = (w - 2 * PAD - 12) / 3;
        range("atk", x + PAD, top + 10, third);
        range("def", x + PAD + third + 6, top + 10, third);
        range("level", x + PAD + 2 * (third + 6), top + 10, third);
        toggles(Rules.RACES, top + 40, 4, 17);
    }

    private void initBanlist() {
        List<Choice> modes = new ArrayList<>();
        for (Rules.Banlist m : Rules.Banlist.values())
            modes.add(new Choice(tr("ui.banlist." + m.name().toLowerCase(Locale.ROOT)), Ui.GOLD, banlist == m, () -> { banlist = m; refresh(); }));
        row(x + PAD, top, w - 2 * PAD, modes);
        if (banlist != Rules.Banlist.SERVER) picker(true, x + PAD, top + 32, w - 2 * PAD, bottom(), bannedCards, limits);
    }

    private int rewardsX() { return x + PAD + (w - 2 * PAD) * 62 / 100 + 6; }

    private void initRewards() {
        int lx = x + PAD, lw = rewardsX() - 6 - lx, rx = rewardsX(), rw = x + w - PAD - rx;
        List<Choice> places = new ArrayList<>(), kinds = new ArrayList<>();
        for (int p : Reward.PLACES) places.add(new Choice(tr("reward.place." + p), Ui.GOLD, place == p, () -> { place = p; refresh(); }));
        if (!season) {
            row(lx, top, lw, places.subList(0, 4));
            row(lx, top + 18, lw, places.subList(4, places.size()));
        }
        if (!season) row(lx, top + 36, lw, List.of(new Choice(tr("ui.to_player"), Ui.GOLD, !dorm, () -> { dorm = false; refresh(); }),
                new Choice(tr("ui.to_dorm"), Ui.GOLD, dorm, () -> { dorm = true; refresh(); })));
        for (Reward.Kind k : Reward.Kind.values())
            if (!season || k != Reward.Kind.POINTS) kinds.add(new Choice(tr("ui.kind." + k.name().toLowerCase(Locale.ROOT)), Ui.GOLD, kind == k, () -> { kind = k; pickerScroll = 0; refresh(); }));
        row(lx, top + 54, lw, kinds);
        boolean listed = kind == Reward.Kind.CARD || kind == Reward.Kind.BOOSTER;
        Map<String, String> chosen = kind == Reward.Kind.CARD ? cards : boosters;
        box(lx, top + 72, 66, tr("ui.amount"), amount, 12, s -> { amount = s; refresh(); });
        boolean ok = amount.matches(listed ? "[1-9]\\d?" : "[1-9]\\d{0,11}") && (!listed || !chosen.isEmpty())
                && rewards.size() + (listed ? chosen.size() : 1) <= Tournament.MAX_REWARDS;
        button(lx + 69, top + 72, lw - 69, tr("ui.add"), 0xFF55DD77, false, ok, () -> {
            if (listed) chosen.forEach(this::addReward); else addReward("", "");
            chosen.clear();
            refresh();
        });
        if (listed) picker(kind == Reward.Kind.CARD, lx, top + 91, lw, bottom(), chosen);
        scroll = Math.clamp(scroll, 0, Math.max(0, rewards.size() - visibleRewards()));
        for (int i = 0; i < Math.min(visibleRewards(), rewards.size()); i++) {
            JsonObject r = rewards.get(scroll + i);
            button(rx + rw - 18, top + 12 + i * REWARD_ROW + 3, 16, Component.literal("✕"), 0xFFFF6666, false, true, () -> { rewards.remove(r); refresh(); });
        }
    }

    private int visibleRewards() { return (bottom() - top - 12) / REWARD_ROW; }

    private void addReward(String ref, String label) {
        JsonObject o = new Reward(place, dorm, kind, Long.parseLong(amount), ref).toJson();
        o.addProperty("label", label);
        rewards.add(o);
    }

    // ------------------------------------------------------------------ dessin

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        Ui.panel(g, x, y, w, h);
        g.centeredText(font, title, x + w / 2, y + 9, Ui.GOLD);
        int lx = x + PAD;
        switch (page) {
            case GENERAL -> {
                label(g, "ui.tournament_name", lx, top);
                label(g, "ui.match", lx, top + 32);
                label(g, "ui.lp", lx, top + 64);
                label(g, "ui.deck_size", lx, top + 96);
                label(g, "ui.win_points", lx, top + 128);
                label(g, "ui.format", lx + half() + 8, top);
                label(g, "ui.presets", lx + half() + 8, top + 46);
            }
            case CARDS -> {
                label(g, "ui.monsters", lx, top);
                label(g, "ui.attributes", lx, top + 44);
                label(g, "ui.spells", lx, top + 88);
                label(g, "ui.traps", lx, top + 132);
            }
            case MONSTERS -> {
                int third = (w - 2 * PAD - 12) / 3 + 6;
                label(g, "rule.atk", lx, top);
                label(g, "rule.def", lx + third, top);
                label(g, "rule.level", lx + 2 * third, top);
                label(g, "ui.races", lx, top + 30);
            }
            case BANNED -> g.text(font, banlist == Rules.Banlist.SERVER ? tr("ui.banlist_server_help") : tr("ui.banned_count", bannedCards.size()), lx, top + 21, Ui.GOLD, false);
            case REWARDS -> drawRewards(g);
            case WHEN -> {
                if (repeat == null) break;
                label(g, "ui.time", lx, top + 21);
                label(g, "ui.open_minutes", lx, top + 53);
                if (repeat != Schedule.Repeat.DAILY) label(g, repeat == Schedule.Repeat.ONCE ? "ui.date" : "ui.day", lx + half() + 8, top + 21);
            }
        }
        drawFooter(g, tr(season ? "ui.page_help.season" : "ui.page_help." + page.name().toLowerCase(Locale.ROOT)), Ui.DIM);
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void drawRewards(GuiGraphicsExtractor g) {
        int rx = rewardsX(), rw = x + w - PAD - rx;
        g.text(font, tr("ui.rewards_count", rewards.size()), rx, top + 1, Ui.GOLD, false);
        for (int i = 0; i < Math.min(visibleRewards(), rewards.size()); i++) {
            JsonObject r = rewards.get(scroll + i);
            int ry = top + 12 + i * REWARD_ROW;
            Ui.slot(g, rx, ry, rw, REWARD_ROW - 3);
            g.text(font, Ui.cut(font, TournamentView.who(r).getString(), rw - 24), rx + 4, ry + 2, Ui.DIM, false);
            g.text(font, Ui.cut(font, TournamentView.what(r).getString(), rw - 24), rx + 4, ry + 12, Ui.TEXT, false);
        }
    }
}
