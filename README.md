# YGO Academy

Add-on du mod **YGOCraft** : les dortoirs Slifer (rouge), Ra (jaune) et Obélisque (bleu), leurs points et leurs classements.

**Télécharger :** [ygoacademy.jar](https://github.com/stephanethorr/ygoAcademy-/releases/download/dernier-build/ygoacademy.jar)

Mets-le dans le dossier `mods`, à côté de `ygocraft.jar` et de Fabric API, sur le serveur **et** chez chaque joueur
(Minecraft 26.3, Java 25).

## Pour tous

| Commande | Effet |
|---|---|
| `/academie` | Ouvre l'écran de l'académie |
| `/academie classement [total\|semaine\|jour]` | Classement des dortoirs et de leurs joueurs |
| `/academie dortoir` | Téléporte au dortoir de sa couleur |
| `/academie tournoi` | Ouvre le tournoi : règles, récompenses, inscrits, arbre |
| `/academie tournoi inscription` / `desinscription` | S'inscrire (le deck actif est vérifié) ou se retirer |
| `/academie tournoi aller` | Rejoindre le lieu du tournoi (inscrits) |
| `/academie tournoi retour` | Revenir où on était avant d'être téléporté au tournoi |
| `/academie tournoi abandonner` | Abandonner : l'adversaire gagne |

## Pour les opérateurs

Appuie sur **Tab** : chaque commande propose la suite. Presque tout se fait aussi avec la souris dans `/academie`. `<couleur>` = `rouge`, `jaune` ou `bleu`.

| Commande | Effet |
|---|---|
| `/academie team repartir [confirmer]` | Active les équipes : tout le monde au hasard, à égalité ; les nouveaux venus sont ensuite placés tout seuls |
| `/academie team <slifer\|ra\|obelisque> <joueur>` | Change un joueur d'équipe (seul moyen, avec le même bouton de l'écran) |
| `/academie team retirer <joueur>` | Retire un joueur (il ne sera pas replacé tout seul) |
| `/academie team liste [slifer\|ra\|obelisque]` | Liste les membres |
| `/academie team reinitialiser confirmer` | Supprime les équipes ; les points restent |
| `/academie dortoir set <couleur>` | Enregistre ta position comme arrivée du dortoir |
| `/academie argent donner\|retirer joueur <joueur> <montant>` | Points de Duel (l'argent de la boutique) |
| `/academie argent donner\|retirer dortoir <couleur> <montant>` | La même somme pour chaque membre |
| `/academie carte donner joueur <joueur> <nombre> <carte>` | Carte par son nom exact ou son numéro |
| `/academie carte donner dortoir <couleur> <nombre> <carte>` | La même carte pour chaque membre |
| `/academie booster donner joueur\|dortoir <cible> <nombre> <extension>` | Boosters scellés, parmi ceux débloqués sur le serveur |
| `/academie points donner\|retirer joueur <joueur> <points>` | Points de dortoir, comptés pour son dortoir |
| `/academie points donner\|retirer dortoir <couleur> <points>` | Points pour le dortoir lui-même, une seule fois |
| `/academie points fixer joueur\|dortoir <cible> <points> [période]` | Fixe un score (total par défaut) |
| `/academie points reinitialiser <période> confirmer` | Remet un classement à zéro |
| `/academie hologramme creer <total\|semaine\|jour>` | Classement flottant à ta position |
| `/academie hologramme lister` | Liste les hologrammes |
| `/academie hologramme deplacer\|supprimer <numéro>` | Déplace à ta position, ou supprime |
| `/academie tournoi set` | Enregistre ta position comme lieu du tournoi |
| `/academie tournoi lancer` | Ferme les inscriptions, tire l'arbre au sort et téléporte les inscrits au lieu du tournoi |
| `/academie tournoi rassembler` | Rappelle au lieu du tournoi les joueurs encore en course |
| `/academie tournoi gagnant <joueur>` | Donne ou corrige la victoire de son dernier match |
| `/academie tournoi forfait <joueur>` | Déclare un joueur forfait |
| `/academie tournoi annuler confirmer` | Supprime le tournoi, sans récompense |
| `/academie recharger` | Relit `config/ygoacademy.json` |

Un joueur absent reçoit son argent, ses cartes et ses boosters à sa prochaine connexion. Un retrait d'argent s'arrête à 0.

## Tournois

1. Un opérateur ouvre `/academie` → Tournoi → **Créer un tournoi** : nom, manches, cartes interdites, bornes, récompenses.
   Un jeu de règles s'enregistre et se recharge en un clic.
2. Les joueurs s'inscrivent, puis l'opérateur clique sur **Lancer**.
   Si un lieu est défini, les inscrits y sont téléportés. Éliminé, ou à la fin, chacun reçoit un lien pour revenir où il était ;
   rien n'est forcé, et on peut repartir plus tôt avec `/academie tournoi retour`.
3. Dès que les deux joueurs d'un match sont connectés et libres, leur duel démarre tout seul après 15 secondes, avec leur deck actif
   et les LP du tournoi. Le résultat entre tout seul dans l'arbre ; en 3 manches, le perdant commence la suivante.
   Deck non conforme : les deux joueurs voient pourquoi et le duel attend. Un duel lancé à la main ne compte pas.
4. Match nul : à rejouer, puis tirage au sort après deux nuls de suite. Joueur attendu mais absent : forfait après 5 minutes.
5. À la fin, les récompenses partent toutes seules.

**2 contre 2** : choisi à la création, avec des équipes **aléatoires** (tirées au lancement) ou **au choix** (dans l'onglet
Tournoi, on clique sur un inscrit pour l'inviter, ou `/academie tournoi equipe <joueur>`). Les équipes ne changent plus une fois
le tournoi lancé. Inscrits restés seuls : mis ensemble au hasard ; s'il en reste un, il ne joue pas.

**Tournois programmés** (page « Quand » à la création) : une fois à une date, chaque jour ou chaque semaine. Les inscriptions
ouvrent avant (15 min par défaut) et le tournoi se lance tout seul (annulé s'il manque des inscrits). Bouton « Programmés » :
modifier ou supprimer. Heure du fuseau `fuseau_horaire` (`config/ygoacademy.json`).

**Liste des joueurs (touche Tab)** : inscriptions ouvertes, tournoi en cours avec ses duels, prochains tournois programmés.
**Regarder** : `/academie tournoi regarder <joueur>` (ou le bouton **[Regarder]** du chat) affiche son duel de tournoi,
de n'importe quelle distance, sans téléportation.

**Champions** : `/academie palmares`, bouton *Palmarès* du classement et hologramme `/academie hologramme creer champions`.
Rappels avec un son 10 min et 1 min avant un tournoi programmé ; grand titre et feux d'artifice pour les vainqueurs.
**Points de dortoir** : réglables par tournoi (« Points par duel gagné »), seulement pour les duels de tournoi joués.
**Saisons** (désactivées au départ) : `/academie saison activer` ; chaque fin de mois, le dortoir en tête reçoit la récompense
de saison et le total repart à zéro. Les joueurs voient les tournois programmés et leurs prix dans l'onglet Tournoi.

Banlist, au choix : celle du **serveur**, une **personnalisée** (cartes interdites, limitées à 1 ou à 2), ou **les deux**.

Dans les champs de cartes, on peut taper un nom ou coller plusieurs numéros.

## Réglages : `config/ygoacademy.json`

| Réglage | Par défaut |
|---|---|
| `fuseau_horaire` (jour à minuit, semaine le lundi à minuit) | `Europe/Paris` |
| `teleportation_delai_secondes` | `30` |
| `hologramme_joueurs_par_dortoir` | `5` |
| `tournoi_absence_minutes` (avant forfait) | `5` |
| `tournoi_delai_duel_secondes` (avant chaque duel de tournoi) | `15` |

Sauvegarde : `<monde>/ygoacademy/academy.json`.
