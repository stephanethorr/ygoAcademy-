package com.ygoacademy;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Entrée commune (client et serveur dédié) : ne jamais citer de classe client ici. */
public final class AcademyMod implements ModInitializer {
    public static final String MOD_ID = "ygoacademy";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        AcademyStore.init();          // en premier : les autres lisent l'état chargé au démarrage du serveur
        Teams.init();
        Dorms.init();
        Gifts.init();
        Holograms.init();
        Tournaments.init();
        AcademyNet.init();
        AcademyCommands.init();
    }
}
