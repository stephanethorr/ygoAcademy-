# Reprise du travail

À tenir à jour à la fin de chaque session. Garde seulement ce qui est utile pour continuer.

## Message à coller dans une nouvelle conversation

> Tu travailles sur `stephanethorr/ygoAcademy-`, add-on de `stephanethorr/Yu-Gi-Oh-minecraft-mod` (à lire seulement, jamais à
> modifier). Lis `CLAUDE.md`, active le skill ponytail, puis lis `docs/REPRISE.md` et continue à la première étape non faite.

## Où on en est

Tout marche : équipes, dortoirs, dons, points, classements, hologrammes, tournois (création, inscriptions, arbre, récompenses).

Les duels de tournoi, boosters et dons passent par l'API v2 de YGOCraft (`YgoApi`, dont `startTagDuel`), publiée. Rien d'autre n'est prévu.

« Mes decks » (onglet Tournoi, page Règles) : chaque joueur voit ses decks acceptés ou refusés pour le tournoi en cours, avec les
raisons et les cartes (complètes, fiche au survol comme la création de deck, Maj + molette pour le texte), et un bouton « Jouer
avec » (`/academie tournoi deck`). Tout vient de `YgoClientApi` et `YgoApi`.

## Tournois : décisions retenues

- Deck non conforme au moment du duel : le duel attend, sans forfait automatique (un admin peut le déclarer).
- Match nul rejoué, tirage au sort après 2 nuls de suite. 3 manches sans Side Deck.
- Taille du deck : seulement plus stricte que le serveur. L'argent normal des duels reste donné en plus.
- Un seul tournoi à la fois. Absent : 5 minutes (réglable) puis forfait, seulement si l'adversaire est connecté.
- Duel coupé par un redémarrage : rejoué, les manches finies sont gardées.
- Récompenses : 1er, 2e ou tous ; au joueur ou à son dortoir (points : une fois au dortoir ; le reste : à chaque membre).
- Une fois le tournoi fini, les récompenses sont parties : plus de correction.

Points donnés à un dortoir : une seule fois, sur la ligne « Dortoir », pas à chaque membre.

2 contre 2 et tournois programmés (une fois / jour / semaine) : faits. Le propriétaire aime les « règles enregistrées » : à garder.

Palmarès, rappels (10 et 1 min), titre et feux d'artifice, points par duel de tournoi gagné, saisons mensuelles (désactivées au
départ) et prochains tournois visibles des joueurs : faits. Le titre et les feux d'artifice n'ont pas encore été vus en vrai.
