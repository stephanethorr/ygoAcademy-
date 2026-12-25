# Reprise du travail

À tenir à jour à la fin de chaque session. Garde seulement ce qui est utile pour continuer.

## Message à coller dans une nouvelle conversation

> Tu travailles sur `stephanethorr/ygoAcademy-`, add-on de `stephanethorr/Yu-Gi-Oh-minecraft-mod` (à lire seulement, jamais à
> modifier). Lis `CLAUDE.md`, active le skill ponytail, puis lis `docs/REPRISE.md` et continue à la première étape non faite.

## Où on en est

Tout marche : équipes, dortoirs, dons, points, classements, hologrammes, tournois (création, inscriptions, arbre, récompenses).

Les duels de tournoi, boosters et dons passent par l'API v2 de YGOCraft (`YgoApi`, dont `startTagDuel`), publiée. Rien d'autre n'est prévu.

« Mes decks » (onglet Tournoi, page Règles) : page à part (`DeckScreen`) avec les decks acceptés ou refusés, les raisons, les
cartes, la fiche de la carte survolée dans une colonne du cadre, et « Jouer avec » (`/academie tournoi deck`). La même fiche
s'affiche au survol dans les listes de cartes (prix, banlist, dons).

Prix : 1er, 2e, 3e, 4e (petite finale, jouée seulement si un prix de 3e ou 4e est prévu), 5e-8e, 9e-16e, 17e-32e, tous.
Onglet Donner : « Tout le monde » (`… tous …`).

En attente de réponse du propriétaire : les hologrammes montrent déjà les 5 meilleurs joueurs de chaque dortoir ; veut-il en
plus un classement des joueurs tous dortoirs mélangés ?

## Tournois : décisions retenues

- Deck non conforme au moment du duel : le duel attend, sans forfait automatique (un admin peut le déclarer).
- Match nul rejoué, tirage au sort après 2 nuls de suite. 3 manches sans Side Deck.
- Taille du deck : seulement plus stricte que le serveur. L'argent normal des duels reste donné en plus.
- Un seul tournoi à la fois. Absent : 5 minutes (réglable) puis forfait, seulement si l'adversaire est connecté.
- Duel coupé par un redémarrage : rejoué, les manches finies sont gardées.
- Récompenses : par place (voir plus haut) ; au joueur ou à son dortoir (points : une fois au dortoir ; le reste : à chaque membre).
- Une fois le tournoi fini, les récompenses sont parties : plus de correction.

Points donnés à un dortoir : une seule fois, sur la ligne « Dortoir », pas à chaque membre.

2 contre 2 et tournois programmés (une fois / jour / semaine) : faits. Le propriétaire aime les « règles enregistrées » : à garder.

Palmarès, rappels (10 et 1 min), titre et feux d'artifice, points par duel de tournoi gagné, saisons mensuelles (désactivées au
départ) et prochains tournois visibles des joueurs : faits. Le titre et les feux d'artifice n'ont pas encore été vus en vrai.
