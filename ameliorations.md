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
