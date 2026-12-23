# Ce que YGO Academy demande à YGOCraft

## B8 (codée dans `agent/api-tag`, pas encore publiée) : duel 2 contre 2 organisé

Pour les tournois en 2v2. `DuelManager.startTag` existe mais n'est pas dans l'API, et il prend le deck actif (ou de prêt),
les LP et la banlist du serveur.

Prompt à donner à l'IA de YGOCraft :

> Ajoute à `com.ygocraft.mod.api.YgoApi`, sans rien changer au jeu existant (ajouts compatibles, `API_VERSION` 3 ou
> nouvelles méthodes) :
>
> `record TagDuelRequest(List<UUID> team0, List<UUID> team1, List<Deck> decks0, List<Deck> decks1, int startingLp,
> int firstTeam, boolean normalRewards, String tag)` : 2 joueurs par équipe dans l'ordre de jeu, `decks0.get(i)` est le
> deck de `team0.get(i)`.
>
> `record TagDuelStart(String duelId, String errorKey, Map<UUID, List<DeckProblem>> problems)`
>
> `TagDuelStart startTagDuel(TagDuelRequest request, boolean ignoreBanlist)`
>
> Mêmes règles que `startDuel` : 4 joueurs distincts, connectés, libres (un duel fini non libéré ne compte pas) ; decks
> revérifiés, jamais de deck de prêt ; `startingLp` 0 = valeur du serveur (LP par équipe) ; `firstTeam` 0, 1 ou -1 ; aucune
> distance imposée. `cancelDuel`, `isDueling` et `duelOf` doivent marcher pour les 4. Dis clairement ce que contient le
> `winner` de `DUEL_ENDED` pour un duel 2v2 (attendu : le premier joueur de l'équipe gagnante, null si nul ou annulé).
