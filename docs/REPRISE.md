# Reprise du travail

À tenir à jour à la fin de chaque session. Garde seulement ce qui est utile pour continuer.

## Message à coller dans une nouvelle conversation

> Tu travailles sur `stephanethorr/ygoAcademy-`, add-on de `stephanethorr/Yu-Gi-Oh-minecraft-mod` (à lire seulement, jamais à
> modifier). Lis `CLAUDE.md`, active le skill ponytail, puis lis `docs/REPRISE.md` et continue à la première étape non faite.

## Où on en est

- [x] Équipes, dortoirs, argent et cartes, points, classements, hologrammes, écran `/academie`.
- [ ] **Quand YGOCraft aura livré `docs/BESOINS_YGOCRAFT.md`** (`YgoApi.API_VERSION` = 2) :
  - boosters dans l'onglet Donner et `/academie booster` (B3) ;
  - `Gifts` passe à `grantOnce` (B4) ; `Dorms` passe à `isDueling` (B2). Chercher `shortcut:` dans le code.
- [ ] **Tournois**, cahier des charges ci-dessous.

## Tournois : ce que veut le propriétaire

- N'importe qui affronte n'importe qui, même dortoir ou non. L'admin crée le tournoi dans un écran ; inscription par écran ou commande.
- Élimination directe avec n'importe quel nombre de joueurs : exemptions tirées au sort, jamais deux places vides face à face.
- Écran de l'arbre visible par tous ; duels lancés par le mod, résultats enregistrés tout seuls.
- Abandon, déconnexion (délai puis forfait), match nul, annulation et correction par un admin, reprise après un redémarrage.
- Règles combinables : interdire Fusion, Rituel, Synchro, Xyz, Lien, Pendule ; monstres à effet ou normaux ; ATK/DEF min et max ;
  Niveau ; Attributs ; Types ; Magies, Pièges et sous-types ; cartes précises (avec recherche) ; taille du deck ; LP de départ ;
  match en 1 ou 3 manches. Jeux de règles enregistrables.
- Récompenses au choix : argent, points de dortoir, cartes, boosters ; pour le joueur ou pour toute son équipe.
- Deck vérifié à l'inscription ET avant chaque duel, avec la liste des cartes en cause. Jamais de deck aléatoire.

Décisions retenues :
- match nul rejoué, tirage au sort après 2 nuls de suite ;
- 3 manches sans Side Deck, le perdant commence la manche suivante ;
- taille du deck : seulement plus stricte que le serveur ;
- l'argent normal des duels reste donné en plus ;
- un seul tournoi à la fois ;
- absent : 5 minutes (réglable) puis forfait ;
- duel coupé par un redémarrage : rejoué, les manches finies sont gardées.

Points donnés à un dortoir : une seule fois, sur la ligne « Dortoir », pas à chaque membre.
