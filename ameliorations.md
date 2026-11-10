# Améliorations et fonctionnalités à implémenter

## 1. Vue d’ensemble du projet

Feurstagram a une base très solide pour un projet d’anti-distraction sur Instagram :

- architecture en deux couches claire : patching APK + module d’extension Android
- options de blocage dynamiques à runtime, pas seulement au build
- interface de réglages assez avancée et pensée pour les changements de version Instagram
- logique de blocage par surface (feed, stories, reels, explore, ads, suggestions, etc.)
- notion de hardcore mode / permanent lock, qui est un vrai atout de contrôle utilisateur
- forte orientation privacy / telemetry blocking, pas seulement UI cleanup

Le projet a déjà beaucoup de qualités, mais il reste encore de nombreuses opportunités pour le rendre plus fiable, plus personnalisable et plus facile à maintenir sur le long terme.

---

## 2. Points forts déjà présents

### 2.1 Architecture bonne et pensée

Le code montre une architecture assez propre :

- `Config.java` centralise les préférences et les états de blocage
- `Hiders.java` applique les suppressions visuelles dans l’UI
- `Settings.java` propose un panneau de configuration complet
- les patches du module `patches` gèrent les modifications de comportement plus profondes

C’est un bon signal : le projet n’est pas juste une suppression manuelle de boutons, mais une vraie couche de configuration et de patching.

### 2.2 Contrôle riche des surfaces

Le projet couvre déjà plusieurs catégories :

- feed
- explore
- reels
- stories
- instants
- notes
- suggestions
- ads
- notifications
- navigation tabs
- privacy mode / strict privacy mode

C’est déjà bien au-delà de la simple suppression d’un écran.

### 2.3 UX cohérente

Les réglages ont un design assez soigné et cohérent :

- monochrome / dark UI
- Material 3-inspired styling
- pages d’install / onboarding / update checker
- notion de “restart required” après changement de configuration

Cela aide énormément à la crédibilité du produit.

### 2.4 Direction de qualité de vie

Les fonctionnalités comme :

- blocage des publicités
- block telemetry / tracking
- harder lock mode
- tab hiding / feed restriction
- update checker

montrent que le projet ne vise pas seulement un “hack visuel”, mais une expérience plus saine et plus contrôlée.

---

## 3. Axes d’amélioration immédiats

## 3.1 Robustesse et compatibilité avec les nouvelles versions Instagram

C’est le point le plus important.

### Problèmes constatés / risques

- beaucoup de patches reposent sur des IDs / noms de ressources / vues qui peuvent changer brutalement à chaque mise à jour
- le système de détection par reflection est très utile, mais fragile quand Instagram change la structure interne
- le code semble dépendre de plusieurs points d’entrée qui peuvent être renommés ou déplacés

### Idées d’amélioration

- ajouter une matrice de compatibilité par version Instagram
- détecter automatiquement les changements de structure UI et déclencher un “safe fallback”
- centraliser tous les noms de ressources dans une table de mapping unique
- mettre en place des tests de non-régression sur des snapshots de layout Android
- créer un mode “compatibility debug” qui affiche ce qui a été détecté ou refusé

### Fonctionnalités à ajouter

- dashboard de compatibilité : version Instagram, version Feurstagram, statut des modules actifs
- rapport de compatibilité exportable pour debug
- mode “warn only” si une feature ne peut pas être appliquée correctement
- réécriture de fallback sur les classes/ressources les plus sensibles

---

## 3.2 Tests automatiques et smoke tests

Le projet a clairement besoin d’un niveau de tests plus solides.

### À ajouter

- smoke tests sur le lancement de l’extension
- tests sur la persistance des préférences (`Config`)
- tests sur les règles de `hardcore mode`
- tests sur les toggles de blocage (`feed`, `reels`, `stories`, etc.)
- tests de non-régression sur les sections de settings
- tests CI sur la build pipeline

### Idée utile

Ajouter un test de type “golden scenario” :

- installer l’APK
- ouvrir les settings
- basculer quelques options
- vérifier que la config se restart bien
- vérifier que le comportement attendu est appliqué

---

## 3.3 Personnalisation plus fine

Le projet a déjà beaucoup de toggles, mais il peut aller plus loin.

### Fonctionnalités à ajouter

- presets utilisateur :
  - “Minimalist”
  - “Pure DM / Stories only”
  - “Privacy-first”
  - “Clean feed only”
  - “Parents / focus mode”
- export / import des réglages
- profils selon besoin : social / work / family / low-distraction
- granularité par type de contenu au lieu de seulement “block/unblock” global
- possibilité de “suspendre les filtres temporairement” pour une session ou une durée limitée

### Exemple de blocs plus fins

- ne masquer que les reels sponsorisés et pas tous les reels
- ne masquer que les stories d’algorithme, pas les stories de contacts
- bloquer seulement les suggestions de comptes, pas les messages
- bloquer uniquement les “boosted posts” / publicités / sponsorisés
- masquer les notifications d’activité sans masquer le bouton de DM

---

## 3.4 Contrôle d’accessibilité et UX

Le projet a un vrai potentiel d’expansion UX.

### Améliorations

- meilleur support du mode lecture / focus mode
- améliorations pour lecteur d’écran / TalkBack
- meilleure gestion du focus clavier dans les settings
- messages plus explicites quand un réglage est bloqué par `hardcore mode`
- meilleure différenciation visuelle entre “config multiple” et “feature appliquée malgré tout”

### Exemple d’UX utile

Quand un réglage est bloqué par le mode permanent, afficher explicitement :

- “Ce paramètre est verrouillé par le mode hardcore”
- “Tu peux le réactiver seulement en réinstallant / en resetant la configuration”

Cela évite la confusion et les mauvaises manipulations.

---

## 3.5 Sécurité et confidentialité

Le projet est déjà orienté privacy, mais il peut aller encore plus loin.

### À améliorer

- publier les hash SHA256 de chaque build
- rendre les builds plus reproducibles
- documenter précisément les endpoints/telemetry bloqués
- ajouter un journal de changements détaillé par version
- rendre les artefacts plus traçables (version, build timestamp, source hash)
- ajouter un mode “strict privacy” avec un niveau explicite de vérification

### Fonctionnalités à ajouter

- blocage des déclencheurs de tracking côté réseau plus complet
- détection des services qui réinjectent du tracking après l’install
- mode “no analytics / no fingerprinting” explicite
- liste de “blocked trackers” visible dans les settings

---

## 4. Fonctionnalités à implémenter

## 4.1 Blocage plus fin et contextuel

### Suggestions concrètes

- masquer les reels sponsorisés mais pas les reels de proches
- bloquer les suggestions “You may know” sans tuer les recherches
- bloquer uniquement les “stories de recommandation”
- cacher les carrousels / reels agressifs pendant les heures de travail
- masquer les “boosted notifications” ou alertes commerciales
- filtrer les contenus promotionnels dans le profil des personnes

### Pourquoi c’est intéressant

Cela permet de garder l’expérience sociale utile tout en retirant uniquement les éléments les plus toxiques ou addictifs.

---

## 4.2 Contrôle de session / scheduler

### Idées

- mode “focus session” de 15 / 30 / 60 minutes
- activation automatique selon l’heure de la journée
- mode “work hours” qui désactive temporarement reels/explore/ads
- activation sur base de routine : night mode / focus mode / study mode
- “pause app” temporaire sans perdre la configuration

### Valeur ajoutée

Le projet est déjà une utilité de productivité, et ce type d’outil a de la valeur si la personnalisation devient plus “usage réel” que “blocage global”. Il faut faire en sorte que ça ne soit pas possible de l'annuler.

---

## 4.3 Gestion des mises à jour plus claire

### À améliorer

- versioning plus explicite par build
- notification plus lisible concernant les changements de compatibilité
- gestion de rollback si une mise à jour casse des fonctionnalités
- “what’s new” plus détaillé et plus ciblé
- message clair si une version n’est plus compatible avec l’APK installée

### Idée utile

Une page “Impact / Risks / Breaking changes” pour chaque release, avec :

- ce qui a changé
- ce qui peut casser
- les features concernées
- les étapes de restauration / reset

---

## 4.4 Outils de maintenance de projet

### À ajouter

- release checklist automatisée
- script de validation avant release
- vérification de la signature et de l’intégrité du build
- documentation de debug des patches
- section “known incompatibilities” par version
- support de build sur plusieurs variantes d’Android / archs

---

## 5. Axes de maintenabilité

## 5.1 Séparer le code plus fortement

Le code principal est déjà structuré, mais il peut être encore mieux séparé.

### Suggestions

- séparer les responsabilités entre :
  - settings UI
  - runtime config
  - patching logic
  - update logic
  - privacy logic
- introduire un modèle de données plus explicite pour les toggles et leurs états
- centraliser les constantes de clés et de noms de ressource dans un seul point de vérité
- mieux classifier les fonctionnalités “UI-only”, “network-only”, “patch-only”

### Bénéfice

Ça réduit les risques de régression quand Instagram change sa structure.

---

## 5.2 Réduire la fragilité liée au reflection

Le code utilise beaucoup de reflection / view tree introspection. C’est utile, mais il faut le sécuriser.

### À faire

- encapsuler toutes les interceptions dans des classes utilitaires testables
- mettre des garde-fous explicites pour les objets nuls, types inconnus, structures absentes
- enregistrer des logs de debug “feature unavailable” sans casser l’app
- créer des fallback robustes quand un widget ne correspond pas à l’attendu

---

## 5.3 Documentation technique

### À ajouter

- “comment fonctionne le patching”
- “comment ajouter un blocage de surface”
- “comment tester une feature sur une version Instagram donnée”
- “comment gérer une API interne qui change”
- “comment ajouter un mode de protection privacy”

Cela accélérerait beaucoup les contributions et la maintenance.

---

## 6. Idées de fonctionnalités très pertinentes

### 6.1 Moteur de règles personnalisées

Exemples :

- “bloquer les reels si le feed est sur 20+ recommandations”
- “masquer les suggestions si elles sont en dehors de mes contacts”
- “cacher les posts sponsorisés pendant les jours de travail”

### 6.2 Mode “social sain”

Un preset qui :

- masque feed algorithmique
- désactive reels
- masque explore
- garde messagerie et stories uniquement
- désactive les suggestions

### 6.3 Mode “No-ads / no tracking” strict

- bloque les publicités
- bloque les packages tracking
- bloque les pixels / analytics
- désactive les toasts de défaillance / erreur d’affichage

### 6.4 Gestion d’alertes de sécurité / incompatibilité

- “Instagram a changé, certaines fonctionnalités ne sont plus actives”
- “danger: update may break on this version”
- “certaines patches demandent un rebuild du clone APK”

---

## 7. Priorisation recommandée

## P0 — priorité absolue

- tests de non-régression et smoke tests
- stabilité sur les mises à jour Instagram
- meilleure gestion des changements de structure UI
- release hashes / artefacts traçables
- documentation de compatibilité

## P1 — très utiles

- presets personnalisés
- export / import des settings
- mode focus / session scheduler
- blocages plus fins et contextuels
- meilleure UX de hardcore mode

### Statut P0 et P1 (2026-11-10)

| Point | Mise en place |
|---|---|
| Tests de non-régression et smoke tests | 57 tests unitaires sur une config simulée (`FakePrefs`), CI GitHub Actions, `scripts/release-check.sh` qui patche l’APK de référence et vérifie chaque patch |
| Stabilité sur les mises à jour Instagram | Vérification des identifiants de vues d’un nouvel APK, `compatibility.json` intégré à l’app, alerte unique sur une version non testée |
| Changements de structure UI | Table centrale `Ids.java`, page Compatibility avec rapport, hiders protégés et désactivés après erreurs répétées |
| Hashes et artefacts traçables | Commit git dans l’APK, `release-manifest.json` et `.sha256` générés |
| Documentation de compatibilité | `docs/COMPATIBILITY.md` |
| Presets personnalisés | 4 presets prêts à l’emploi, 8 presets personnels, aperçu des changements |
| Export / import | Page Backup : copie, partage, import avec aperçu |
| Focus / scheduler | Sessions et créneaux hebdomadaires non annulables |
| Blocages plus fins | Suggestions et publicités du fil et du plateau de stories séparées |
| UX du mode hardcore | Raisons affichées, liste de ce qui est figé, bandeau d’état, redémarrage corrigé |

Non couvert : les tests instrumentés sur appareil (« golden scenario » qui installe l’APK et pilote l’interface) ; ils demandent un émulateur dans la CI.

## P2 — très bonnes idées de différenciation

- analytics / privacy dashboard
- robust mode “work / family / minimal”
- contributions plus faciles / issue templates / examples
- plus de documentation technique

## P3 — opportunités de polish

- improved onboarding
- cleaner release notes
- better support for accessibility
- cleaner settings navigation

---

## 8. Conclusion

Le projet Feurstagram a déjà un socle excellent : il mélange patching d’APK, UX réfléchie, contrôles de blocage, et logique privacy. Le vrai potentiel n’est pas seulement “supprimer plus d’éléments”, mais devenir un outil de contrôle de son usage numérique plus fin, plus fiable, plus documenté et plus durable face aux évolutions incessantes d’Instagram.

Les améliorations les plus importantes à viser sont :

1. fiabilité et compatibilité
2. tests automatiques
3. personnalisation plus fine
4. sécurité/privacy plus visible
5. meilleure maintenabilité technique

Si on les met en priorité, le projet peut passer d’un “mod fort” à un outil robuste et durable pour des milliers d’utilisateurs.

---

## 9. Listes rapides à trier plus tard

### À faire maintenant

- améliorer la compatibilité des patches avec les nouvelles versions Instagram
- formaliser les tests de smoke et de régression
- centraliser les mappings de ressources et clés de config
- ajouter un système de presets
- améliorer les docs de release et de compatibility

### À faire ensuite

- export/import settings
- focus session / scheduling
- privacy dashboard
- blocage plus granulaire
- documentation technique de contribution

### Idées de bonus

- “safe mode” pour reactivation progressive
- “suggestion mode” très fin
- mode “work / focus / no ads” dédié
- gestion plus explicite des erreurs de patching

---

## 10. Synthèse courte

Le projet est déjà très bien orienté. Les vraies améliorations à viser sont surtout :

- fiabilité face aux mises à jour
- meilleure personnalisation
- meilleur test / validation
- vision plus propre de la privacy
- architecture plus maintenable

C’est une excellente base pour produire un outil beaucoup plus solide, plus sûr, et plus agréable à utiliser.
