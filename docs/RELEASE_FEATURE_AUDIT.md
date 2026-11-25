# Audit des fonctionnalités des releases Instagram

Date : 20 novembre 2026

Sources comparées :

- `build/original_code/FeurStagram-10112026.zip` — 455.0.0.51.72-1
- `build/original_code/FeurStagram-15112026.zip` — 456.0.0.24.78
- `build/original_code/FeurStagram-JV-20112026.zip` — 456.0.0.53.78
- Code actuel du workspace

Légende : **Oui** = implémenté dans le code actuel, **Partiel** = une base existe mais les éléments importants de la release manquent, **Non** = absent, **À vérifier** = la comparaison statique ne suffit pas.

## Vue synthétique

| Fonctionnalité                                       | Objectif                                                                                                                  | Statut      | Principe d'implémentation                                                  |
| ---------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------- | ----------- | -------------------------------------------------------------------------- |
| Minuteur/daily allowance avec pause, reprise, saut   | Donner temporairement accès aux surfaces bloquées pendant une durée quotidienne ou hebdomadaire choisie.                  | Non         | Timer central + préférences + UI + pont de démarrage/reprise               |
| Blocage indépendant de la télémétrie                 | Empêcher Instagram d’envoyer des statistiques d’usage sans couper les fonctions essentielles du compte.                   | Partiel     | Ajouter les chemins Pigeon/Falco au request hook                           |
| Ghost mode : accusés lus                             | Lire les discussions sans envoyer automatiquement la confirmation « vu ».                                                 | Non         | Patch sur la mutation `mark_thread_seen`                                   |
| Ghost mode : indicateur « typing… »                  | Empêcher les autres utilisateurs de voir que vous êtes en train d’écrire.                                                 | Non         | Patch sur `onTextChanged` du composeur                                     |
| Ghost mode : vues des stories                        | Empêcher une story consultée d’être enregistrée dans la liste des vues.                                                   | Non         | Annuler `/api/v2/media/seen/?reel=…`                                       |
| Mode niveaux de gris                                 | Afficher toute l’application, les photos et les vidéos dans Instagram sans couleur sur l’écran.                           | Non         | Overlay matériel des fenêtres + TextureView pour les vidéos                |
| Masquer les commentaires                             | Retirer les boutons, compteurs et listes de commentaires afin de réduire les distractions.                                | Non         | Patch UI et réseau pour posts, Reels et stories                            |
| Fix ouverture des réglages depuis une vue détachée   | Permettre au bouton profil et au long-press d’ouvrir les réglages même lorsque la vue Instagram est recyclée ou détachée. | Partiel     | Résolution d'`Activity`, attente du contexte, anti-double-clic             |
| Ads absents des Reels                                | Retirer les Reels sponsorisés sans les confondre avec les Reels ordinaires.                                               | Partiel     | Filtrer `ad_media_items` et `/feed/injected_reels_media` indépendamment    |
| Pas de story « unavailable » avec le tray masqué     | Garder les stories normales accessibles quand uniquement le plateau ou ses suggestions sont masqués.                      | À vérifier  | Corriger le hook de modèle Reel pour ne filtrer que les entrées suggérées  |
| Partage externe Android                              | Rendre le partage vers d’autres applications fonctionnel après le changement de signature de l’APK.                       | À vérifier  | Restreindre les deux checks de signature à la vraie clé de l'APK           |
| Reels partagés sur le premier tap                    | Ouvrir directement un Reel reçu par lien sans écran d’erreur ni second tap.                                               | À vérifier  | Attendre la requête `clips/items` avant le flux de chaînes                 |
| Mise à jour vers Instagram 456.0.0.53.78             | Porter tous les patchs sur la dernière base Instagram sans perdre les fonctionnalités existantes.                         | Non         | Mettre à jour les fingerprints 53.78 et adapter les patches                |
| Réponses natives filtrées sur arrivée                | Laisser Instagram charger normalement puis retirer uniquement le contenu demandé dans les réponses.                       | Oui         | `NetworkBlockPatch` + `ResponseFilter`                                     |
| Chargement des surfaces masquées conservé            | Éviter que les surfaces cachées fassent échouer les requêtes Instagram et provoquent des erreurs réseau.                  | Oui         | Les requêtes cachées restent natives dans `NetworkBlockPatch`              |
| Reels filtrés sur les deux formats                   | Retirer les Reels bloqués dans les réponses simples et celles contenant des publicités.                                   | Oui/Partiel | `JsonContentFilter` couvre plusieurs clés ; vérifier les changements 53.78 |
| Suggestion de tray filtrée                           | Retirer les comptes suggérés directement mélangés au plateau des stories.                                                 | Oui         | `SuggestedTrayEntriesPatch` + `Block.filterTrayEntry`                      |
| Publier une légende préserve le brouillon            | Conserver les modifications de légende lorsqu’on ouvre ensuite la musique ou les options de story.                        | Oui         | `CaptionDraftPatch`                                                        |
| Notes tray masqué                                    | Supprimer les Notes de la boîte de réception Direct tout en gardant les conversations.                                    | Oui         | `NotesTrayPatch`                                                           |
| Stories dans Messages                                | Montrer les stories dans l’inbox Direct lorsque cette option est choisie.                                                 | Oui         | `MessagesStoriesPatch` + `MessagesStories.java`                            |
| Bouton FeurStagram dans le profil                    | Fournir un raccourci direct vers les réglages depuis le profil, sans passer par un geste secret.                          | Oui         | `ProfileButton.java` + entrée dans `SettingsEntryPointPatch`               |
| Point rouge de mise à jour                           | Signaler visuellement qu’une mise à jour est disponible jusqu’à son installation.                                         | Oui         | `ProfileButton.java` + `UpdateChecker.java`                                |
| Bouton Threads masqué                                | Retirer le raccourci Meta Threads du profil si l’utilisateur veut un profil plus épuré.                                   | Oui         | `Hiders.java` + `block_threads_button`                                     |
| Mise à jour visible au plus une fois/jour            | Éviter que la fenêtre de mise à jour interrompe l’utilisateur à chaque ouverture de l’application.                        | Oui         | `UpdateChecker.shouldAutoShow...`                                          |
| Mutual followers chargés malgré suggestions bloquées | Garder la liste des abonnés communs utile même quand les suggestions sont retirées.                                       | À vérifier  | Vérifier le comportement du filtre sur les réponses follower-list          |
| Swipe sans retomber sur les pages cachées            | Faire en sorte qu’un geste horizontal saute les onglets désactivés au lieu d’ouvrir une page masquée.                     | Oui         | `BackHistoryPatch` + `HiddenTabSwipeSkipper.java`                          |
| Bouton « Follow » officiel après mise à jour         | Inviter discrètement l’utilisateur à suivre Feurstagram pour recevoir les annonces de nouvelles versions.                 | Oui         | `FollowPrompt.java`                                                        |
| Canal bêta et stable corrigés                        | Permettre à un utilisateur de recevoir la meilleure version autorisée entre les canaux stable et bêta.                    | Oui         | `UpdateChecker.java`                                                       |
| Installer les mises à jour sans navigateur           | Télécharger et installer les nouvelles versions depuis l’application avec la confirmation Android.                        | Oui         | `InstallPermissionPatch.kt`                                                |
| Bypass de signature Meta                             | Faire reconnaître les APK re-signés pour permettre les mises à jour locales et les liens profonds internes.               | Partiel     | Patch existant, mais sa forme doit être revue pour 53.78                   |

## Fonctionnalités nouvelles de 456.0.0.53.78

### 1. Unlock timer

**Objectif :** autoriser temporairement certaines distractions bloquées, avec une limite de temps choisie, sans devoir modifier durablement les réglages.

**Statut : Non implémenté.**

Le projet possède déjà des mécanismes proches :

- Focus temporaire dans `extensions/extension/src/main/java/com/feurstagram/extension/Focus.java`
- Planning dans `Settings.java`
- Vérrou permanent dans `Config.java`

Mais aucun système d'allowance quotidienne/hebdomadaire n'existe actuellement. Il faut ajouter :

1. `Timer.java`
   - états : idle, running, paused, skipped
   - préférence persistante pour le temps restant, la période, l'heure de début, le temps utilisé
   - recharge à minuit ou lundi si aucune session ne tourne
   - traitement au démarrage pour les sessions expirées pendant que l'application était fermée

2. `TimerSettings.java`
   - choix des surfaces à débloquer
   - choix 1h, 2h, 5h, 8h, 12h, 24h et durée personnalisée
   - période quotidienne/hebdomadaire
   - règles différentes sous le verrou permanent

3. `TimerPill.java`
   - pill ajoutée à chaque `Activity` Instagram
   - position initiale sous la barre d'état
   - déplacement libre avec conservation de la position
   - tap pour afficher Pause/Reprendre/Sauter

4. Fichiers à modifier
   - `Config.java` : chaque getter de surface doit demander `Timer.isSurfaceUnlocked(key)` avant de retourner le bloc
   - `Registry.java` : ajouter les réglages timer/export/présélections
   - `Settings.java` : ajouter « Unlock timer » dans Content ou Status
   - `Presets.java` et `HardcoreTest.java` : inclure les règles du timer dans l'export, les presets et le verrou
   - `Timer.java` doit appeler `RestartActivity` quand un changement démarre/expire

Ne pas réutiliser uniquement `Focus.java` : le Timer débloque temporairement, tandis que Focus masque temporairement.

### 2. Blocage indépendant de la télémétrie

**Objectif :** empêcher Instagram d’envoyer son suivi d’usage en arrière-plan tout en laissant fonctionner la connexion, les messages, les validations de sécurité et les contenus.

**Statut : Partiel.**

Le projet possède déjà les niveaux de confidentialité dans `Config.java` et les endpoints dans `Block.PRIVACY_TRACKING_PATHS` / `STRICT_PRIVACY_TRACKS`.

Il manque explicitement les analyseurs de la release 53.78 :

- Pigeon/Falco : `/pigeon_nest`
- `/logging_client_events`
- `/launcher/mobileconfiglogging/`
- `/news/log/`
- `/fbevents.js`

Implémentation conseillée :

1. Ajouter un toggle indépendant dans `Registry.java`, par exemple `block_telemetry`.
2. Ajouter `Config.isTelemetryBlocked()` avec une valeur par défaut sûre et persistée.
3. Dans `Block.java`, distinguer télémetrie, Ads et ghost mode dans `Reason`.
4. Ajouter les chemins au request hook de `Block.onRequest(...)`.
5. Dans `Block.java`, exclure ces chemins des règles qui exigeraient le verrou permanent.
6. Dans `Settings.java`, ajouter « Block telemetry » dans Privacy.
7. Ajouter des tests unitaires indépendants pour toutes les combinaisons Ads × Telemetry.

Important : ne pas retirer par erreur `/async_critical_notices/`, les vérifications de sécurité, la configuration, les messages et les médias.

### 3. Ghost mode

**Objectif :** éviter d’exposer certaines activités sociales à vos interlocuteurs : lecture des messages, frappe en cours et consultation des stories.

**Statut : Non implémenté.**

Ajouter trois toggles indépendants :

- `ghost_read_receipts`
- `ghost_typing_indicator`
- `ghost_story_views`

Fichiers à modifier :

- `Config.java`
- `Registry.java`
- `Settings.java`
- `Presets.java`
- `extensions/extension/src/test/java/com/feurstagram/extension/`

Ensuite, porter les trois hooks depuis les patchs 53.78 :

1. **Accusés lus**
   - trouver la méthode statique qui met une mutation `mark_thread_seen` dans la file
   - remplacer son corps par un retour immédiat
   - garder le chat local non lu
   - patcher via `privacy/GhostModePatch.kt`

2. **Typing**
   - trouver le `onTextChanged` du composeur
   - détecter les registres/input flags `0x800033` et `0x800013`
   - enregistrer le texte puis retourner avant l'émission de l'indicateur
   - ne pas empêcher la saisie elle-même

3. **Vues des stories**
   - dans `Block.onRequest(...)`, reconnaître `/api/v2/media/seen/?reel=`
   - annuler uniquement la requête concernée
   - ne pas toucher aux autres vues ou à la reprise des stories

Ces options doivent rester hors du verrou permanent selon la release 53.78.

### 4. Mode niveaux de gris

**Objectif :** rendre l’interface Instagram en noir et blanc sur l’écran, y compris les photos et vidéos, sans modifier les fichiers que vous enregistrez ou partagez.

**Statut : Non implémenté.**

Créer :

- `extensions/extension/src/main/java/com/feurstagram/extension/Grayscale.java`
- `patches/src/main/kotlin/com/feurstagram/patches/display/GrayscalePatch.kt`

Implémentation :

1. parcourir les racines réelles des fenêtres avec `WindowManagerGlobal`
2. appliquer sur le `Paint` du hardware layer une matrice de saturation zéro
3. attacher/détacher dynamiquement l'effet sans redémarrer Instagram
4. ajouter un chemin dédié aux joueurs vidéo qui forcent `getEnforceTextureView()`
5. laisser les fichiers sauvegardés ou partageés non modifiés

Le patch de lecture ne doit pas couvrir les SurfaceViews système de prévisualisation caméra ou les live streams.

Ajouter dans `Config.java` :

```java
public static boolean isGrayscaleEnabled() { return getBlocked("grayscale", false); }
```

Puis une ligne dans `Settings.java` sous Display and popups.

### 5. Masquer les commentaires

**Objectif :** retirer les contrôles et contenus liés aux commentaires pour diminuer l’incitation à la conversation sur les posts, Reels et stories.

**Statut : Non implémenté.**

Créer `Comments.java` et `ui/CommentsPatch.kt`.

Ajouter un toggle `block_comments` dans `Registry.java`, avec valeur false par défaut.

Cibles à vérifier sur Instagram 53.78 :

- barre d'actions des posts : masquer commentaires, compteur et éventuelle action
- Reels : remplacer l'état du comment control par l'état Instagram déjà utilisé pour les commentaires cachés
- stories : supprimer les flags et `story_comments` du reply-bar
- vueur de story : masquer le bouton commentaire
- Reels : masquer la barre « Add a comment… »
- requêtes de liste des commentaires : les annuler

Sous le verrou permanent : option lockable.

## Correctifs de 456.0.0.53.78

### Fix Ads dans Reels et Stories

**Objectif :** empêcher les publications sponsorisées d’apparaître dans les Reels et les stories même lorsque ces surfaces restent visibles.

**Statut : Partiel.**

Le code actuel bloque déjà :

- `/api/v1/ads/`
- `/feed/injected_reels_media`
- plusieurs réponses avec `Block.isAdMedia(...)`

Il manque au moins :

- vérification explicite du champ JSON `ad_media_items`
- indépendance entre `block_reels` et `block_ads`
- confirmation que `/feed/injected_reels_media` reste filtré même si Stories/Reels sont visibles

À ajouter dans :

- `Block.java` : état/thread-local pour `ad_media_items`
- `ResponseFilter.java` : cas de liste racine sponsorisée
- `NetworkBlockPatch.kt` : ancrage sur les champs 53.78
- `FeedItemFilterPatch.kt` : filtrage inline
- `JsonContentFilterTest.java` : test de `ad_media_items`
- `BlockTest.java` : test Ads × Reels

### Fix ouverture des réglages

**Objectif :** ouvrir les réglages de façon fiable depuis tous les boutons Feurstagram, y compris après une reconstruction ou un changement d’écran Instagram.

**Statut : Partiel.**

Le code actuel utilise `Settings.getActivityContext(view)` et un watcher pour la tab Home, mais il ne contient pas la résolution complète des fenêtres Android décrite dans la release 53.78.

Risques :

- vue pré-inflée ou détachée
- `BadTokenException`
- double ouverture
- longue pression perdue après reconstruction de l'Activity

À ajouter :

- une classe `Activities.java` pour mapper `WindowToken -> Activity`
- `Settings.show()` : utiliser le dernier `Activity` resumed, attendre une ou deux frames si nécessaire
- ignorer les appels tant qu'un dialogue est déjà ouvert
- réinstaller la longue pression du Home à chaque layout
- garder le fallback sur la première tab visible

Points actuels à modifier :

- `Settings.java`
- `HomeTabWatcher.java`
- `ProfileButton.java`
- `Onboarding.java`
- `DebugBridge.java`

### Fix « Every story unavailable »

**Objectif :** masquer les stories suggérées sans rendre toutes les stories normales indisponibles.

**Statut : À vérifier sur appareil.**

Le problème vient du hook sur le parser du Reel : si tous les modèles sont rendus nuls lorsque Stories sont bloquées, même les stories normales disparaissent.

À vérifier dans :

- `patches/src/main/kotlin/com/feurstagram/patches/shared/ReelModel.kt`
- `patches/src/main/kotlin/com/feurstagram/patches/network/SuggestedTrayEntriesPatch.kt`
- `patches/src/main/kotlin/com/feurstagram/patches/messages_stories/MessagesStoriesPatch.kt`
- `Block.java`

Correctif : remplacer le retour global `null` par une conversion qui ne rend nulle que l'entrée dont `reel_type` vaut une suggestion.

### Fix « Share externally »

**Objectif :** conserver la possibilité d’envoyer un contenu Instagram vers l’application Android choisie par l’utilisateur.

**Statut : À vérifier.**

Le bypass actuel peut encore être trop large : il renvoie true pour les allowlists et les scope checks.

À remplacer dans `SignatureCheckBypassPatch.kt` par un comportement différent :

1. conserver les clés Meta dans les trust checks existants
2. ajouter uniquement la signature de l'APK Feurstagram
3. ne pas rendre tous les providers certifiés
4. conserver la résolution des deep links

Le projet devra confirmer la nouvelle forme des classes sur Instagram 53.78 avant de signer l'APK.

### Fix Reels partagés sur le premier tap

**Objectif :** ouvrir directement un Reel reçu en lien, même avec les Reels bloqués, sans erreur au premier tap.

**Statut : À vérifier.**

Le cache Reel est nettoyé dans `CacheCleaner.java`. Le fix doit encore être porté :

- détecter l'ouverture d'un Reel partagé
- empêcher le flux `chaining` vide d'arriver avant `/clips/items/`
- attendre au maximum 2,5 secondes
- si `/clips/items/` arrive, continuer normalement
- si aucun résultat n'arrive, ne pas laisser Instagram afficher « Something went wrong »

Points à examiner :

- `CacheCleaner.java`
- `NetworkBlockPatch.kt`
- `ResponseFilter.java`
- patchs Instagram des chaînes Reels

## Fonctionnalités des versions 455.0.0.51.72 / 456.0.0.24.78

### Chargement natif des contenus cachés

**Objectif :** garder le comportement réseau normal d’Instagram tout en retirant le contenu seulement après sa réception.

**Statut : Oui.**

`NetworkBlockPatch.kt` conserve les requêtes natives et `ResponseFilter.java` les vide à l'arrivée pour les surfaces cachées.

À conserver :

- les réponses HTTP en erreur restent intactes
- les checkpoints restent intacts
- les avis de sécurité restent intacts
- les listes vides coupent la pagination pour éviter une boucle

### Requis de 455 : légende, Notes, Stories and Compose

**Objectif :** préserver les modifications de publication et adapter le blocage des Notes et des stories aux différentes versions de l’inbox Direct.

**Statut : Oui.**

Présent dans :

- `CaptionDraftPatch.kt`
- `NotesTrayPatch.kt`
- `MessagesStoriesPatch.kt`
- `MessagesStories.java`

À adapter pour 53.78 :

- l'action refresh de l'inbox a bougé dans un helper statique de `onCreateView`
- le camera panel a été remis dans `onTabChanged`
- le traitement du Home peut s'exécuter longtemps avant le check

### Profil, Threads et mises à jour de 456.0.0.24.78

**Objectif :** rendre les réglages accessibles depuis le profil, signaler les mises à jour et permettre de retirer le raccourci Threads.

**Statut : Oui.**

Présent dans :

- `ProfileButton.java`
- `Hiders.java`
- `UpdateChecker.java`
- `FollowPrompt.java`
- `SettingsEntryPointPatch.kt`

À vérifier après le passage à 53.78 :

- présence et forme de `profile_header_barcelona_app_switcher_button`
- fallback sur `profile_header_create_button`
- boutons pré-inflés ou conservés entre recreations
- statut de la bêta/stable

### Swipe sur les pages cachées

**Objectif :** empêcher les gestes horizontaux d’ouvrir une page que l’utilisateur a volontairement masquée.

**Statut : Oui.**

Présent dans :

- `BackHistoryPatch.kt`
- `HiddenTabSwipeSkipper.java`
- `MessagesStoriesPatch.kt`

Ce correctif doit être retesté avec le nouveau pager 53.78.

### Mutual followers

**Objectif :** continuer à afficher les comptes suivis en commun lorsque les suggestions sont filtrées.

**Statut : À vérifier.**

Le code possède le filtrage des suggestions générales. Vérifier que le filtre ne retire pas les suggestions qui sont livrées avec les mutual followers sur Instagram 456.

Fichiers à tester :

- `ResponseFilter.java`
- `JsonContentFilter.java`
- `Block.java`
- `JsonContentFilterTest.java`

## Ordre d'implémentation recommandé

1. Port de base Instagram 456.0.0.53.78 : fingerprint, build et rapport des patches.
2. Correctifs critiques : ouverture des réglages, ads Reels/Stories, story tray, partage externe, Reel partagé.
3. Nouvelles interfaces : commentaires, niveaux de gris, ghost mode, télémétrie indépendante.
4. Unlock timer : modèle central, UI, pill, verrou permanent, presets et tests.
5. Tests sur appareil : deux comptes pour ghost mode, Ads × Telemetry, commentaires, deep links, partages et sessions timer.

## Fichiers à créer dans la release suivante

```text
extensions/extension/src/main/java/com/feurstagram/extension/
  Activities.java
  Comments.java
  Ghost.java
  Grayscale.java
  Timer.java
  TimerPill.java
  TimerSettings.java
  SignatureTrust.java

patches/src/main/kotlin/com/feurstagram/patches/
  privacy/GhostModePatch.kt
  display/GrayscalePatch.kt
  ui/CommentsPatch.kt
```

Ces fichiers reprennent les espaces fonctionnels observés dans la source 53.78. Ils doivent être adaptés au style et aux conventions du code actuel, puis testés sur l'APK 53.78 avant toute publication.
