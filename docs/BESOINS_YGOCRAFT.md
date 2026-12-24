# Ce que YGO Academy demande à YGOCraft

En attente (envoyé à une nouvelle session dédiée, à la demande du propriétaire), pour « Mes decks » :

- **B10, carte complète (client)** : `YgoClientApi.drawCard` ne dessine que l'illustration recadrée. Il faut la carte entière
  (cadre, nom, texte), comme dans le classeur, sans changer `drawCard`. Voulu :
  `static void drawFullCard(GuiGraphicsExtractor g, long cardId, int x, int y, int width, int height)`,
  avec un cadre de secours pendant le chargement, lisible en vignette comme en grand (survol).
  Au survol : la même fiche que dans la collection et la création de deck (nom, ATK/DEF, effet, image, tout), appelable
  depuis l'écran de l'add-on.
- **B11, choisir le deck actif (serveur, `YgoApi`)** : `String setActiveDeck(UUID player, String deckId)` : `null` si fait, sinon
  clé de traduction (joueur hors ligne, deck inconnu, changement interdit à ce moment, par ex. en duel). Verrou, sauvegarde et
  mise à jour du client par YGOCraft.

Déjà livré : B1 à B9 (API v2).

Nouveau besoin : l'écrire ici (à quoi il sert, signature voulue, vérifications), puis l'envoyer à l'agent de YGOCraft.
