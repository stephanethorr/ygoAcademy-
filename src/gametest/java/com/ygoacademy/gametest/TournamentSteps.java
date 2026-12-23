package com.ygoacademy.gametest;

import com.ygoacademy.AcademyStore;
import com.ygoacademy.client.AcademyScreen;
import com.ygoacademy.client.TournamentEditor;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Period;
import com.ygoacademy.logic.Tournament;
import com.ygocraft.core.deck.Deck;
import com.ygocraft.engine.card.MonsterFrame;
import com.ygocraft.mod.api.YgoApi;
import com.ygocraft.mod.api.YgoEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;

import java.lang.reflect.Proxy;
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
    private static long vanilla, fusion, other;

    static void run(ClientGameTestContext ctx, TestSingleplayerContext world) {
        world.getServer().runOnServer(s -> {
            var vanillas = YgoApi.get().cards().all().stream().filter(c -> c.isMonster() && !c.needsScript() && c.monster().frame() == MonsterFrame.NORMAL
                    && c.id() != 89631139 && c.monster().atk() <= 3000).limit(2).toList();
            vanilla = vanillas.get(0).id();
            other = vanillas.get(1).id();
            fusion = YgoApi.get().cards().all().stream().filter(c -> c.isMonster() && c.monster().frame() == MonsterFrame.FUSION).findFirst().orElseThrow().id();
            check(AcademyClientTest.run(s, false, "tournoi"), "écran du tournoi");
        });
        ctx.waitForScreen(AcademyScreen.class);
        ctx.waitTicks(5);
        editor(ctx);
        world.getServer().runOnServer(TournamentSteps::registration);
        ctx.waitTicks(25);
        shots(ctx, "inscriptions");
        world.getServer().runOnServer(TournamentSteps::play);
        ctx.waitTicks(25);
        shots(ctx, "arbre");
        world.getServer().runOnServer(TournamentSteps::finish);
        ctx.waitTicks(25);
        shots(ctx, "fini");
        ctx.runOnClient(mc -> mc.gui.setScreen(null));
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
            type(mc.gui.screen(), "LP de départ (à venir)", "8000");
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
        press(ctx, "Tout (2)");
        press(ctx, "Ajouter");
        press(ctx, "2e");
        press(ctx, "Boosters");
        ctx.waitTicks(10);
        ctx.runOnClient(mc -> type(mc.gui.screen(), "Chercher une extension…", "legend"));
        ctx.runOnClient(mc -> mc.gui.screen().children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractButton b
                && b.getMessage().getString().contains("Legend")).map(c -> (net.minecraft.client.gui.components.AbstractButton) c).findFirst().orElseThrow().onPress(null));
        shots(ctx, "recompenses");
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

    private static void deck(MinecraftServer s, List<Long> main, List<Long> extra) {
        var profile = YgoApi.get().onlineProfile(player(s).getUUID()).orElseThrow();
        profile.lock().lock();
        try {
            profile.putDeck(new Deck("test", "Test", main, extra, List.of()));
            profile.setActiveDeck("test");
        } finally {
            profile.lock().unlock();
        }
    }

    private static void registration(MinecraftServer s) {
        Tournament t = current();
        check(t.rewards().size() == 5 && t.rules().lp() == 8000 && t.rules().cards().equals(java.util.Map.of(other, 0, 89631139L, 1, fusion, 0)) && t.rules().banlist() == com.ygoacademy.logic.Rules.Banlist.BOTH, "tournoi reçu comme préparé : " + t.toJson());
        check(AcademyStore.state().presets.containsKey("Coupe GX"), "règles enregistrées");
        deck(s, Collections.nCopies(40, vanilla), List.of(fusion));
        check(!AcademyClientTest.run(s, false, "tournoi inscription"), "deck avec Fusion refusé");
        deck(s, Collections.nCopies(39, vanilla), List.of());
        check(!AcademyClientTest.run(s, false, "tournoi inscription"), "deck trop petit refusé");
        deck(s, Collections.nCopies(40, vanilla), List.of());
        check(AcademyClientTest.run(s, false, "tournoi inscription"), "deck conforme accepté");
        check(!AcademyClientTest.run(s, true, "tournoi creer " + "{}"), "un seul tournoi à la fois");
        for (int i = 0; i < FAKES; i++) t.register(fake(i));
        AcademyStore.changed();
    }

    private static void duel(UUID a, UUID b, UUID winner, String reason) {
        YgoEvents.DUEL_STARTED.invoker().onStart("test", a, b);
        YgoEvents.DUEL_ENDED.invoker().onEnd("test", winner, reason);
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
        duel(me, foe, me, "lp_zero");
        check(t.between(me, foe).isPresent(), "adversaire sans deck : le duel ne compte pas");
        YgoApi real = YgoApi.get();
        // les joueurs fictifs n'ont pas de profil : celui du vrai joueur leur sert de deck
        YgoApi.Holder.set((YgoApi) Proxy.newProxyInstance(YgoApi.class.getClassLoader(), new Class<?>[]{YgoApi.class},
                (proxy, m, args) -> m.invoke(real, m.getName().equals("onlineProfile") ? new Object[]{me} : args)));
        try {
            duel(me, foe, null, "server_stopped");
            check(t.lastMatch(me).orElseThrow().playable(), "duel arrêté : à rejouer");
            deck(s, Collections.nCopies(40, vanilla), List.of(fusion));
            duel(me, foe, me, "lp_zero");
            check(t.between(me, foe).isPresent(), "deck changé après l'inscription : refusé");
            deck(s, Collections.nCopies(40, vanilla), List.of());
            duel(foe, me, me, "lp_zero");
        } finally {
            YgoApi.Holder.set(real);
        }
        check(t.between(me, foe).isEmpty() && !t.lastMatch(me).orElseThrow().has(foe), "victoire enregistrée toute seule");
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
