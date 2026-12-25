package com.ygoacademy.gametest;

import com.mojang.authlib.GameProfile;
import com.ygoacademy.AcademyConfig;
import com.ygoacademy.AcademyStore;
import com.ygoacademy.client.AcademyScreen;
import com.ygoacademy.client.TournamentEditor;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Period;
import com.ygoacademy.logic.Reward;
import com.ygoacademy.logic.Rules;
import com.ygoacademy.logic.Tournament;
import com.ygocraft.core.deck.Deck;
import com.ygocraft.core.deck.DeckProblem;
import com.ygocraft.engine.card.CardData;
import com.ygocraft.engine.card.MonsterFrame;
import com.ygocraft.mod.api.YgoApi;
import com.ygocraft.mod.duel.DuelManager;
import com.ygocraft.core.duel.DuelSession;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static com.ygoacademy.gametest.AcademyClientTest.check;
import static com.ygoacademy.gametest.AcademyClientTest.layout;
import static com.ygoacademy.gametest.AcademyClientTest.player;
import static com.ygoacademy.gametest.AcademyClientTest.press;
import static com.ygoacademy.gametest.AcademyClientTest.type;

/** Un tournoi du début à la fin : création à la souris, contrôle des decks, duels, forfait, correction, récompenses. */
final class TournamentSteps {
    private TournamentSteps() {}

    private static final int FAKES = 6;                            // les six premiers joueurs fictifs d'AcademyClientTest.sample

    private static UUID fake(int i) { return new UUID(8, i); }
    private static Tournament current() { return AcademyStore.state().tournament; }
    private static long fusion, other;
    private static List<Long> vanillas;

    static void run(ClientGameTestContext ctx, TestSingleplayerContext world) {
        world.getServer().runOnServer(s -> {
            UUID me = player(s).getUUID();
            var normal = YgoApi.get().cards().all().stream().filter(c -> c.isMonster() && !c.needsScript() && c.monster().frame() == MonsterFrame.NORMAL
                    && c.id() != 89631139 && c.monster().atk() <= 3000 && codes(me, c.id(), false).isEmpty()).map(CardData::id).limit(15).toList();
            vanillas = normal.subList(1, 15);
            other = normal.getFirst();
            fusion = YgoApi.get().cards().all().stream().filter(c -> c.isMonster() && c.monster().frame() == MonsterFrame.FUSION).findFirst().orElseThrow().id();
            check(AcademyClientTest.run(s, false, "tournoi"), "écran du tournoi");
        });
        ctx.waitForScreen(AcademyScreen.class);
        ctx.waitTicks(5);
        editor(ctx);
        world.getServer().runOnServer(TournamentSteps::registration);
        ctx.waitTicks(25);
        shots(ctx, "inscriptions");
        deckPreview(ctx, world);
        world.getServer().runOnServer(TournamentSteps::play);
        ctx.waitTicks(25);
        shots(ctx, "arbre");
        world.getServer().runOnServer(TournamentSteps::finish);
        ctx.waitTicks(25);
        shots(ctx, "fini");
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
        realDuels(ctx, world);
    }

    /** Deux joueurs connectés, deux manches gagnées : tout est lancé et enregistré sans qu'ils se défient. */
    private static void realDuels(ClientGameTestContext ctx, TestSingleplayerContext world) {
        UUID rival = new UUID(9, 9);
        var server = world.getServer();
        server.runOnServer(s -> {
            AcademyConfig.get().tournoi_delai_duel_secondes = 1;
            join(s, rival, "Rival");
        });
        server.waitFor(s -> YgoApi.get().onlineProfile(rival).isPresent(), 400);
        server.runOnServer(s -> {
            UUID me = player(s).getUUID();
            check(!me.equals(rival), "le vrai client reste le premier joueur");
            // carte limitée par le serveur, en 3 exemplaires : seule la banlist personnalisée la permet
            long limited = YgoApi.get().cards().all().stream().filter(c -> c.isMonster() && !c.isExtraDeck()).map(CardData::id).filter(id ->
                    codes(me, id, true).isEmpty() && !codes(me, id, false).isEmpty()).findFirst().orElseThrow(() -> new AssertionError("aucune carte limitée"));
            List<Long> main = new java.util.ArrayList<>(main(37));
            main.addAll(Collections.nCopies(3, limited));
            deck(me, main, List.of());
            deck(rival, main(40), List.of());
            for (var mode : Rules.Banlist.values()) {
                var rules = new Rules(java.util.Set.of(), Rules.Range.ANY, Rules.Range.ANY, Rules.Range.ANY, Rules.Range.ANY, java.util.Map.of(), 4321, 3, mode);
                var draft = new Tournament("Finale", rules, List.of(Reward.fromJson(com.google.gson.JsonParser.parseString(
                        "{place:1,dorm:false,kind:BOOSTER,amount:2,ref:'ygocraft:lob_classic'}").getAsJsonObject()))).toJson();
                if (mode != Rules.Banlist.SERVER && current().name().equals("Finale")) check(AcademyClientTest.run(s, true, "tournoi annuler confirmer"), "annuler");
                check(AcademyClientTest.run(s, true, "tournoi creer " + draft), "créer " + mode);
                check(AcademyClientTest.run(s, false, "tournoi inscription") == (mode == Rules.Banlist.CUSTOM), "carte limitée, banlist " + mode);
                if (mode == Rules.Banlist.CUSTOM) break;                       // SERVER, puis CUSTOM : celle qui sert ensuite
            }
            current().register(rival);
            deck(rival, main(39), List.of());                                  // changé après l'inscription
            check(AcademyClientTest.run(s, true, "tournoi lancer"), "lancer la finale");
        });
        ctx.waitTicks(80);
        server.runOnServer(s -> {
            check(!YgoApi.get().isDueling(rival), "deck incorrect : le duel attend");
            deck(rival, main(40), List.of());
        });
        server.waitFor(s -> YgoApi.get().isDueling(rival), 200);
        ctx.waitTicks(20);
        ctx.takeScreenshot("tournoi_duel");
        server.runOnServer(s -> {
            var session = session(rival);
            check(YgoApi.get().isDueling(player(s).getUUID()), "les deux jouent");
            check(session.engine().state().player(0).lifePoints() == 4321 && session.engine().state().player(1).lifePoints() == 4321, "LP du tournoi");
            check(!AcademyClientTest.run(s, false, "dortoir"), "pas de téléportation en plein duel");
            DuelManager.get().forfeit(s.getPlayerList().getPlayer(rival));
        });
        server.waitFor(s -> YgoApi.get().isDueling(rival), 200);               // deuxième manche, lancée toute seule
        server.runOnServer(s -> {
            UUID me = player(s).getUUID();
            var m = current().lastMatch(me).orElseThrow();
            check(m.winsA() + m.winsB() == 1 && rival.equals(m.starts()), "première manche enregistrée");
            check(session(rival).engine().state().turnPlayer() == session(rival).seatOf(rival), "le perdant commence");
            DuelManager.get().forfeit(player(s));
        });
        server.waitFor(s -> YgoApi.get().isDueling(rival), 200);
        server.runOnServer(s -> {
            UUID me = player(s).getUUID();
            check(session(rival).engine().state().turnPlayer() == session(rival).seatOf(me), "l'autre perdant commence");
            check(AcademyClientTest.run(s, true, "tournoi gagnant " + player(s).getScoreboardName()), "décision de l'admin");
            check(!YgoApi.get().isDueling(me) && !YgoApi.get().isDueling(rival), "duel arrêté par la décision");
            check(current().winner().orElseThrow().equals(me), "tournoi fini");
        });
        server.waitFor(s -> player(s).getInventory().getNonEquipmentItems().stream().filter(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i.getItem())
                .toString().equals("ygocraft:sealed_booster")).mapToInt(net.minecraft.world.item.ItemStack::getCount).sum() == 2, 200);
        duoDuel(ctx, world, rival);
        schedules(ctx, world, rival);
        watching(ctx, world, rival);
        extras(ctx, world);
        server.runOnServer(s -> s.getPlayerList().remove(s.getPlayerList().getPlayer(rival)));
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
    }

    /** Programmé chaque jour à l'écran, modifié, ouvert puis lancé à l'heure, et supprimé. */
    private static void schedules(ClientGameTestContext ctx, TestSingleplayerContext world, UUID rival) {
        var server = world.getServer();
        var before = new Tournament[1];                            // remis à la fin : la suite du test le relit
        server.runOnServer(s -> before[0] = current());
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
        server.runOnServer(s -> check(AcademyClientTest.run(s, true, "tournoi"), "écran du tournoi"));
        ctx.waitForScreen(AcademyScreen.class);
        ctx.waitTicks(5);
        press(ctx, "Créer un tournoi");
        ctx.runOnClient(mc -> type(mc.gui.screen(), "Nom du tournoi", "Tournoi du soir"));
        page(ctx, TournamentEditor.Page.WHEN);
        press(ctx, "Chaque semaine");
        shots(ctx, "quand");
        press(ctx, "Programmer");
        ctx.waitForScreen(AcademyScreen.class);
        ctx.waitTicks(30);
        press(ctx, "Programmés (1)");
        shots(ctx, "programmes");
        press(ctx, "Modifier");
        page(ctx, TournamentEditor.Page.WHEN);
        press(ctx, "Une fois");
        shots(ctx, "une_fois");
        press(ctx, "Chaque jour");
        press(ctx, "Enregistrer");
        ctx.waitForScreen(AcademyScreen.class);
        ctx.waitTicks(30);
        server.runOnServer(s -> {
            var planned = AcademyStore.state().schedules;
            var p = planned.get(1);
            check(planned.size() == 1 && p.repeat() == com.ygoacademy.logic.Schedule.Repeat.DAILY, "modifié, pas en double");
            var start = p.next();
            com.ygoacademy.Tournaments.schedules(start.minusMinutes(15));
            check(current().name().equals("Tournoi du soir") && start.equals(current().autoStart()), "inscriptions ouvertes");
            check(tab(s).contains("inscriptions ouvertes") && tab(s).contains("Lancement le"), "liste Tab : " + tab(s));
            check(planned.get(1).next().equals(start.plusDays(1)), "reprogrammé le lendemain");
            current().register(player(s).getUUID());
            current().register(rival);
            com.ygoacademy.Tournaments.schedules(start);
            check(tab(s).contains("en cours") && tab(s).contains("Prévu"), "liste Tab : " + tab(s));
            check(current().started(), "lancé à l'heure");
            com.ygoacademy.Tournaments.schedules(start.plusDays(1).minusMinutes(1));
            check(current().started() && planned.get(1).next().equals(start.plusDays(2)), "sauté : un tournoi est en cours");
            check(AcademyClientTest.run(s, true, "tournoi annuler confirmer"), "annuler");
            com.ygoacademy.Tournaments.schedules(start.plusDays(2).minusMinutes(1));
            com.ygoacademy.Tournaments.schedules(start.plusDays(2));
            check(current() == null, "annulé faute d'inscrits");
            check(AcademyClientTest.run(s, true, "tournoi programme supprimer 1") && planned.isEmpty(), "supprimé");
            AcademyStore.state().tournament = before[0];
            AcademyStore.changed();
        });
    }

    /** Le vrai client, hors tournoi, regarde sans bouger un duel entre deux autres joueurs. */
    private static void watching(ClientGameTestContext ctx, TestSingleplayerContext world, UUID rival) {
        var server = world.getServer();
        UUID other = new UUID(9, 12);
        var before = new Tournament[1];
        var previous = new long[1][];
        server.runOnServer(s -> join(s, other, "Autre"));
        server.waitFor(s -> YgoApi.get().onlineProfile(other).isPresent(), 400);
        server.runOnServer(s -> {
            before[0] = current();
            var rules = new Rules(java.util.Set.of(), Rules.Range.ANY, Rules.Range.ANY, Rules.Range.ANY, Rules.Range.ANY, java.util.Map.of(), 0, 1, Rules.Banlist.SERVER);
            check(AcademyClientTest.run(s, true, "tournoi creer " + new Tournament("Public", rules, List.of()).toJson()), "créer");
            deck(rival, main(40), List.of());
            deck(other, main(40), List.of());
            current().winPoints(30);
            current().register(rival);
            current().register(other);
            check(!AcademyClientTest.run(s, false, "tournoi regarder Rival"), "aucun duel à regarder");
            check(AcademyClientTest.run(s, true, "tournoi lancer"), "lancer");
        });
        server.waitFor(s -> YgoApi.get().isDueling(rival), 300);
        ctx.waitTicks(30);
        double x = server.computeOnServer(s -> {                 // bien au-delà de la portée des spectateurs
            var viewer = player(s);
            viewer.teleportTo(viewer.getX() + 2000, viewer.getY(), viewer.getZ());
            return viewer.getX();
        });
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
        ctx.runOnClient(mc -> mc.options.keyPlayerList.setDown(true));
        ctx.waitTicks(10);
        ctx.takeScreenshot("tournoi_tab");
        ctx.runOnClient(mc -> mc.options.keyPlayerList.setDown(false));
        server.runOnServer(s -> check(AcademyClientTest.run(s, false, "tournoi regarder Rival"), "regarder"));
        ctx.waitTicks(30);
        ctx.takeScreenshot("tournoi_spectateur");
        server.runOnServer(s -> {
            var viewer = player(s);
            check(viewer.getX() == x, "pas déplacé");
            check(DuelManager.get().duelIdOf(viewer.getUUID()) != null && !YgoApi.get().isDueling(viewer.getUUID()), "spectateur");
            var state = AcademyStore.state();
            var rivalDorm = state.roster.dormOf(rival).orElseThrow();
            long points = state.points.total(Period.DAY, rivalDorm);
            int champions = state.champions.size();
            DuelManager.get().forfeit(s.getPlayerList().getPlayer(other));
            previous[0] = new long[]{points, champions};
        });
        server.waitFor(s -> current().finished(), 300);
        server.runOnServer(s -> {
            var state = AcademyStore.state();
            var rivalDorm = state.roster.dormOf(rival).orElseThrow();
            long points = previous[0][0];
            int champions = (int) previous[0][1];
            check(state.points.total(Period.DAY, rivalDorm) >= points + 30, "points pour la victoire en duel");
            check(state.champions.size() == champions + 1 && state.champions.getLast().winners().equals("Rival"), "palmarès");
            AcademyStore.state().tournament = before[0];
            AcademyStore.changed();
            s.getPlayerList().remove(s.getPlayerList().getPlayer(other));
        });
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
    }

    /** Palmarès, saisons, hologramme des champions, rappels et liste des programmés vue à l'écran. */
    private static void extras(ClientGameTestContext ctx, TestSingleplayerContext world) {
        var server = world.getServer();
        var finished = new Tournament[1];
        server.runOnServer(s -> {
            finished[0] = current();
            check(AcademyClientTest.run(s, true, "saison activer"), "saisons");
            check(AcademyClientTest.run(s, true, "saison recompenses [{place:1,dorm:true,kind:MONEY,amount:100,ref:''}]"), "récompense de saison");
            check(!AcademyClientTest.run(s, true, "saison recompenses [{place:1,dorm:true,kind:POINTS,amount:1,ref:''}]"), "pas de points en prix");
            check(!AcademyClientTest.run(s, false, "saison arreter"), "réservé aux admins");
            var state = AcademyStore.state();
            int gifts = state.gifts.size(), past = state.seasons.size();
            var month = state.season;
            com.ygoacademy.Tournaments.season(month.plusMonths(1));
            check(state.seasons.size() == past + 1 && state.gifts.size() > gifts && state.points.total(Period.TOTAL, Dorm.RED) == 0, "saison terminée");
            state.season = month;
            var now = java.time.LocalDateTime.of(2027, 3, 1, 19, 0);
            state.tournament = new Tournament("Rappel", current().rules(), List.of()).autoStart(now.plusMinutes(20));
            var before = current();
            com.ygoacademy.Tournaments.schedules(now);
            com.ygoacademy.Tournaments.schedules(now.plusMinutes(10));
            com.ygoacademy.Tournaments.schedules(now.plusMinutes(19));
            check(current() == before, "rappels sans rien lancer");
            check(AcademyClientTest.run(s, true, "tournoi annuler confirmer"), "annuler");
            check(AcademyClientTest.run(s, false, "palmares"), "palmarès pour tous");
            check(AcademyClientTest.run(s, true, "hologramme creer champions"), "hologramme des champions");
        });
        ctx.waitTicks(30);
        server.runOnServer(s -> check(AcademyClientTest.run(s, false, "classement"), "classement"));
        ctx.waitForScreen(AcademyScreen.class);
        ctx.waitTicks(10);
        press(ctx, "Palmarès");
        ctx.waitTicks(5);
        shots(ctx, "palmares");
        press(ctx, "Récompense de saison");
        ctx.waitTicks(5);
        shots(ctx, "saison");
        press(ctx, "Retour");
        ctx.waitTicks(5);
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
        server.runOnServer(s -> {
            AcademyStore.state().season = null;
            var holos = AcademyStore.state().holograms;
            holos.values().stream().filter(h -> h.period() == null).map(h -> h.id()).toList().forEach(holos::remove);
            AcademyStore.state().tournament = finished[0];
            AcademyStore.changed();
        });
    }

    private static String tab(MinecraftServer s) { return com.ygoacademy.Tournaments.tabText().getString(); }

    /** Un joueur fictif connecté ; il répond aux contrôles de présence, sinon le serveur le déconnecte. */
    private static void join(MinecraftServer s, UUID id, String name) {
        var profile = new GameProfile(id, name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var link = new Connection(PacketFlow.SERVERBOUND) {
            @Override public void send(Packet<?> packet, io.netty.channel.ChannelFutureListener listener, boolean flush) {
                if (packet instanceof ClientboundKeepAlivePacket k && getPacketListener() instanceof ServerGamePacketListenerImpl l)
                    l.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId()));
            }
        };
        new io.netty.channel.embedded.EmbeddedChannel(link);
        s.getPlayerList().placeNewPlayer(link, new ServerPlayer(s, player(s).level(), profile, cookie.clientInformation()), cookie);
    }

    /** 2 contre 2 à équipes au choix : invitation acceptée, les deux autres mis ensemble, duel à quatre lancé et compté. */
    private static void duoDuel(ClientGameTestContext ctx, TestSingleplayerContext world, UUID rival) {
        var server = world.getServer();
        List<UUID> others = List.of(new UUID(9, 10), new UUID(9, 11));
        server.runOnServer(s -> {
            join(s, others.get(0), "Allie");
            join(s, others.get(1), "Quatre");
        });
        server.waitFor(s -> others.stream().allMatch(p -> YgoApi.get().onlineProfile(p).isPresent()), 400);
        server.runOnServer(s -> {
            UUID me = player(s).getUUID();
            var rules = new Rules(java.util.Set.of(), Rules.Range.ANY, Rules.Range.ANY, Rules.Range.ANY, Rules.Range.ANY, java.util.Map.of(), 4321, 1, Rules.Banlist.SERVER);
            var draft = new Tournament("Duo", rules, List.of()).duo(false).toJson();
            check(AcademyClientTest.run(s, true, "tournoi creer " + draft), "créer en 2v2");
            deck(me, main(40), List.of());
            for (UUID p : others) deck(p, main(40), List.of());
            for (UUID p : List.of(me, rival, others.get(0), others.get(1))) current().register(p);
            check(current().invite(others.get(0), me) == Tournament.Invite.SENT, "invitation");
        });
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
        server.runOnServer(s -> check(AcademyClientTest.run(s, false, "tournoi"), "écran du tournoi 2v2"));
        ctx.waitForScreen(AcademyScreen.class);
        ctx.waitTicks(10);
        shots(ctx, "duo_inscriptions");
        server.runOnServer(s -> {
            check(AcademyClientTest.run(s, false, "tournoi equipe Allie"), "invitation acceptée");
            check(current().entrant(player(s).getUUID()).equals(others.get(0)), "équipe formée");
            check(AcademyClientTest.run(s, true, "tournoi lancer"), "lancer le 2v2");
            check(current().entrant(rival).equals(current().entrant(others.get(1))), "les deux autres ensemble");
        });
        ctx.waitTicks(25);
        shots(ctx, "duo_arbre");
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
        server.waitFor(s -> YgoApi.get().isDueling(rival), 200);
        ctx.waitTicks(20);
        ctx.takeScreenshot("tournoi_duo_duel");
        server.runOnServer(s -> {
            for (UUID p : others) check(YgoApi.get().isDueling(p), "les quatre jouent");
            check(session(rival).engine().state().player(0).lifePoints() == 4321, "LP par équipe");
            DuelManager.get().forfeit(s.getPlayerList().getPlayer(rival));
        });
        server.waitFor(s -> current().finished(), 200);
        server.runOnServer(s -> {
            check(current().winner().orElseThrow().equals(current().entrant(player(s).getUUID())), "victoire de mon équipe comptée");
            for (UUID p : others) s.getPlayerList().remove(s.getPlayerList().getPlayer(p));
        });
    }

    private static DuelSession session(UUID player) {
        try {
            var field = DuelManager.class.getDeclaredField("duels");
            field.setAccessible(true);
            return (DuelSession) ((java.util.Map<?, ?>) field.get(DuelManager.get())).get(YgoApi.get().duelOf(player).orElseThrow());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** « Mes decks » : le deck accepté, puis un deck refusé (Fusion interdite, deck trop petit, carte interdite). */
    private static void deckPreview(ClientGameTestContext ctx, TestSingleplayerContext world) {
        world.getServer().runOnServer(s -> {
            var profile = YgoApi.get().onlineProfile(player(s).getUUID()).orElseThrow();
            profile.lock().lock();
            try {
                var cards = new java.util.ArrayList<>(main(30));
                cards.addAll(List.of(89631139L, 89631139L, other));
                profile.addCards(89631139L, 3);
                profile.addCards(other, 3);
                profile.putDeck(new Deck("refuse", "Dragons", cards, List.of(fusion), List.of()));
                profile.putDeck(new Deck("second", "Second deck", main(40), List.of(), List.of()));
            } finally {
                profile.lock().unlock();
            }
        });
        press(ctx, "Mes decks");
        ctx.waitTicks(30);
        shots(ctx, "deck_accepte");
        press(ctx, "✔ Second deck");
        press(ctx, "Jouer avec");
        ctx.waitTicks(30);
        world.getServer().runOnServer(s -> {
            check(YgoApi.get().activeDeck(player(s).getUUID()).orElseThrow().id().equals("second"), "deck actif choisi à l'écran");
            check(AcademyClientTest.run(s, false, "tournoi deck Test"), "choisir par son nom");
            check(!AcademyClientTest.run(s, false, "tournoi deck inconnu"), "deck inconnu refusé");
        });
        ctx.waitTicks(30);
        press(ctx, "✕ Dragons");
        ctx.waitTicks(30);
        shots(ctx, "deck_refuse");
        // première carte du deck : sa fiche s'affiche dans la colonne de droite
        for (int width : new int[]{960, 1280}) {
            ctx.getInput().resizeWindow(width, 720);
            ctx.waitTicks(5);
            int[] card = ctx.computeOnClient(mc -> {
                var screen = mc.gui.screen();
                int scale = (int) mc.getWindow().getGuiScale(), w = Math.min(screen.width - 12, 540), h = Math.min(screen.height - 12, 320);
                return new int[]{((screen.width - w) / 2 + 8 + (w < 400 ? 84 : 104) + 17) * scale, ((screen.height - h) / 2 + 24 + 112) * scale};
            });
            ctx.getInput().setCursorPos(card[0], card[1]);
            ctx.waitTicks(40);
            ctx.takeScreenshot("tournoi_" + width + "_deck_fiche");
        }
        ctx.getInput().setCursorPos(0, 0);
        press(ctx, "Retour");
    }

    private static void shots(ClientGameTestContext ctx, String name) {
        for (int width : new int[]{960, 1280}) {
            ctx.getInput().resizeWindow(width, 720);
            ctx.waitTicks(5);
            ctx.runOnClient(mc -> layout(mc.gui.screen()));
            ctx.takeScreenshot("tournoi_" + width + "_" + name);
        }
    }

    private static void editor(ClientGameTestContext ctx) {
        press(ctx, "Créer un tournoi");
        ctx.runOnClient(mc -> {
            type(mc.gui.screen(), "Nom du tournoi", "Coupe GX");
            type(mc.gui.screen(), "LP de départ", "8000");
            type(mc.gui.screen(), "Deck min", "40");
            type(mc.gui.screen(), "Deck max", "60");
        });
        page(ctx, TournamentEditor.Page.CARDS);
        for (String b : new String[]{"Fusion", "Rituel", "DIVIN", "Terrain"}) press(ctx, b);
        shots(ctx, "categories");
        page(ctx, TournamentEditor.Page.MONSTERS);
        ctx.runOnClient(mc -> type(mc.gui.screen(), "ATK max", "3000"));
        press(ctx, "Dieu Créateur");
        shots(ctx, "monstres");
        page(ctx, TournamentEditor.Page.BANNED);
        shots(ctx, "banlist_serveur");
        press(ctx, "Les deux");
        ctx.runOnClient(mc -> type(mc.gui.screen(), "Nom ou numéros de cartes…", other + ", 89631139 " + fusion));
        ctx.waitTicks(10);
        press(ctx, "Tout (3)");
        ctx.runOnClient(mc -> mc.gui.screen().children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractButton b
                && b.getMessage().getString().startsWith("✕ Blue-Eyes")).map(c -> (net.minecraft.client.gui.components.AbstractButton) c).findFirst().orElseThrow().onPress(null));
        shots(ctx, "banlist");
        page(ctx, TournamentEditor.Page.REWARDS);
        ctx.runOnClient(mc -> type(mc.gui.screen(), "Quantité", "500"));
        press(ctx, "Ajouter");
        press(ctx, "Points");
        press(ctx, "À son dortoir");
        press(ctx, "Ajouter");
        press(ctx, "Au joueur");
        press(ctx, "Cartes");
        ctx.runOnClient(mc -> type(mc.gui.screen(), "Quantité", "2"));
        ctx.runOnClient(mc -> type(mc.gui.screen(), "Nom ou numéros de cartes…", other + " 89631139"));
        ctx.waitTicks(10);
        // survol d'une carte de la liste : sa fiche s'ouvre à droite
        ctx.getInput().resizeWindow(1280, 720);
        ctx.waitTicks(5);
        int[] at = ctx.computeOnClient(mc -> mc.gui.screen().children().stream()
                .filter(c -> c instanceof net.minecraft.client.gui.components.AbstractButton b && b.getMessage().getString().contains("Blue-Eyes"))
                .map(c -> (net.minecraft.client.gui.components.AbstractButton) c).map(b -> new int[]{
                        (int) ((b.getX() + 20) * mc.getWindow().getGuiScale()), (int) ((b.getY() + 8) * mc.getWindow().getGuiScale())}).findFirst().orElseThrow());
        ctx.getInput().setCursorPos(at[0], at[1]);
        ctx.waitTicks(40);
        ctx.takeScreenshot("tournoi_recompense_fiche");
        ctx.getInput().setCursorPos(0, 0);
        press(ctx, "Tout (2)");
        press(ctx, "Ajouter");
        press(ctx, "3e");
        press(ctx, "2e");
        press(ctx, "Boosters");
        ctx.waitTicks(10);
        ctx.runOnClient(mc -> type(mc.gui.screen(), "Chercher une extension…", "legend"));
        ctx.runOnClient(mc -> mc.gui.screen().children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractButton b
                && b.getMessage().getString().contains("Legend")).map(c -> (net.minecraft.client.gui.components.AbstractButton) c).findFirst().orElseThrow().onPress(null));
        shots(ctx, "recompenses");
        press(ctx, "Ajouter");
        press(ctx, "3e");
        press(ctx, "Argent");
        press(ctx, "Ajouter");
        page(ctx, TournamentEditor.Page.GENERAL);
        press(ctx, "Enregistrer ces règles");
        ctx.waitTicks(10);
        shots(ctx, "general");
        press(ctx, "Créer");
        ctx.waitForScreen(AcademyScreen.class);
    }

    private static void page(ClientGameTestContext ctx, TournamentEditor.Page page) {
        ctx.runOnClient(mc -> ((TournamentEditor) mc.gui.screen()).show(page));
        ctx.waitTicks(3);
    }

    private static void deck(UUID player, List<Long> main, List<Long> extra) {
        var profile = YgoApi.get().onlineProfile(player).orElseThrow();
        profile.lock().lock();
        try {
            for (var part : List.of(main, extra)) for (long id : part) if (profile.count(id) < 3) profile.addCards(id, 3);
            profile.putDeck(new Deck("test", "Test", main, extra, List.of()));
            profile.setActiveDeck("test");
        } finally {
            profile.lock().unlock();
        }
    }

    /** {@code size} cartes acceptées par le serveur, 3 exemplaires de chaque. */
    private static List<Long> main(int size) { return java.util.stream.IntStream.range(0, size).mapToObj(i -> vanillas.get(i / 3)).toList(); }

    private static java.util.Set<DeckProblem.Code> codes(UUID player, long card, boolean ignoreBanlist) {
        return YgoApi.get().validateDeck(player, new Deck("x", "x", Collections.nCopies(3, card), List.of(), List.of()), ignoreBanlist).stream()
                .filter(p -> p.cardId() != 0 && p.code() != DeckProblem.Code.NOT_ENOUGH_OWNED).map(DeckProblem::code).collect(java.util.stream.Collectors.toSet());
    }

    private static void registration(MinecraftServer s) {
        Tournament t = current();
        check(t.rewards().size() == 6 && t.rules().lp() == 8000 && t.rules().cards().equals(java.util.Map.of(other, 0, 89631139L, 1, fusion, 0)) && t.rules().banlist() == com.ygoacademy.logic.Rules.Banlist.BOTH, "tournoi reçu comme préparé : " + t.toJson());
        check(AcademyStore.state().presets.containsKey("Coupe GX"), "règles enregistrées");
        deck(player(s).getUUID(), main(40), List.of(fusion));
        check(!AcademyClientTest.run(s, false, "tournoi inscription"), "deck avec Fusion refusé");
        deck(player(s).getUUID(), main(39), List.of());
        check(!AcademyClientTest.run(s, false, "tournoi inscription"), "deck trop petit refusé");
        deck(player(s).getUUID(), main(40), List.of());
        check(AcademyClientTest.run(s, false, "tournoi inscription"), "deck conforme accepté");
        check(!AcademyClientTest.run(s, true, "tournoi creer " + "{}"), "un seul tournoi à la fois");
        for (int i = 0; i < FAKES; i++) t.register(fake(i));
        AcademyStore.changed();
    }

    private static void play(MinecraftServer s) {
        var p = player(s);
        double x = p.getX();
        check(!AcademyClientTest.run(s, false, "tournoi set") && !AcademyClientTest.run(s, false, "tournoi rassembler"), "lieu réservé aux admins");
        check(!AcademyClientTest.run(s, false, "tournoi aller") && !AcademyClientTest.run(s, false, "tournoi retour"), "pas encore de lieu");
        check(AcademyClientTest.run(s, true, "tournoi set"), "lieu du tournoi");
        p.teleportTo(x + 100, p.getY(), p.getZ());
        check(AcademyClientTest.run(s, true, "tournoi lancer"), "lancer");
        check(Math.abs(p.getX() - x) < 0.01, "amené au tournoi");
        p.teleportTo(x + 3, p.getY(), p.getZ());
        check(AcademyClientTest.run(s, true, "tournoi rassembler") && AcademyStore.state().returns.get(p.getUUID()).x() == x + 100, "rappelé : le retour reste le premier endroit");
        check(!AcademyClientTest.run(s, false, "tournoi inscription"), "inscriptions fermées");
        UUID me = player(s).getUUID();
        Tournament t = current();
        // 7 inscrits : une seule exemption. Si elle est pour moi, je joue le tour suivant.
        while (t.lastMatch(me).filter(Tournament.Match::playable).isEmpty()) {
            var m = t.playable().getFirst();
            check(AcademyClientTest.run(s, true, "tournoi gagnant " + AcademyStore.state().roster.name(m.a())), "victoire donnée");
        }
        UUID foe = t.lastMatch(me).orElseThrow().opponent(me);
        check(AcademyClientTest.run(s, true, "tournoi gagnant " + p.getScoreboardName()), "victoire donnée");
        check(t.between(me, foe).isEmpty() && !t.lastMatch(me).orElseThrow().has(foe), "match suivant");
    }

    private static void finish(MinecraftServer s) {
        Tournament t = current();
        UUID me = player(s).getUUID();
        var profile = YgoApi.get().onlineProfile(me).orElseThrow();
        long wallet = profile.wallet(), red = AcademyStore.state().points.total(Period.DAY, Dorm.RED);
        int cards = profile.count(other);
        check(AcademyClientTest.run(s, false, "tournoi abandonner"), "abandonner");
        check(AcademyClientTest.run(s, true, "tournoi gagnant " + player(s).getScoreboardName()) && !t.out().contains(me), "abandon corrigé par l'admin");
        for (int guard = 0; !t.finished() && guard < 20; guard++) {
            var m = t.playable().getFirst();
            check(AcademyClientTest.run(s, true, "tournoi gagnant " + AcademyStore.state().roster.name(m.has(me) ? me : m.a())), "victoire");
        }
        check(t.winner().orElseThrow().equals(me), "vainqueur");
        check(profile.wallet() == wallet + 500 && profile.count(other) == cards + 2, "argent et cartes du vainqueur");
        check(AcademyStore.state().points.total(Period.DAY, Dorm.RED) == red + 500, "points au dortoir, une seule fois");
        UUID second = t.placed(2).iterator().next();
        check(AcademyStore.state().gifts.stream().anyMatch(g -> g.player().equals(second) && g.kind() == com.ygoacademy.logic.Gift.Kind.BOOSTER), "booster du finaliste en attente");
        double x = player(s).getX();
        check(AcademyClientTest.run(s, false, "tournoi retour") && Math.abs(player(s).getX() - x - 100) < 0.01, "revenu où il était");
        check(!AcademyClientTest.run(s, false, "tournoi retour"), "un seul retour");
        player(s).teleportTo(x, player(s).getY(), player(s).getZ());
        check(!AcademyClientTest.run(s, true, "tournoi gagnant Jaden"), "rien ne se corrige après les récompenses");
    }
}
