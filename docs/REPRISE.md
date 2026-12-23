# Reprise du travail

À tenir à jour à la fin de chaque session. Garde seulement ce qui est utile pour continuer.

## Message à coller dans une nouvelle conversation

> Tu travailles sur `stephanethorr/ygoAcademy-`, add-on de `stephanethorr/Yu-Gi-Oh-minecraft-mod` (à lire seulement, jamais à
> modifier). Lis `CLAUDE.md`, active le skill ponytail, puis lis `docs/REPRISE.md` et continue à la première étape non faite.

## Où on en est

Tout marche : équipes, dortoirs, dons, points, classements, hologrammes, tournois (création, inscriptions, arbre, récompenses).

Les duels de tournoi, boosters et dons passent par l'API v2 de YGOCraft (`YgoApi`), publiée. Rien d'autre n'est prévu.

## Tournois : décisions retenues

- Deck non conforme au moment du duel : le duel attend, sans forfait automatique (un admin peut le déclarer).
- Match nul rejoué, tirage au sort après 2 nuls de suite. 3 manches sans Side Deck.
- Taille du deck : seulement plus stricte que le serveur. L'argent normal des duels reste donné en plus.
- Un seul tournoi à la fois. Absent : 5 minutes (réglable) puis forfait, seulement si l'adversaire est connecté.
- Duel coupé par un redémarrage : rejoué, les manches finies sont gardées.
- Récompenses : 1er, 2e ou tous ; au joueur ou à son dortoir (points : une fois au dortoir ; le reste : à chaque membre).
- Une fois le tournoi fini, les récompenses sont parties : plus de correction.

Points donnés à un dortoir : une seule fois, sur la ligne « Dortoir », pas à chaque membre.

## Branche `tournois-2v2` : prête, à fusionner dès que YGOCraft publie B8

Contient les tournois 2 contre 2 et les tournois programmés (une fois / jour / semaine), testés avec l'API de la branche
`agent/api-tag` de YGOCraft. Quand le `dernier-build` de YGOCraft a `startTagDuel` : supprimer `libs/ygocraft.jar`, fusionner la
branche dans `main`, attendre la CI. Le propriétaire aime les « règles enregistrées » : à garder.
