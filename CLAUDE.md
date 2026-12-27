# YGO Academy — règles pour l'IA

Add-on Fabric **séparé** du mod YGOCraft (`stephanethorr/Yu-Gi-Oh-minecraft-mod`).
Au début de chaque conversation, dans l'ordre : règle 1, puis `docs/REPRISE.md` (où en est le travail).

## Règles du propriétaire (non négociables)

1. **PONYTAIL, la règle la plus importante** : active le skill `ponytail` (`.claude/skills/ponytail`) au début de chaque
   conversation et garde-le actif tout du long. La plus petite solution qui fait TOUT ce qui est demandé.
2. **Ne modifie JAMAIS YGOCraft** et ne recopie pas son code. N'utilise que `com.ygocraft.mod.api` et les types qu'elle renvoie.
   S'il manque un point d'accroche : pas de bricolage, écris la demande dans `docs/BESOINS_YGOCRAFT.md` avec un prompt prêt à
   donner à l'autre IA, sans rien changer au cœur du jeu, et préviens le propriétaire. Il est d'accord pour que tu l'envoies toi-même à la session
   « YGOCraft : API pour YGO Academy ».
3. Mêmes versions que YGOCraft : Minecraft, Fabric, Java (`gradle.properties`).
4. **Le serveur est seul juge** : les écrans envoient des commandes `/academie`, jamais des résultats. Aucune carte cachée ne part
   vers un client.
5. Tous les textes affichés sont dans `fr_fr.json` ET `en_us.json`.
6. Commandes : toujours `/academie …`, sans accent ; celles d'admin sont réservées aux opérateurs
   (tous les dons, équipes, hologrammes, création et gestion des tournois).
7. **Argent** (Points de Duel de YGOCraft, par joueur) et **points de dortoir** (score de l'add-on) : ne jamais les mélanger.
8. Tout est sauvegardé et survit à un redémarrage. Pas d'écriture disque sur le thread serveur.
9. Logique en Java pur dans `com.ygoacademy.logic` (aucun import Minecraft / Fabric), avec un test par règle.
10. De **belles interfaces** : écrans et hologrammes vérifiés avec des captures que tu regardes toi-même.
11. Tournois : jamais de deck de prêt aléatoire ; récompenses au choix (argent, points de dortoir, cartes, boosters), par joueur
    ou par équipe, prévues à la création. Cartes : par nom ou plusieurs numéros à la fois. Boosters : choisis dans une liste,
    jamais tapés à la main. Banlist au choix : serveur, personnalisée, ou les deux. Retour du lieu du tournoi proposé, jamais forcé.
12. Pas de sous-agents. Propose tes idées en plus, mais ne les code pas sans accord.
13. **Livrable = le .jar** : après CHAQUE modification, dans cette conversation ou une autre, une fois la CI de `main` verte,
    termine ta réponse par le lien direct
    https://github.com/stephanethorr/ygoAcademy-/releases/download/dernier-build/ygoacademy.jar
14. **Conversation longue** : préviens le propriétaire, mets `docs/REPRISE.md` à jour et donne-lui le message à coller dans la
    nouvelle conversation.
15. **Équipes** : aucune au départ. `/academie team repartir` les crée au hasard et équilibrées ; ensuite les nouveaux venus sont placés
    tout seuls. Un joueur ne change jamais d'équipe lui-même : seul un admin le fait, par `/academie team <slifer|ra|obelisque> <joueur>`.
16. **Auto-complétion** (Tab) sur chaque argument de chaque commande.
17. Toute nouvelle règle donnée par le propriétaire s'ajoute à cette liste.
18. Points de dortoir automatiques : **seulement** les duels de tournoi (jamais les duels libres, pour éviter l'arrangement
    entre amis).
19. Regarder un duel de tournoi ne téléporte jamais le spectateur.
20. Un joueur ne voit jamais les decks des autres (« Mes decks » : le serveur n'envoie que ceux du demandeur).

## Commandes

- `gradle test` : logique, quelques secondes.
- `xvfb-run -a gradle runClientGameTest` : vrai client ; captures dans `build/run/clientGameTest/screenshots`.
- YGOCraft est téléchargé dans `libs/ygocraft.jar` ; supprime ce fichier pour prendre sa dernière version.

## Où est quoi

- `logic/` : `Roster` (équipes), `Points` (périodes, classements), `Gift`, `Rules` / `Tournament` / `Reward` / `Schedule` (tournois), `Champion` / `Season` (palmarès, saisons), `AcademyState` (tout ce qui est sauvegardé).
- `AcademyStore` (sauvegarde), `Teams` (couleurs et noms), `Dorms`, `Gifts`, `Holograms`, `Tournaments`, `Party` (rappels, victoire), `Arena` (lieu du tournoi), `AcademyCommands`, `TournamentCommands`, `AcademyNet`.
- `src/client` : `AcademyScreen`, `TournamentView` (onglet), `TournamentEditor` (création), `DeckScreen` (« Mes decks ») ; `BaseScreen` et `Ui` = style commun
  (celui de YGOCraft, `com.ygocraft.mod.client.api.Theme`), à réutiliser pour tout nouvel écran.
