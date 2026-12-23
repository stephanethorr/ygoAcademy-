# Ce que YGO Academy demande à YGOCraft

Rien en attente : tout ce qui était demandé (B1 à B8) est dans l'API v2 de YGOCraft.

Nouveau besoin : l'écrire ici (à quoi il sert, signature voulue, vérifications), puis l'envoyer à l'agent de YGOCraft.

## B9 (en attente) : regarder un duel de tournoi à distance

`/ygo spectate` coupe au-delà de `duel.spectator_range` et le propriétaire ne veut pas de téléportation. Demandé :
`String spectate(ServerPlayer viewer, UUID duelist)` dans `YgoApi` (clé d'erreur ou null), sans limite de distance ni de
dimension, maintenue jusqu'à la fin du duel. Ensuite : `Tournaments.watch` l'appelle à la place de la commande.
