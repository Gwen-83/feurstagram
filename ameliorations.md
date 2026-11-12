# Améliorations à faire

Ce fichier doit rester un backlog de fonctionnalités et d’améliorations à prévoir.
Les améliorations déjà livrées sont dans [ameliorations-realisees.md](ameliorations-realisees.md).

---

## 1. Priorité haute : robustesse et compatibilité

### 1.1 Compatibilité plus fiable avec les mises à jour Instagram

- détecter automatiquement les changements de structure UI avant d’appliquer un hider
- ajouter une matrice de compatibilité par version Instagram
- centraliser les IDs, noms de vues et ressources dans un mapping unique
- mettre en place des fallback “safe mode” si une vue ou une classe n’existe plus
- afficher un état clair de compatibilité dans les réglages : “testé”, “partiellement compatible”, “non testé”

### 1.2 Diagnostic et débogage utilisateur

- page de diagnostic exportable avec version APK, version Instagram, surfaces actives, hiders désactivés, erreurs de patch
- mode debug de compatibilité qui indique précisément ce qui a été détecté ou refusé
- journalisation lisible des erreurs de patch avec recommandations de réparation
- bouton “réessayer les hiders” ou “forcer le rescan” si un module semble cassé

### 1.3 Tests automatiques et CI

- smoke tests sur le lancement de l’extension et le chargement des réglages
- tests sur le stockage des préférences et la persistance des configurations
- tests sur les modes lock, focus et presets
- vérification de non-régression sur les écrans sensibles (feed, stories, messages, reels)
- CI qui valide que le build et les règles de compatibilité restent cohérents

---

## 2. Personnalisation plus fine du comportement

### 2.1 Blocages plus contextuels

- masquer les reels sponsorisés sans masquer tous les reels
- masquer les stories recommandées sans supprimer les stories de proches
- bloquer les suggestions “You may know” sans couper les recherches
- séparer davantage les publicités, suggestions et contenus sponsorisés par surface
- filtrer les contenus promotionnels dans les profils et dans les listes de recommandations

### 2.2 Profils et presets intelligents

- profils selon le contexte : travail, famille, étude, repos, social minimaliste
- presets personnalisés plus avancés avec descriptions précises des effets
- “mode temporaire” qui suspend les filtres pendant une session ou un intervalle défini
- sauvegarde de plusieurs états de configuration avec comparaison visuelle avant application

### 2.3 Contrôle de session plus utile

- mode “focus session” configurable par durée et par type de contenu
- activation automatique selon l’heure de la journée ou des routines
- “work hours” qui désactive automatiquement reels, explore, ads et suggestions
- mode “pause app” temporaire sans perdre la configuration actuelle

---

## 3. UX et accessibilité

### 3.1 Clarté des réglages

- indiquer explicitement pourquoi un réglage est verrouillé par le mode permanent ou un focus
- afficher un bandeau “Status” récapitulatif des règles actuellement actives
- donner une explication de l’impact d’un réglage avant validation
- distinguer clairement “conflit de config”, “désactivé par compatibilité” et “bloqué par restriction"

### 3.2 Accessibilité

- meilleure prise en charge de TalkBack / lecteur d’écran
- focus clavier plus propre dans les écrans de réglages
- messages d’erreur plus lisibles et plus actionnables
- meilleure hiérarchie visuelle entre paramètres primaires, avancés et expérimentaux

### 3.3 Gestion des mises à jour

- page “Impact / Risques / Breaking changes” pour chaque release
- rollback ou restauration plus explicite si une version casse un comportement
- message clair lorsque la version installée n’est plus compatible avec l’APK actuelle
- notes de release plus structurées : “ce qui change”, “ce qui peut casser”, “comment revenir en arrière”

---

## 4. Confidentialité, sécurité et traçabilité

### 4.1 Contrôle de confidentialité plus explicite

- liste visible des trackers / endpoints bloqués
- mode “strict privacy” avec un niveau de protection clairement signalé
- meilleur reporting des données/flux réseau bloqués ou non bloqués
- détection des composants qui réinjectent du tracking après l’installation

### 4.2 Traçabilité des builds

- publier les hash SHA256 de chaque version
- améliorer la reproductibilité des builds
- afficher plus clairement la version source, le commit et la date de build
- garder un historique fiable des artefacts publiés et des changements associés

---

## 5. Fonctionnalités utiles à implémenter

### 5.1 Gestion des comptes et des contextes

- profils distincts par compte : “travail”, “famille”, “vie perso”, “focus total”
- export/import des réglages par profil
- activation automatique selon le compte actif ou le contexte d’usage

### 5.2 Assistance de planification intelligente

- stratégies automatiques d’activation selon l’heure, le jour, la routine
- “smart scheduler” avec recommandations basées sur les motifs d’usage
- activation/désactivation planifiée sans devoir manipuler la configuration chaque fois

### 5.3 Outils de maintenance du projet

- checklist de release automatisée
- validation des artefacts avant publication
- signalement clair des changements de compatibilité majeurs
- meilleure séparation entre fonctionnalités stables, beta et expérimentales

---

## 6. Idées de bonus à la marge

- mode “pas de suggestions du tout” plus fin et configurable
- blocage des notifications commerciales ou des alertes de boosting
- gestion des “stories de recommandation” séparément des stories de proches
- possibilité de centraliser un “mode anti-obsession” très strict mais réversible
- meilleur historique de ce qui a été appliqué et de ce qui a été refusé par le moteur de règles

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
