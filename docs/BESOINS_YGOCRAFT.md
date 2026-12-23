# Ce que YGO Academy demande à YGOCraft

YGO Academy est un add-on séparé : il n'utilise que `com.ygocraft.mod.api`. Rien ici ne change le jeu actuel :
ce sont des **ajouts** à l'API. Le texte ci-dessous est à donner tel quel à l'agent de YGOCraft.

| N° | Besoin | Sert à | Priorité |
|---|---|---|---|
| B1 | Lancer / annuler un duel organisé | Tournois | Indispensable |
| B2 | Savoir si un joueur est en duel | Téléportation au dortoir, tournois | Haute |
| B3 | Donner un booster scellé | Dons et récompenses | Haute |
| B4 | Dons à numéro unique | Jamais deux fois le même don | Haute |
| B5 | Vérifier un deck | Inscription aux tournois | Haute |
| B6 | Image d'une carte côté client | Beaux écrans | Confort |
| B7 | Duel organisé sans la banlist du serveur | Banlist personnalisée d'un tournoi | Haute |

---

## Prompt pour l'agent de YGOCraft

Tu travailles sur le dépôt `stephanethorr/Yu-Gi-Oh-minecraft-mod` (YGOCraft). Lis `CLAUDE.md` et `docs/ARCHITECTURE.md`.
Un add-on séparé, YGO Academy (`stephanethorr/ygoAcademy-`), a besoin de quelques ajouts dans l'API `com.ygocraft.mod.api`.

Contraintes :
- **Ne change aucun comportement actuel** : ni règles de duel, ni moteur, ni scripts de cartes, ni économie, ni écrans, ni
  commandes. Uniquement des ajouts ; les duels lancés par la Table, le Duel Disk et `/ygo duel` restent identiques.
- Ne change pas le format réseau (`protocol_version` reste le même) et garde lisibles les profils déjà enregistrés.
- Garde les méthodes et événements existants de `YgoApi` / `YgoEvents`. Passe `YgoApi.API_VERSION` de 1 à 2 (l'add-on s'en sert
  pour savoir que ces ajouts sont là).
- Tout s'appelle sur le thread serveur ; le serveur reste seul juge ; aucune carte cachée dans l'API.
- Les noms ci-dessous sont à respecter exactement : l'add-on sera compilé avec.

### B1. Duel organisé (indispensable)

Dans `YgoApi` :

```java
DuelStart startDuel(DuelRequest request);
/** Arrête le duel sans vainqueur ni récompense. false si ce duel n'existe pas ou est fini. */
boolean cancelDuel(String duelId, String reason);

/** startingLp 0 = valeur de server.json ; firstPlayer 0, 1, ou -1 = tirage au sort ; tag = texte libre de l'add-on. */
record DuelRequest(UUID player0, UUID player1, Deck deck0, Deck deck1, int startingLp, int firstPlayer,
                   boolean normalRewards, String tag) {}
/** Réussi : duelId non null. Refusé : errorKey = clé de traduction, problems0 / problems1 = problèmes des decks. */
record DuelStart(String duelId, String errorKey, List<DeckProblem> problems0, List<DeckProblem> problems1) {}
```

- `startDuel` revérifie les deux decks fournis (possession, banlist, déblocages, tailles). **Jamais de deck de prêt aléatoire**, même
  si `duel.allow_loaner_decks` est vrai : deck absent ou invalide = refus.
- Refuse si un joueur est hors ligne, si son profil n'est pas chargé, ou s'il est déjà en duel ou spectateur.
- Aucune contrainte de distance entre les deux joueurs.
- `normalRewards = false` : ni argent de fin de duel, ni progression du Millénium.
- La déconnexion garde le délai de grâce actuel, puis le forfait.
- `DUEL_STARTED` et `DUEL_ENDED` partent comme pour les autres duels, avec le même `duelId` que celui renvoyé.
- `cancelDuel` ferme l'écran des joueurs et des spectateurs, puis envoie `DUEL_ENDED` avec `winner = null` et
  `reason = "cancelled"`. Un vrai match nul garde ses raisons actuelles (`both_lp_zero`, `special_win_both`).

### B2. Joueur en duel

```java
/** true si le joueur joue (1v1, 2v2 avec les 4 joueurs, contre un bot) ; un spectateur n'est pas en duel. */
boolean isDueling(UUID player);
/** Identifiant du duel qu'il joue. */
Optional<String> duelOf(UUID player);
```

Un duelliste déconnecté pendant son délai de grâce est encore en duel.

### B3. Booster scellé

```java
/** Boosters que l'on peut donner maintenant (extension débloquée, non désactivé), Booster aléatoire compris. */
List<BoosterDefinition> giveableBoosters();
/** Met count boosters scellés dans l'inventaire (au sol à ses pieds si plein). false si hors ligne ou booster indisponible. */
boolean giveSealedBooster(ServerPlayer player, String boosterId, int count);
```

### B4. Dons à numéro unique

```java
enum GrantResult { APPLIED, ALREADY_APPLIED, NOT_READY, REFUSED }
/** Applique tout le don, ou rien. currency peut être négatif : le solde s'arrête alors à 0. */
GrantResult grantOnce(UUID player, String grantId, long currency, Map<Long, Integer> cards,
                      Map<String, Integer> boosters, String source);
```

- Le `grantId` est enregistré **dans le profil du joueur, dans la même sauvegarde que le don**. Le même `grantId` une deuxième fois
  renvoie `ALREADY_APPLIED` et ne donne rien, même après un crash ou un redémarrage.
- Les boosters de ce don s'ajoutent au profil comme « boosters à recevoir » dans cette même sauvegarde, puis sont remis en objets
  scellés au joueur ; ils ne doivent être ni perdus ni donnés deux fois si le serveur s'arrête entre les deux.
- `NOT_READY` : joueur hors ligne ou profil pas encore chargé. `REFUSED` : carte ou booster inconnu, rien n'est modifié.
- Crédit au-dessus du plafond `max_balance` : ajoute jusqu'au plafond et renvoie `APPLIED`.
- Garde les numéros au moins 90 jours.

Ajoute aussi l'événement `YgoEvents.PROFILE_READY` (`void onReady(ServerPlayer player)`), envoyé à chaque connexion quand le
profil est chargé.

### B5. Vérifier un deck

```java
/** Problèmes de ce deck pour ce joueur connecté, avec les règles normales du serveur. Liste vide = valide. */
List<DeckProblem> validateDeck(UUID player, Deck deck);
/** Deck actif du joueur connecté ; vide s'il n'en a pas (jamais de deck de prêt). */
Optional<Deck> activeDeck(UUID player);
```

### B6. Image d'une carte (client, confort)

Nouvelle classe publique `com.ygocraft.mod.client.api.YgoClientApi`, dans `src/client` :

```java
/** Dessine l'illustration en cache, ou le cadre de secours pendant le chargement. Aucun accès réseau sur le thread de rendu. */
static void drawCard(GuiGraphicsExtractor g, long cardId, int x, int y, int width, int height);
/** Nom de la carte dans la langue du joueur. */
static String cardName(long cardId);
```

Si la classe de dessin de Minecraft 26.3 porte un autre nom dans le projet, utilise celle des écrans actuels et dis-le-moi.

### B7. Ignorer la banlist du serveur pour un duel organisé

```java
/** Comme startDuel(request) ; true : banlist du serveur et ban_rules ignorées pour ce duel, tout le reste est revérifié. */
DuelStart startDuel(DuelRequest request, boolean ignoreBanlist);
List<DeckProblem> validateDeck(UUID player, Deck deck, boolean ignoreBanlist);
```

Les versions sans ce paramètre restent, et valent `false`. Le contrôle des cartes interdites pendant le duel suit le même choix.

### Vérifications

- Tests JUnit pour ce qui est en Java pur : `grantOnce` appelé deux fois, relecture d'un ancien profil, relecture après don.
- Test dans le vrai client ou serveur : un duel lancé par `startDuel` avec des LP choisis, son annulation, un joueur sans deck refusé.
- Tous les tests actuels restent verts, sans être modifiés.
- Décris ces ajouts dans `docs/ARCHITECTURE.md` §6 (court).
- À la fin, pousse sur `main`, attends la CI verte et donne-moi : le lien du `.jar`, le commit, et toute signature qui a dû
  changer par rapport à ce texte.
