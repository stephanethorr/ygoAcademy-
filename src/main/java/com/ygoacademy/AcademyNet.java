package com.ygoacademy;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.ygoacademy.logic.AcademyState;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Period;
import com.ygoacademy.logic.Points;
import com.ygoacademy.logic.Reward;
import com.ygoacademy.logic.Rules;
import com.ygoacademy.logic.Schedule;
import com.ygoacademy.logic.Tournament;
import com.ygocraft.core.booster.BoosterDefinition;
import com.ygocraft.core.deck.Deck;
import com.ygocraft.engine.card.CardData;
import com.ygocraft.mod.api.YgoApi;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Ce que l'écran de l'académie affiche. Le client ne fait que demander : « refresh », « cards » + une recherche, « sets », ou « decks ».
 * Toutes les actions de l'écran passent par les commandes {@code /academie}, donc par les mêmes contrôles.
 */
public final class AcademyNet {
    private AcademyNet() {}

    private static final int MAX_VIEW = 1 << 20, MAX_CARDS = 60, MAX_QUERY = 1000;

    /** Serveur → client : JSON, champ {@code type} = view, cards, sets ou decks. */
    public record View(String json) implements CustomPacketPayload {
        public static final Type<View> TYPE = new Type<>(Identifier.fromNamespaceAndPath(AcademyMod.MOD_ID, "view"));
        static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(MAX_VIEW), View::json, View::new);
        @Override public Type<View> type() { return TYPE; }
    }

    /** Client → serveur. */
    public record Request(String what, String arg) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(AcademyMod.MOD_ID, "request"));
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(16), Request::what,
                ByteBufCodecs.stringUtf8(MAX_QUERY), Request::arg, Request::new);
        @Override public Type<Request> type() { return TYPE; }
    }

    static void init() {
        PayloadTypeRegistry.clientboundPlay().register(View.TYPE, View.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (r, context) -> {
            ServerPlayer player = context.player();
            if (r.what().equals("refresh")) send(player, view(player, null));
            else if (r.what().equals("decks")) send(player, decks(player));  // toujours ceux du demandeur
            else if (r.what().equals("cards") && isAdmin(player)) send(player, cards(r.arg()));
            else if (r.what().equals("sets") && isAdmin(player)) send(player, sets());
        });
    }

    static boolean isAdmin(ServerPlayer player) {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    static final String OPEN_TOURNAMENT = "TOURNAMENT";

    /** Ouvre l'écran sur ce classement ({@link Period}) ou sur le tournoi. @return false si ce client n'a pas l'add-on */
    static boolean open(ServerPlayer player, String page) { return send(player, view(player, page)); }

    private static boolean send(ServerPlayer player, JsonObject json) {
        if (!ServerPlayNetworking.canSend(player, View.TYPE)) return false;
        ServerPlayNetworking.send(player, new View(json.toString()));
        return true;
    }

    private static JsonObject view(ServerPlayer player, String open) {
        AcademyState s = AcademyStore.state();
        boolean admin = isAdmin(player);
        JsonObject o = new JsonObject();
        o.addProperty("type", "view");
        if (open != null) o.addProperty("open", open);
        o.addProperty("admin", admin);
        o.addProperty("started", s.roster.started());
        s.roster.dormOf(player.getUUID()).ifPresent(d -> {
            o.addProperty("dorm", d.name());
            o.addProperty("home", s.dormPlaces.containsKey(d));
        });
        JsonObject rankings = new JsonObject();
        for (Period p : Period.values()) {
            JsonArray dorms = new JsonArray();
            for (Points.DormLine line : s.points.ranking(p, s.roster)) {
                JsonObject d = new JsonObject();
                d.addProperty("dorm", line.dorm().name());
                d.addProperty("rank", line.rank());
                d.addProperty("points", line.points());
                d.addProperty("own", line.own());
                JsonArray players = new JsonArray();
                for (Points.PlayerLine pl : line.players()) {
                    JsonObject e = new JsonObject();
                    e.addProperty("rank", pl.rank());
                    e.addProperty("name", s.roster.name(pl.player()));
                    e.addProperty("points", pl.points());
                    players.add(e);
                }
                d.add("players", players);
                dorms.add(d);
            }
            rankings.add(p.name(), dorms);
        }
        o.add("rankings", rankings);
        o.addProperty("arena", s.arena != null);
        o.addProperty("away", s.returns.containsKey(player.getUUID()));
        if (s.tournament != null) o.add("tournament", tournament(s, player));
        JsonArray schedules = new JsonArray(), champions = new JsonArray(), seasons = new JsonArray(), prizes = new JsonArray();
        s.schedules.values().forEach(p -> schedules.add(schedule(p)));
        s.champions.reversed().stream().limit(30).forEach(c -> champions.add(c.toJson()));
        s.seasons.reversed().stream().limit(12).forEach(x -> seasons.add(x.toJson()));
        s.seasonRewards.forEach(r -> {
            JsonObject e = r.toJson();
            e.addProperty("label", label(r));
            prizes.add(e);
        });
        o.add("schedules", schedules);
        o.add("champions", champions);
        o.add("seasons", seasons);
        o.add("season_rewards", prizes);
        o.addProperty("season", s.season != null);
        if (admin) {
            JsonObject presets = new JsonObject();
            s.presets.forEach((name, rules) -> presets.add(name, withCardNames(rules)));
            o.add("presets", presets);
            JsonArray players = new JsonArray(), holograms = new JsonArray(), places = new JsonArray();
            s.roster.knownNames().stream().sorted(String.CASE_INSENSITIVE_ORDER).forEach(name -> {
                JsonObject e = new JsonObject();
                e.addProperty("name", name);
                s.roster.findByName(name).flatMap(s.roster::dormOf).ifPresent(d -> e.addProperty("dorm", d.name()));
                players.add(e);
            });
            s.holograms.values().forEach(h -> {
                JsonObject e = new JsonObject();
                e.addProperty("id", h.id());
                if (h.period() != null) e.addProperty("period", h.period().name());
                e.addProperty("where", where(h));
                holograms.add(e);
            });
            for (Dorm d : s.dormPlaces.keySet()) places.add(d.name());
            o.add("players", players);
            o.add("holograms", holograms);
            o.add("places", places);
        }
        return o;
    }

    /** Le programme, avec en plus les noms des cartes et boosters pour pouvoir le modifier à l'écran. */
    private static JsonObject schedule(Schedule p) {
        JsonObject o = p.toJson().deepCopy(), draft = o.getAsJsonObject("draft");
        draft.add("rules", withCardNames(Rules.fromJson(draft.getAsJsonObject("rules"))));
        for (var e : draft.getAsJsonArray("rewards")) e.getAsJsonObject().addProperty("label", label(Reward.fromJson(e.getAsJsonObject())));
        o.addProperty("when", Tournaments.TIME.format(p.next()));
        return o;
    }

    private static JsonObject tournament(AcademyState s, ServerPlayer viewer) {
        Tournament t = s.tournament;
        JsonObject o = new JsonObject();
        o.addProperty("name", t.name());
        o.addProperty("started", t.started());
        o.addProperty("registered", t.players().contains(viewer.getUUID()));
        o.addProperty("playing", t.started() && !t.finished() && t.active(viewer.getUUID()));
        if (t.autoStart() != null && !t.started()) o.addProperty("auto_start", Tournaments.TIME.format(t.autoStart()));
        o.addProperty("win_points", t.winPoints());
        o.addProperty("duo", t.duo());
        o.addProperty("random_teams", t.randomTeams());
        o.addProperty("count", t.players().size());
        o.addProperty("min", t.minPlayers());
        if (t.finished()) o.add("winner", entrant(s, t, t.winner().orElseThrow()));   // pas avant la petite finale
        o.add("rules", withCardNames(t.rules()));
        JsonArray rewards = new JsonArray(), players = new JsonArray(), rounds = new JsonArray();
        for (Reward r : t.rewards()) {
            JsonObject e = r.toJson();
            e.addProperty("label", label(r));
            rewards.add(e);
        }
        for (UUID p : t.players()) {
            if (!t.entrant(p).equals(p)) continue;                 // le partenaire est sur la ligne de son équipe
            JsonObject e = entrant(s, t, p);
            UUID me = viewer.getUUID();
            if (t.duo() && !t.randomTeams() && !t.started() && !t.teamed(p) && !p.equals(me) && t.players().contains(me) && !t.teamed(me)) {
                e.addProperty("free", true);
                e.addProperty("invites_me", t.invited(p, me));
                e.addProperty("invited", t.invited(me, p));
            }
            players.add(e);
        }
        for (List<Tournament.Match> round : t.rounds()) {
            JsonArray ro = new JsonArray();
            for (Tournament.Match m : round) {
                JsonObject e = new JsonObject();
                if (m.a() != null) e.add("a", entrant(s, t, m.a()));
                if (m.b() != null) e.add("b", entrant(s, t, m.b()));
                e.addProperty("wins_a", m.winsA());
                e.addProperty("wins_b", m.winsB());
                if (m.winner() != null) e.addProperty("won", m.winner().equals(m.a()) ? "a" : "b");
                ro.add(e);
            }
            rounds.add(ro);
        }
        o.add("rewards", rewards);
        o.add("players", players);
        o.add("rounds", rounds);
        return o;
    }

    /** Comme {@link #person} (le nom sert aux commandes), avec en plus le nom affiché de l'équipe. */
    private static JsonObject entrant(AcademyState s, Tournament t, UUID id) {
        JsonObject o = person(s, id);
        o.addProperty("label", Tournaments.label(t, id));
        return o;
    }

    private static JsonObject person(AcademyState s, UUID id) {
        JsonObject o = new JsonObject();
        o.addProperty("name", s.roster.name(id));
        s.roster.dormOf(id).ifPresent(d -> o.addProperty("dorm", d.name()));
        return o;
    }

    private static JsonObject withCardNames(Rules rules) {
        JsonObject o = rules.toJson(), names = new JsonObject();
        for (long id : rules.cards().keySet()) names.addProperty(Long.toString(id), cardName(id));
        o.add("names", names);
        return o;
    }

    static String cardName(long id) { return YgoApi.get().cards().find(id).map(CardData::name).orElse(Long.toString(id)); }

    /** Nom de la carte ou du booster de cette récompense, vide pour l'argent et les points. */
    static String label(Reward r) {
        return switch (r.kind()) {
            case MONEY, POINTS -> "";
            case CARD -> cardName(Long.parseLong(r.ref()));
            case BOOSTER -> Gifts.booster(r.ref()).map(BoosterDefinition::name).orElse(r.ref());
        };
    }

    /** Les decks de ce joueur, et de lui seul, face aux règles du tournoi en cours. */
    private static JsonObject decks(ServerPlayer player) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "decks");
        JsonArray list = new JsonArray();
        o.add("decks", list);
        Tournament t = Tournaments.current();
        var profile = YgoApi.get().onlineProfile(player.getUUID()).orElse(null);
        if (t == null || profile == null) return o;
        List<Deck> decks = TournamentCommands.ownDecks(player);
        String active = YgoApi.get().activeDeck(player.getUUID()).map(Deck::id).orElse(null);
        var catalog = YgoApi.get().cards();
        for (Deck deck : decks) {
            Set<Long> bad = new HashSet<>();
            JsonArray problems = new JsonArray();
            for (Component p : Tournaments.deckProblems(t.rules(), player.getUUID(), deck, bad))
                problems.add(ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, p).getOrThrow());
            JsonObject e = new JsonObject();
            e.addProperty("id", deck.id());
            e.addProperty("name", deck.name());
            e.addProperty("active", deck.id().equals(active));
            e.add("problems", problems);
            e.add("main", ids(deck.main()));
            e.add("extra", ids(deck.extra()));
            e.add("side", ids(deck.side()));
            // une autre illustration d'une carte en cause est en cause aussi
            JsonArray wrong = new JsonArray();
            deck.copiesById().keySet().stream().filter(id -> bad.contains(id) || catalog.find(id).map(c -> bad.contains(c.id())).orElse(false)
                    || bad.contains(catalog.ruleId(id))).forEach(wrong::add);
            e.add("bad", wrong);
            list.add(e);
        }
        return o;
    }

    private static JsonArray ids(List<Long> cards) {
        JsonArray a = new JsonArray();
        cards.forEach(a::add);
        return a;
    }

    private static JsonObject sets() {
        JsonArray list = new JsonArray();
        YgoApi.get().giveableBoosters().stream().sorted(Comparator.comparing(BoosterDefinition::name)).forEach(set -> {
            JsonObject e = new JsonObject();
            e.addProperty("code", set.id());
            e.addProperty("name", set.name());
            list.add(e);
        });
        JsonObject o = new JsonObject();
        o.addProperty("type", "sets");
        o.add("sets", list);
        return o;
    }

    static String holoKey(AcademyState.Hologram h) { return h.period() == null ? "ygoacademy.period.champions" : h.period().translationKey(); }

    static String where(AcademyState.Hologram h) {
        var p = h.place();
        return Math.round(p.x()) + " " + Math.round(p.y()) + " " + Math.round(p.z()) + " (" + Identifier.parse(p.dimension()).getPath() + ")";
    }

    private static JsonObject cards(String query) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "cards");
        o.addProperty("query", query);
        JsonArray list = new JsonArray();
        searchCards(query).limit(MAX_CARDS).forEach(c -> {
            JsonObject e = new JsonObject();
            e.addProperty("id", c.art());
            JsonArray names = new JsonArray();
            YgoApi.get().cards().names(c.art()).forEach(names::add);
            e.add("names", names);
            list.add(e);
        });
        o.add("cards", list);
        return o;
    }

    /** Cartes dont le nom (dans une langue connue) contient ce texte, ou une liste de numéros. */
    static Stream<CardData> searchCards(String query) {
        String q = query.toLowerCase(Locale.ROOT).strip();
        var catalog = YgoApi.get().cards();
        if (q.matches("\\d{1,18}([\\s,;]+\\d{1,18})*[\\s,;]*"))
            return Stream.of(q.split("[\\s,;]+")).distinct().flatMap(n -> catalog.find(Long.parseLong(n)).stream());
        return catalog.all().stream().filter(c -> Stream.concat(Stream.of(c.name()), catalog.names(c.id()).stream()).anyMatch(n -> n.toLowerCase(Locale.ROOT).contains(q)));
    }

    /** La carte de ce numéro ou de ce nom exact. */
    static List<CardData> exactCard(String text) {
        var catalog = YgoApi.get().cards();
        if (text.matches("\\d{1,18}")) return catalog.find(Long.parseLong(text)).stream().toList();
        return searchCards(text).filter(c -> c.name().equalsIgnoreCase(text)
                || catalog.names(c.id()).stream().anyMatch(text::equalsIgnoreCase)).limit(1).toList();
    }
}
