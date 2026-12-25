package com.ygoacademy.gametest;

import com.ygoacademy.AcademyStore;
import com.ygoacademy.client.AcademyScreen;
import com.ygoacademy.logic.Dorm;
import com.ygoacademy.logic.Period;
import com.ygocraft.mod.api.YgoApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;

import java.util.UUID;

/** Vrai client, vrai serveur intégré : commandes, écran, hologrammes, puis redémarrage du monde. */
public final class AcademyClientTest implements FabricClientGameTest {
    private static final UUID ABSENT = new UUID(7, 1);

    @Override
    public void runTest(ClientGameTestContext ctx) {
        ctx.getInput().resizeWindow(1280, 720);
        ctx.runOnClient(mc -> {
            mc.options.languageCode = "fr_fr";
            mc.getLanguageManager().setSelected("fr_fr");
            mc.reloadResourcePacks();
        });
        ctx.waitTicks(60);
        TestWorldSave save;
        try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
            save = world.getWorldSave();
            world.getConnection().waitForChunksRender();
            world.getServer().waitFor(s -> YgoApi.get().onlineProfile(player(s).getUUID()).isPresent(), 400);
            world.getServer().runOnServer(AcademyClientTest::commands);
            ctx.waitTicks(25);
            world.getServer().runOnServer(s -> {
                check(player(s).getDisplayName().getString().startsWith("[") && player(s).getDisplayName().getString().contains("] " + player(s).getScoreboardName()),
                        "nom d'équipe devant le pseudo");
                check(count(s) == 2, "2 hologrammes, trouvés : " + count(s));
                sample(s);
            });
            screens(ctx, world);
            TournamentSteps.run(ctx, world);
            worldShots(ctx, world);
        }
        try (TestSingleplayerContext world = save.open()) {
            world.getConnection().waitForChunksRender();
            ctx.waitTicks(60);
            world.getServer().runOnServer(s -> {
                check(count(s) == 2, "hologrammes sans doublon après redémarrage : " + count(s));
                check(AcademyStore.state().gifts.stream().filter(g -> g.player().equals(ABSENT)).count() == 6, "dons d'un absent gardés, « tous » compris");
                check(AcademyStore.state().tournament.finished() && AcademyStore.state().presets.containsKey("Coupe GX"), "tournoi gardé");
                check(AcademyStore.state().dormPlaces.size() == 3, "arrivées gardées");
            });
        }
        System.out.println("[YGO Academy test] OK");
    }

    static ServerPlayer player(MinecraftServer s) { return s.getPlayerList().getPlayers().getFirst(); }

    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    private static int count(MinecraftServer s) {
        int n = 0;
        for (var e : player(s).level().getAllEntities()) if (e instanceof Display.TextDisplay) n++;
        return n;
    }

    /** Lance une commande comme le joueur, opérateur ou non. @return true si elle a réussi */
    static boolean run(MinecraftServer s, boolean op, String command) {
        boolean[] ok = {false};
        CommandSourceStack src = player(s).createCommandSourceStack()
                .withPermission(op ? LevelBasedPermissionSet.GAMEMASTER : LevelBasedPermissionSet.ALL).withCallback((success, result) -> ok[0] = success);
        s.getCommands().performPrefixedCommand(src, "academie " + command);
        return ok[0];
    }

    private static void commands(MinecraftServer s) {
        ServerPlayer p = player(s);
        String me = p.getScoreboardName();
        var profile = YgoApi.get().onlineProfile(p.getUUID()).orElseThrow();
        check(!run(s, false, "team repartir"), "commande admin refusée à un joueur");
        check(!run(s, false, "dortoir"), "pas de dortoir : téléportation refusée");
        check(run(s, true, "team repartir"), "première répartition sans confirmation");
        Dorm first = AcademyStore.state().roster.dormOf(p.getUUID()).orElseThrow();
        check(run(s, true, "team repartir"), "demande de confirmation");
        check(AcademyStore.state().roster.dormOf(p.getUUID()).orElseThrow() == first, "rien ne change sans « confirmer »");
        check(!run(s, false, "team bleu " + me) && !run(s, false, "team ra " + me) && AcademyStore.state().roster.dormOf(p.getUUID()).orElseThrow() == first, "un joueur ne change pas d'équipe");
        check(run(s, true, "team slifer " + me), "changer d'équipe");

        check(!run(s, false, "dortoir"), "arrivée non définie");
        double x = p.getX();
        for (Dorm d : Dorm.values()) check(run(s, true, "dortoir set " + d.command()), "dortoir set");
        p.teleportTo(x + 5, p.getY(), p.getZ());
        check(run(s, false, "dortoir") && Math.abs(p.getX() - x) < 0.01, "retour au dortoir");
        check(!run(s, false, "dortoir"), "délai entre deux téléportations");

        long wallet = profile.wallet();
        check(run(s, true, "argent donner joueur " + me + " 250") && profile.wallet() == wallet + 250, "argent donné");
        check(run(s, true, "argent retirer dortoir rouge 9999999") && profile.wallet() == 0, "retrait arrêté à 0");
        var card = YgoApi.get().cards().all().getFirst();
        int owned = profile.count(card.id());
        check(run(s, true, "carte donner joueur " + me + " 2 " + card.id()) && profile.count(card.id()) == owned + 2, "carte par numéro");
        check(run(s, true, "carte donner joueur " + me + " 1 " + card.name()) && profile.count(card.id()) == owned + 3, "carte par nom");
        check(!run(s, true, "carte donner joueur " + me + " 1 zzzz"), "carte inconnue refusée");
        AcademyStore.state().roster.remember(ABSENT, "Chumley");
        AcademyStore.state().roster.assign(ABSENT, Dorm.RED);
        check(run(s, true, "argent donner dortoir rouge 40") && profile.wallet() == 40, "don au dortoir");
        check(run(s, true, "carte donner joueur Chumley 1 " + card.id()), "don à un absent");
        check(AcademyStore.state().gifts.size() == 2, "seuls les dons de l'absent attendent");

        check(run(s, true, "points donner joueur " + me + " 120"), "points");
        check(run(s, true, "points retirer dortoir rouge 20"), "points du dortoir");
        check(run(s, true, "points fixer dortoir bleu 75 semaine"), "points fixés");
        check(AcademyStore.state().points.total(Period.TOTAL, Dorm.RED) == 100 && AcademyStore.state().points.total(Period.WEEK, Dorm.BLUE) == 75, "totaux");
        check(run(s, true, "hologramme creer total") && run(s, true, "hologramme creer jour") && run(s, true, "hologramme creer semaine"), "hologrammes");
        check(run(s, true, "hologramme supprimer 2") && !run(s, true, "hologramme supprimer 2"), "suppression");
        check(run(s, true, "booster donner joueur Chumley 1 LOB") && !run(s, true, "booster donner joueur Chumley 1 zzz"), "booster");
        for (String c : new String[]{"booster donner joueur " + me + " 1 LOB", "carte donner joueur " + me + " 1 " + card.id(), "tournoi creer {}", "tournoi lancer"})
            check(!run(s, false, c), "réservé aux admins : " + c);
        for (String[] c : new String[][]{{"team ", "obelisque"}, {"team slifer ", me}, {"team retirer Ch", "Chumley"}, {"argent donner joueur ", "Chumley"}, {"argent donner joueur Chumley ", "500"},
                {"points fixer dortoir rouge ", "100"}, {"carte donner dortoir ", "bleu"}, {"carte donner joueur Chumley 1 dragon t", "Dragon Treasure"},
                {"booster donner joueur Chumley 1 legend", "ygocraft:lob_classic"}, {"hologramme supprimer ", "1"}, {"tournoi ", "rassembler"}}) {
            var dispatcher = s.getCommands().getDispatcher();
            var source = p.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER);
            var texts = dispatcher.getCompletionSuggestions(dispatcher.parse("academie " + c[0], source)).join().getList().stream().map(suggestion -> suggestion.getText()).toList();
            check(texts.contains(c[1]), "auto-complétion de « " + c[0] + " » : " + texts);
        }
        long before = profile.wallet(), red = AcademyStore.state().points.total(Period.TOTAL, Dorm.RED);
        check(run(s, true, "argent donner tous 7") && profile.wallet() == before + 7, "argent à tout le monde");
        check(run(s, true, "points donner tous 3") && AcademyStore.state().points.total(Period.TOTAL, Dorm.RED) > red, "points à tout le monde");
        check(run(s, true, "points retirer tous 3") && AcademyStore.state().points.total(Period.TOTAL, Dorm.RED) == red, "points repris");
        check(run(s, true, "argent retirer tous 7") && run(s, true, "carte donner tous 1 " + card.id()), "dons à tout le monde");
        for (String c : new String[]{"hologramme lister", "team liste", "team liste slifer", "recharger", "points reinitialiser jour"}) check(run(s, true, c), c);
    }

    /** Assez de monde pour juger la mise en page. */
    private static void sample(MinecraftServer s) {
        String[] names = {"Jaden", "Syrus", "Hassleberry", "Blair", "Bastion", "Dimitri", "Zane", "Alexis", "Aster", "Chazz", "Atticus", "Jasmine", "Mindy",
                "UnPseudoTresLong", "Belowski", "Marcel", "Harrington", "Taiyou", "Gerard", "Torrey", "Beauregard", "Damon", "Missy", "Fonda", "Reginald"};
        var state = AcademyStore.state();
        for (int i = 0; i < names.length; i++) {
            UUID id = new UUID(8, i);
            Dorm d = Dorm.values()[i % 3];
            state.roster.remember(id, names[i]);
            state.roster.assign(id, d);
            state.points.add(d, id, 1500 - 57L * i);
        }
        state.points.add(Dorm.BLUE, com.ygoacademy.logic.Points.DORM_ITSELF, 12500);
        AcademyStore.changed();
        s.getPlayerList().op(new net.minecraft.server.players.NameAndId(player(s).getGameProfile()));
    }

    private static void screens(ClientGameTestContext ctx, TestSingleplayerContext world) {
        for (int[] size : new int[][]{{1280, 720}, {960, 720}}) {                       // 16:9, puis l'écran le plus étroit
            ctx.getInput().resizeWindow(size[0], size[1]);
            ctx.waitTicks(5);
            world.getServer().runOnServer(s -> check(run(s, false, "classement"), "classement"));
            ctx.waitForScreen(AcademyScreen.class);
            ctx.waitTicks(5);
            for (AcademyScreen.Tab tab : AcademyScreen.Tab.values()) {
                ctx.runOnClient(mc -> ((AcademyScreen) mc.gui.screen()).show(tab));
                ctx.waitTicks(3);
                ctx.runOnClient(mc -> layout((AcademyScreen) mc.gui.screen()));
                ctx.takeScreenshot("ecran_" + size[0] + "_" + tab.name().toLowerCase());
            }
            // onglet Donner : Jaden, puis une carte, comme avec la souris
            ctx.runOnClient(mc -> ((AcademyScreen) mc.gui.screen()).show(AcademyScreen.Tab.GIVE));
            press(ctx, "Cartes");
            ctx.runOnClient(mc -> type(mc.gui.screen(), "Nom ou numéros de cartes…", "dragon"));
            ctx.waitTicks(10);
            ctx.runOnClient(mc -> type(mc.gui.screen(), "Joueur…", "jad"));
            press(ctx, "Jaden");
            ctx.runOnClient(mc -> layout((AcademyScreen) mc.gui.screen()));
            ctx.takeScreenshot("ecran_" + size[0] + "_cartes");
            press(ctx, "Boosters");
            ctx.waitTicks(10);
            ctx.runOnClient(mc -> layout(mc.gui.screen()));
            ctx.takeScreenshot("ecran_" + size[0] + "_boosters");
            press(ctx, "Argent");
            press(ctx, "Donner", 1);
            ctx.waitTicks(10);
            ctx.takeScreenshot("ecran_" + size[0] + "_argent");
            ctx.runOnClient(mc -> mc.gui.setScreen(null));
        }
        world.getServer().runOnServer(s -> check(AcademyStore.state().gifts.stream().filter(g -> g.player().equals(new UUID(8, 0))).count() == 2,
                "les boutons de l'écran envoient bien l'argent"));
        ctx.getInput().resizeWindow(1280, 720);
    }

    static void press(ClientGameTestContext ctx, String label) { press(ctx, label, 0); }

    /** Appuie sur le n-ième bouton portant ce texte (0 = premier). */
    static void press(ClientGameTestContext ctx, String label, int nth) {
        ctx.runOnClient(mc -> {
            var found = mc.gui.screen().children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.AbstractButton b
                    && b.getMessage().getString().equals(label)).map(c -> (net.minecraft.client.gui.components.AbstractButton) c).toList();
            check(found.size() > nth && found.get(nth).active, "bouton utilisable : " + label);
            found.get(nth).onPress(null);
        });
        ctx.waitTicks(3);
    }

    static void type(net.minecraft.client.gui.screens.Screen screen, String box, String text) {
        screen.children().stream().filter(c -> c instanceof EditBox e && e.getMessage().getString().equals(box)).map(c -> (EditBox) c)
                .findFirst().orElseThrow(() -> new AssertionError("champ : " + box)).setValue(text);
    }

    /** Aucun bouton ou champ ne sort de l'écran ni n'en chevauche un autre. */
    static void layout(net.minecraft.client.gui.screens.Screen screen) {
        var all = screen.children().stream().map(c -> (AbstractWidget) c).toList();
        for (int i = 0; i < all.size(); i++) {
            AbstractWidget a = all.get(i);
            check(a.getX() >= 0 && a.getY() >= 0 && a.getRight() <= screen.width && a.getBottom() <= screen.height, "hors de l'écran : " + a.getMessage().getString());
            for (AbstractWidget b : all.subList(i + 1, all.size()))
                check(a.getX() >= b.getRight() || b.getX() >= a.getRight() || a.getY() >= b.getBottom() || b.getY() >= a.getBottom(),
                        a.getMessage().getString() + " chevauche " + b.getMessage().getString());
        }
    }

    /** Hologramme et noms colorés, vus dans le monde. */
    private static void worldShots(ClientGameTestContext ctx, TestSingleplayerContext world) {
        world.getServer().runOnServer(s -> {
            ServerPlayer p = player(s);
            var level = p.level();
            run(s, true, "hologramme supprimer 3");
            // un seul vrai joueur ici : des porte-armures nommés, mis dans les équipes, montrent le même rendu du nom
            int i = 0;
            for (Dorm d : Dorm.values()) {
                var stand = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
                stand.setPos(p.getX() - 3 + 3 * i++, p.getY(), p.getZ() + 3);
                stand.setCustomName(Component.literal(new String[]{"Jaden", "Bastion", "Zane"}[d.ordinal()]));
                stand.setCustomNameVisible(true);
                level.addFreshEntity(stand);
                s.getScoreboard().addPlayerToTeam(stand.getScoreboardName(), s.getScoreboard().getPlayerTeam("ygoacademy_" + d.command()));
            }
            p.teleportTo(level, p.getX(), p.getY(), p.getZ() - 2, java.util.Set.of(), 0, -5, true);
            p.sendSystemMessage(Component.translatable("chat.type.text", p.getDisplayName(), "Bonjour !"));
        });
        ctx.waitTicks(30);
        ctx.takeScreenshot("monde_noms");
        world.getServer().runOnServer(s -> {
            ServerPlayer p = player(s);
            for (var e : java.util.List.copyOf(java.util.stream.StreamSupport.stream(p.level().getAllEntities().spliterator(), false).toList()))
                if (e instanceof net.minecraft.world.entity.decoration.ArmorStand) e.discard();
            p.teleportTo(p.level(), p.getX(), p.getY(), p.getZ() - 5, java.util.Set.of(), 0, -18, true);
            run(s, true, "hologramme creer semaine");
            run(s, true, "hologramme deplacer 1");
            p.teleportTo(p.level(), p.getX(), p.getY(), p.getZ() - 7, java.util.Set.of(), 0, -18, true);
            run(s, true, "hologramme supprimer 2");
            run(s, true, "hologramme creer jour");
        });
        ctx.waitTicks(30);
        ctx.takeScreenshot("monde_hologramme");
    }
}
