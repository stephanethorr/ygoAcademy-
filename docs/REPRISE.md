# Reprise du travail

À tenir à jour à la fin de chaque session. Garde seulement ce qui est utile pour continuer.

## Message à coller dans une nouvelle conversation

> Tu travailles sur `stephanethorr/ygoAcademy-`, add-on de `stephanethorr/Yu-Gi-Oh-minecraft-mod` (à lire seulement, jamais à
> modifier). Lis `CLAUDE.md`, active le skill ponytail, puis lis `docs/REPRISE.md` et continue à la première étape non faite.

## Où on en est

Tout marche : équipes, dortoirs, dons, points, classements, hologrammes, tournois (création, inscriptions, arbre, récompenses).

B1 à B7 sont prêts dans la branche `agent/api-academy` de YGOCraft (commit 2ba5025, CI verte d'après sa session), à fusionner sur
`main` par le propriétaire. Une fois `API_VERSION = 2` sur `main` et dans sa release `dernier-build` : supprimer `libs/ygocraft.jar`.
À savoir : `DuelRequest`, `DuelStart` et `GrantResult` sont imbriqués dans `YgoApi` ; `validateDeck` lève `IllegalStateException` si le
joueur est hors ligne ; `grantOnce` refuse plus de 10 000 boosters et garde dus ceux qui ne tiennent pas dans l'inventaire.

Reste à faire **quand YGOCraft aura livré `docs/BESOINS_YGOCRAFT.md`** (`YgoApi.API_VERSION` = 2). Chercher `shortcut:` dans le code :
- [ ] Duels de tournoi lancés tout seuls avec `startDuel` (B1) : LP de départ, le perdant de la manche commence la suivante, jamais de
      deck de prêt, `validateDeck` (B5). Retirer alors « (à venir) » de `ui.lp` et « (pas encore appliqué) » de `ui.lp_line`.
- [ ] Banlist « Personnalisée » vraiment à la place de celle du serveur (B7, `ignoreBanlist`). Retirer alors `ui.custom_pending`.
- [ ] Boosters remis (B3) : la file de dons les garde déjà. `Gift.ref` = code de l'extension ; retrouver le booster par ses `sets()`.
- [ ] `Gifts` passe à `grantOnce` (B4) ; `Dorms` passe à `isDueling` (B2).

## Tournois : décisions retenues

- Match nul rejoué, tirage au sort après 2 nuls de suite. 3 manches sans Side Deck.
- Taille du deck : seulement plus stricte que le serveur. L'argent normal des duels reste donné en plus.
- Un seul tournoi à la fois. Absent : 5 minutes (réglable) puis forfait, seulement si l'adversaire est connecté.
- Duel coupé par un redémarrage : rejoué, les manches finies sont gardées.
- Récompenses : 1er, 2e ou tous ; au joueur ou à son dortoir (points : une fois au dortoir ; le reste : à chaque membre).
- Une fois le tournoi fini, les récompenses sont parties : plus de correction.

Points donnés à un dortoir : une seule fois, sur la ligne « Dortoir », pas à chaque membre.
