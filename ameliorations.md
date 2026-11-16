# Améliorations à faire

Ce fichier doit rester un backlog de fonctionnalités et d’améliorations à prévoir.
Les améliorations déjà livrées sont dans [ameliorations-realisees.md](ameliorations-realisees.md).

---

## 1. Ce qui reste des points 1 à 6

Les points 1.1 à 6 ont été traités (voir [ameliorations-realisees.md](ameliorations-realisees.md), section « Vague diagnostic, pause et transparence »). Restent les parties qui demandent un appareil ou un nouveau patch :

### 1.1 Robustesse

- étendre la vérification de structure avant masquage aux hiders positionnels (Friends in Reels, Stories in Messages), qui ont leurs propres garde-fous mais pas de signalement « refusé »

### 1.3 Tests

- tests instrumentés sur appareil des écrans sensibles (feed, stories, messages, reels) : les tests JVM couvrent le réseau, les préférences, focus, pause, presets et la cohérence de release, pas le rendu

### 2.1 Blocages contextuels

- Reels sponsorisés mêlés au flux Reels lui-même (même charge utile que les Reels organiques) : demande d’étendre le filtre d’unités du fil au parseur des Reels
- vérifier sur appareil que `qp/batch_fetch/` porte bien les promotions Instagram (sinon, elles passent par GraphQL et le réglage « Instagram promotions » reste sans effet)

### 4.2 Traçabilité

- vérifier la reproductibilité de bout en bout de l’APK patché et signé (les archives Gradle le sont, la sortie du patcher n’a pas été comparée)

### 5.1 Comptes

- profils distincts par compte Instagram et activation automatique selon le compte actif : il faut un patch qui expose le compte courant à l’extension (rien ne le lit aujourd’hui)

---

## 7. Ce qu’il faut viser à moyen terme

L’objectif n’est pas seulement de retirer plus d’éléments d’Instagram, mais de rendre FeurStagram :

- plus stable face aux mises à jour
- plus transparent sur ce qu’il bloque et pourquoi
- plus personnalisable selon les usages réels
- plus facile à maintenir sur le long terme pour les contributeurs et les testeurs

Ce fichier doit rester une liste de pistes à traiter, pas un historique des changements déjà validés.

---

## 8. À traiter ensuite

- revue plus fine des règles de blocage par surface
- consolidation du moteur de compatibilité et du diagnostic
- amélioration des tests d’intégration sur les workflows critiques
- documentation technique des patchs et de leur maintenance
- meilleure séparation entre fonctionnalités expérimentales et stables
- support plus robuste des prochaines versions Instagram et des architectures Android

---

## 9. Plan d’action par rapport à la dernière mise à jour de jean-voilà (v456.0.0.24.78)

Comparaison rapide : le code actuel couvre déjà la base du moteur de mise à jour, les pages d’update, le mécanisme de “What’s new”, les surfaces bloquées et le skip des pages cachées. Les éléments utiles et encore absents chez nous sont surtout côté accessibilité/UX du profil et du signal de mise à jour.

### 9.1 Ajouter en priorité

- ajouter un bouton FeurStagram directement dans l’en-tête du profil, au niveau de l’icône diamant / bouton compact à côté du menu ☰, pour ouvrir directement les réglages
- conserver le fallback historique : long-press sur l’icône Home/premier icône reste fonctionnel
- ajouter un point rouge sur ce bouton lorsqu’une mise à jour est disponible, avec rappel jusqu’à ce que l’utilisateur mette à jour
- faire ouvrir les réglages sur la ligne “Update available” quand on clique sur ce point

### 9.2 Masquer les raccourcis non utiles

- supprimer/masquer le bouton Threads dans le profil (au même niveau que les autres raccourcis de profil), avec possibilité de le réactiver dans “Blocked surfaces”
- vérifier si le comportement est bien cohérent avec le moteur de surfaces déjà présent dans le projet, sans casser les autres raccourcis de profil

### 9.3 Réduire le bruit de mise à jour sans perdre l’information

- garder le comportement “la page Update available ne revient qu’au plus une fois par jour” et vérifier la cohérence et le fonctionnement parfait du tunnel de mise à jour(si la page est quitté pendant la maj, aucun conflit beta-stable, ...)
- garder le point rouge comme rappel entre deux lancements, pour éviter le bug de relance à chaque ouverture

### 9.4 Points déjà couverts dans ce code, donc pas à réécrire mais contrôler le bon fonctionnement sans bug

- page “Update available” / “Update required” et mécanisme d’installation en place
- “What’s new” après mise à jour, avec garde-fou de non-réaffichage sur la même version
- blocage des surfaces via “Blocked surfaces” et gestion des suggestions / surfaces masquées
- skip des swipes sur les pages cachées pour éviter d’ouvrir un onglet masqué (ex : swipe depuis home avec reels cachés ne doit pas ouvrir les reels)
- logique de mise à jour de la version Instagram et compatibilité du patch
