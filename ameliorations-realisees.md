# Améliorations réalisées

Ce fichier recense les améliorations et fonctionnalités déjà livrées dans FeurStagram.
Il sert de référence historique, tandis que les améliorations à venir restent dans [ameliorations.md](ameliorations.md).

---

## 1. Stabilisation et compatibilité

### 1.2.x

- retour au comportement de la version 1.2.0 pour les stories dans Messages
- adaptation au support d’Instagram 455.0.0.51.72
- reprise de correctifs upstream pour les écrans Messages, les Stories in Messages et la préservation des légendes de posts
- amélioration du comportement de Messages selon le compte et du cycle de vie des stories
- corrections liées au tunnel de mise à jour, à la détection de canal et à l’état des mises à jour interrompues

### 1.1.x

- ajout d’une page “What’s new” intégrée dans l’application
- meilleur traitement des mises à jour stables et bêta avec canal explicite
- option explicite pour afficher les stories dans Messages
- amélioration de l’aperçu des réglages et de la cohérence entre état réel et UI
- révision du mécanisme de mise à jour et du versioning des builds

---

## 2. Focus, presets et personnalisation

### Focus / sessions

- sessions de focus de 15 minutes à 2 heures
- créneaux hebdomadaires de focus
- blocage d’un ensemble de surfaces sur l’ensemble des réglages actifs pendant la session
- verrouillage du profil et du planning pendant la durée du focus
- mesure de fin de session basée sur l’horloge du système pour éviter les manipulations d’heure

### Presets

- quatre presets prêts à l’emploi : Messages and Stories only, Social sain, Fil propre, Confidentialité d’abord
- jusqu’à 8 presets personnels
- vue détaillée des changements apportés par chaque preset avant validation

### Blocages plus fins

- distinction entre suggested posts, suggested accounts et sponsored posts
- réglage séparé des suggestions et publicités selon la surface concernée
- héritage des réglages parent lorsque certaines options ne sont pas configurées explicitement

---

## 3. Sauvegarde, import/export et protection des réglages

- export complet des réglages, du planning de focus et des presets
- import avec aperçu des changements avant application
- préservation du verrou permanent et d’un focus en cours lors des imports
- meilleure clarté sur les lignes verrouillées et sur les raisons qui les bloquent
- confirmation détaillée du verrou permanent avec liste exacte des éléments figés

---

## 4. Compatibilité et traçabilité

- affichage de la version Instagram et du statut de compatibilité
- identification des vues manquantes, points d’entrée actifs et hiders désactivés
- rapport copiable pour debug et analyse
- toast d’avertissement lorsqu’une version Instagram non testée est détectée
- centralisation et mise en cache des IDs de vues pour réduire les erreurs de compatibilité
- protection des hiders contre les erreurs répétées afin d’éviter un crash de l’application
- embarquement du commit git et de la date de build dans l’APK
- vérification automatisée de la release via script de contrôle
- génération d’empreinte SHA256 et de manifeste de release

---

## 5. Expérience utilisateur et qualité de vie

- page de statut globale des réglages
- messages explicites quand un paramètre est bloqué par verrou permanent ou focus
- meilleure cohérence entre les réglages visibles et l’état réellement appliqué
- améliorations de la navigation dans les notes de version et des pages de release
- interface plus claire pour la personnalisation de l’application
- refonte du flux de configuration et de validation des éléments non validés

---

## 6. Sécurité et confidentialité

- renforcement de la logique de confidentialité
- blocage ciblé de chemins et endpoints sensibles
- meilleure séparation entre configurations de confidentialité et autres réglages
- meilleure transparence sur la compatibilité et la sécurité des builds publiés

---

## 7. Qualité logicielle

- tests unitaires sur une configuration simulée
- couverture de cas de verrou permanent, focus, presets, import/export et cohérence de release
- CI GitHub Actions pour la validation du projet et de ses builds
- nettoyage des ressources obsolètes et amélioration de la maintenabilité du code

---

## 8. Synthèse

Les améliorations déjà faites ont surtout porté sur :

- meilleure personnalisation et plus grand contrôle utilisateur,
- meilleure fiabilité des mises à jour et de la compatibilité,
- gestion plus propre des profils, du focus et des presets,
- meilleure traçabilité des versions et des builds,
- plus de stabilité dans les réglages et les interactions Instagram.

Les axes encore à traiter restent dans [ameliorations.md](ameliorations.md).
