package com.ygoacademy.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.ygoacademy.AcademyNet;
import com.ygoacademy.logic.Dorm;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** Ce que partagent les écrans de l'académie : cadre, boutons, champs, messages, choix de cartes et d'extensions. */
abstract class BaseScreen extends Screen {
    static final int PAD = 8, BTN = 16;
    private static final int MESSAGE_TICKS = 120, SEARCH_ALL = 60;

    record Choice(Component label, int accent, boolean selected, boolean active, Runnable press) {
        Choice(Component label, int accent, boolean selected, Runnable press) { this(label, accent, selected, true, press); }
    }

    int x, y, w, h, top;                                           // cadre ; top = sous les onglets
    int scroll, pickerScroll;
    String confirming;
    private int ticks, messageTicks;
    private Component message;
    private String cardFilter = "", setFilter = "";
    /** Dernière réponse à la recherche de cartes, et toutes les extensions : référence → nom. */
    private Map<String, String> found = new LinkedHashMap<>(), sets;
    private boolean cardsAsked;

    BaseScreen(Component title) { super(title); }

    abstract void receiveView(JsonObject json);
    abstract void wheel(int step, double mouseX);
    void receiveDecks(JsonObject json) {}

    final void receive(JsonObject json) {
        switch (json.get("type").getAsString()) {
            case "cards" -> {
                if (!json.get("query").getAsString().equals(cardFilter)) return;         // réponse à une recherche déjà remplacée
                found = new LinkedHashMap<>();
                for (JsonElement e : json.getAsJsonArray("cards")) found.put(e.getAsJsonObject().get("id").getAsString(), cardName(e.getAsJsonObject()));
                refresh();
            }
            case "sets" -> {
                sets = new LinkedHashMap<>();
                for (JsonElement e : json.getAsJsonArray("sets")) sets.put(e.getAsJsonObject().get("code").getAsString(), e.getAsJsonObject().get("name").getAsString());
                refresh();
            }
            case "decks" -> receiveDecks(json);
            default -> receiveView(json);
        }
    }

    private static String cardName(JsonObject c) {
        List<String> names = new ArrayList<>();
        for (JsonElement n : c.getAsJsonArray("names")) if (!names.contains(n.getAsString())) names.add(n.getAsString());
        return String.join(" / ", names);
    }

    void showMessage(Component m) { message = m; messageTicks = MESSAGE_TICKS; }

    static MutableComponent tr(String key, Object... args) { return Component.translatable("ygoacademy." + key, args); }
    static MutableComponent dormName(Dorm d) { return Component.translatable(d.translationKey()); }
    static String number(long n) { return String.format(Locale.ROOT, "%,d", n).replace(',', ' '); }

    void command(String command) { minecraft.player.connection.sendCommand("academie " + command); request("refresh", ""); }
    void request(String what, String arg) { ClientPlayNetworking.send(new AcademyNet.Request(what, arg)); }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (++ticks % 20 == 0) request("refresh", "");
        if (messageTicks > 0) messageTicks--;
    }

    @Override
    public final boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        wheel((scrollY != 0 ? scrollY : scrollX) > 0 ? -1 : 1, mouseX);      // Maj + molette arrive parfois en horizontal
        refresh();
        return true;
    }

    // ------------------------------------------------------------------ éléments

    private final Map<EditBox, String> boxes = new LinkedHashMap<>();

    /** Reconstruit l'écran en gardant le champ en cours de saisie. */
    void refresh() {
        EditBox old = getFocused() instanceof EditBox b ? b : null;
        String name = old == null ? null : boxes.get(old);
        int cursor = old == null ? 0 : old.getCursorPosition();
        boxes.clear();
        rebuildWidgets();
        boxes.forEach((box, id) -> {
            if (!id.equals(name)) return;
            setFocused(box);
            box.moveCursorTo(cursor, false);
        });
    }

    void frame() {
        w = Math.min(width - 12, 420);
        h = Math.min(height - 12, 250);
        x = (width - w) / 2;
        y = (height - h) / 2;
        top = y + 46;
    }

    int bottom() { return y + h - 22; }                            // au-dessus de la ligne de message

    void button(int bx, int by, int bw, Component label, int accent, boolean selected, boolean active, Runnable press) {
        var b = new Ui.Btn(bx, by, bw, BTN, label, accent, selected, press);
        b.active = active;
        if (font.width(label) > bw - 6) b.setTooltip(Tooltip.create(label));
        addRenderableWidget(b);
    }

    /** Rangée de boutons sur toute la largeur, chacun selon la longueur de son texte. */
    void row(int bx, int by, int bw, List<Choice> choices) {
        int free = bw - 3 * (choices.size() - 1);
        int text = choices.stream().mapToInt(c -> font.width(c.label())).sum(), extra = Math.max(0, free - text), done = 0, cx = bx;
        for (int i = 0; i < choices.size(); i++) {
            Choice c = choices.get(i);
            int part = i == choices.size() - 1 ? free - done : Math.min(font.width(c.label()), free * font.width(c.label()) / Math.max(1, text)) + extra / choices.size();
            button(cx, by, part, c.label(), c.accent(), c.selected(), c.active(), c.press());
            done += part;
            cx += part + 3;
        }
    }

    /** Choix à deux clics pour ce qui ne s'annule pas. */
    Choice confirm(String key, boolean active, Runnable action) {
        boolean sure = key.equals(confirming);
        return new Choice(tr(sure ? "ui.sure" : key), sure ? 0xFFFF5555 : Ui.GOLD, sure, active, () -> {
            confirming = sure ? null : key;
            if (sure) action.run();
            refresh();
        });
    }

    void confirmButton(int bx, int by, int bw, String key, String command) { row(bx, by, bw, List.of(confirm(key, true, () -> command(command)))); }

    void box(int bx, int by, int bw, Component name, String value, int max, Consumer<String> changed) { box(bx, by, bw, name, name, value, max, changed); }

    void box(int bx, int by, int bw, Component name, Component hint, String value, int max, Consumer<String> changed) {
        EditBox e = new EditBox(font, bx, by, bw, BTN, name);
        e.setMaxLength(max);
        e.setHint(hint.copy().withStyle(EditBox.SEARCH_HINT_STYLE));
        e.setValue(value);
        e.setResponder(changed);
        addRenderableWidget(e);
        boxes.put(e, name.getString());
    }

    /**
     * Liste à choix multiples : cartes (recherche par nom, ou plusieurs numéros d'un coup) ou extensions. Champ vide : les choix déjà faits
     * viennent en tête.
     */
    void picker(boolean cards, int px, int py, int pw, int pBottom, Map<String, String> chosen) { picker(cards, px, py, pw, pBottom, chosen, null); }

    /** @param limits banlist : chaque clic passe de interdite à limitée à 1, puis à 2, puis libre ; {@code null} = simple choix */
    void picker(boolean cards, int px, int py, int pw, int pBottom, Map<String, String> chosen, Map<String, Integer> limits) {
        if (cards && !cardsAsked) { cardsAsked = true; request("cards", cardFilter); }
        if (!cards && sets == null) { sets = new LinkedHashMap<>(); request("sets", ""); }
        String filter = cards ? cardFilter : setFilter;
        Map<String, String> list = new LinkedHashMap<>();
        if (filter.isBlank()) list.putAll(chosen);
        if (cards) list.putAll(found);
        else sets.forEach((code, name) -> { if ((code + " " + name).toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT).strip())) list.put(code, name); });
        boolean addAll = cards && !filter.isBlank() && found.size() > 1 && found.size() < SEARCH_ALL;
        int aw = addAll ? 60 : 0;
        box(px, py, pw - aw, tr(cards ? "ui.search_card" : "ui.search_set"), filter, cards ? 900 : 60, s -> {
            pickerScroll = 0;
            if (cards) { cardFilter = s; request("cards", s); } else setFilter = s;
            refresh();
        });
        if (addAll) button(px + pw - aw + 3, py, aw - 3, tr("ui.all_n", found.size()), Ui.GOLD, false, true, () -> {
            chosen.putAll(found);
            if (limits != null) found.keySet().forEach(id -> limits.putIfAbsent(id, 0));
            refresh();
        });
        int listTop = py + BTN + 3, visible = Math.max(0, (pBottom - listTop + 2) / (BTN + 2));
        pickerScroll = Math.clamp(pickerScroll, 0, Math.max(0, list.size() - visible));
        List<Map.Entry<String, String>> entries = List.copyOf(list.entrySet());
        for (int i = 0; i < Math.min(visible, entries.size()); i++) {
            var e = entries.get(pickerScroll + i);
            boolean on = chosen.containsKey(e.getKey());
            int limit = on && limits != null ? limits.get(e.getKey()) : -1;
            String mark = !on ? "" : limit < 0 ? "✔ " : limit == 0 ? "✕ " : limit + " max · ";
            int color = limit == 0 ? 0xFFFF5555 : limit == 1 ? 0xFFFF9A3D : limit == 2 ? 0xFFE8D040 : cards ? 0xFFB98A5A : 0xFF9A7BD8;
            button(px, listTop + i * (BTN + 2), pw, Component.literal(mark + e.getValue()), color, on, true, () -> {
                if (limits != null && !on) limits.put(e.getKey(), 0);
                if (limit == 0 || limit == 1) limits.put(e.getKey(), limit + 1);
                else if (on) chosen.remove(e.getKey()); else chosen.put(e.getKey(), e.getValue());
                refresh();
            });
        }
    }

    // ------------------------------------------------------------------ dessin

    void drawFrame(GuiGraphicsExtractor g, Component title) {
        Ui.panel(g, x, y, w, h);
        g.centeredText(font, title, x + w / 2, y + 9, Ui.GOLD);
        int tw = font.width(title) / 2 + 8;
        g.fill(x + PAD, y + 13, x + w / 2 - tw, y + 14, Ui.GOLD_DARK);
        g.fill(x + w / 2 + tw, y + 13, x + w - PAD, y + 14, Ui.GOLD_DARK);
    }

    /** Dernière réponse du serveur, sinon ce texte. */
    void drawFooter(GuiGraphicsExtractor g, Component idle, int color) {
        boolean live = messageTicks > 0;
        g.centeredText(font, Ui.cut(font, (live ? message : idle).getString().replace('\n', ' '), w - 2 * PAD), x + w / 2, y + h - 14, live ? Ui.TEXT : color);
    }

    void label(GuiGraphicsExtractor g, String key, int lx, int ly) { g.text(font, tr(key), lx, ly, Ui.GOLD, false); }
}
