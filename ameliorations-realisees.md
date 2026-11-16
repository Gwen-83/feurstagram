# Améliorations réalisées

Ce fichier recense les améliorations et fonctionnalités déjà livrées dans FeurStagram.
Il sert de référence historique, tandis que les améliorations à venir restent dans [ameliorations.md](ameliorations.md).

---

## 0. Vague diagnostic, pause et transparence (non publiée)

Points 1.1 à 6 de l’ancien backlog.

- **Compatibilité** : statut « Tested / Partially compatible / Not tested » tiré de `compatibility.json` ; chaque nom de vue de `Ids.java` relié au réglage qui en dépend ; vérification de structure avant masquage (une cible qui contient la barre de navigation n’est pas masquée, elle est signalée) ; derniers identifiants littéraux ramenés dans `Ids`.
- **Diagnostic** : page Diagnostics (ex-Compatibility) avec « What to do » par problème, hiders refusés, historique des changements appliqués et refusés, « Check again » qui relit les identifiants, « Restart to retry » quand un hider a été coupé ; rapport avec réglages en vigueur et compteurs réseau.
- **Tests et CI** : non-régression des écrans sensibles (Messages, profils, recherche, publication joignables avec tout bloqué), pause, suggestion de créneau, historique, preset partagé, `minSupportedVersionCode`, cohérence de `compatibility.json` et lisibilité de `Ids.java` par le script de release ; la CI vérifie la syntaxe des scripts de release.
- **Blocages contextuels** : réglage « Instagram promotions » (suit Ads), endpoint de suggestions vérifié dans l’APK 455 ajouté, explication « Reels sponsorisés bloqués même avec Reels visibles ».
- **Presets et sessions** : pause temporaire des filtres, « Work hours » en un geste, preset « Anti-obsession », contexte d’usage dans les descriptions, partage d’un preset seul.
- **Planification** : suggestion de créneau quotidien autour de l’heure d’ouverture la plus fréquente (compteurs locaux).
- **Clarté et accessibilité** : restriction / compatibilité / conflit distingués sur chaque ligne et mis à jour en direct, réglages expérimentaux marqués, récapitulatif avant Done, lignes annoncées comme interrupteurs ou boutons radio, en-têtes, messages d’erreur qui disent quoi faire.
- **Mises à jour** : `minSupportedVersionCode` et page « Update required » ; notes de release structurées (« Ce qui change », « Ce qui peut casser », « Revenir en arrière ») ; procédure de retour arrière documentée.
- **Confidentialité** : niveau 1 à 3 affiché, carte « What is blocked » (chemins par niveau, compteurs de session, requêtes de type tracking non bloquées).
- **Traçabilité et maintenance** : `release-history.json` tenu par `release-check.sh`, avertissement « MAJOR compatibility change », archives Gradle reproductibles, commit et date du build sur la page Updates, `docs/PATCHES.md`.

---

## 0 bis. Profil et signal de mise à jour (non publiée)

Points 9.1 à 9.3 du backlog (plan aligné sur jean-voilà v456.0.0.24.78).

- **Bouton FeurStagram dans le profil** : icône diamant dans l’en-tête de son propre profil, à côté du menu ☰, qui ouvre les réglages ; ancrée sur le bouton Threads (`profile_header_barcelona_app_switcher_button`, à défaut `profile_header_create_button`), remise en place quand Instagram reconstruit l’en-tête. Le long-press sur Home / première icône reste l’entrée historique.
- **Point rouge** : la mise à jour trouvée est mémorisée (code, nom, canal) ; le point reste d’un lancement à l’autre jusqu’à l’installation, disparaît si la version n’est plus proposée ou si le canal bêta est coupé. Clic → réglages avec « Update available » / « Update in progress » en tête (qui passe par « Check for updates », donc reprend une mise à jour en cours au lieu d’en lancer une seconde).
- **Bouton Threads** : surface « Threads button » (Blocked surfaces › Profile), masquée par défaut, ciblée par son propre id : les autres raccourcis de l’en-tête ne sont pas touchés.
- **Bruit de mise à jour** : la page automatique « Update available » au plus une fois par 24 h et par version (une version plus récente passe tout de suite, « Update required » et le contrôle manuel ne sont jamais retenus) ; tests unitaires du délai, de l’état en attente et du changement de canal.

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
