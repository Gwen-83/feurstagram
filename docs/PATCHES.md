# Patchs : ce qu’ils font et comment les maintenir

Chaque patch (`patches/src/main/kotlin/…`) modifie le bytecode ou les ressources d’Instagram
pour appeler du code de l’extension (`extensions/extension/src/main/java/…`). Le patch ne
contient presque aucune logique : il trouve un point d’entrée et y branche un appel. Toute la
décision (bloquer, masquer, laisser passer) vit dans l’extension, où elle se teste en unitaire.

Quand Instagram change, c’est donc presque toujours la **recherche du point d’entrée** qui
casse, pas la logique. Ce document dit, pour chaque patch, sur quoi il s’appuie et comment
le voir casser.

## Comment un patch casse

| Symptôme | Où le voir | Cause probable |
|---|---|---|
| Le build échoue sur un patch | `scripts/release-check.sh`, étape 4 | L’ancre (chaîne, signature, nom stable) a disparu de l’APK |
| Le patch s’applique mais ne fait rien | Settings › Diagnostics : « Never called since launch » ou « Not used yet » qui ne passe jamais à « Active » | L’ancre existe encore mais n’est plus sur le chemin réellement exécuté |
| Une vue n’est plus masquée | Diagnostics : « Instagram no longer has the view … » | Un nom de `Ids.java` a disparu |
| Une vue n’est pas masquée « par sécurité » | Diagnostics : « Not applied: this view now holds the navigation bar » | Le nom existe mais désigne maintenant un conteneur ; le hider refuse de vider l’écran |
| Un hider s’arrête après des erreurs | Diagnostics : « Turned off after repeated errors » | La structure de l’écran a changé ; `Health.guard` l’a coupé après 3 exceptions |

Le rapport copiable de Diagnostics contient tout cela, plus les réglages en vigueur, les
requêtes bloquées par catégorie et les derniers changements appliqués. C’est la première
chose à demander dans une issue.

## Les patchs

Colonne « Diagnostics » : le libellé sous lequel le patch apparaît dans la page (via
`Health.Hook`). Un patch sans libellé ne se signale pas à l’exécution ; on le vérifie au build.

| Patch | Appelle | Ancre (ce qui doit rester stable) | Diagnostics |
|---|---|---|---|
| Settings entry point | `Settings.installHomeTabWatcher` | Construction de la barre d’onglets, nom de vue `tab_bar` | Settings entry point (attendu au lancement) |
| Content response filtering | `ResponseFilter.onResponse/onBody/onComplete/onError`, `Block.throwIfBlocked` (blocages opt-in) | `TigonServiceLayer` (nom stable) ; le dispatcher de callbacks Tigon, trouvé par ses chaînes `RequestCallbackDispatcher.interceptors/.callback`, puis ses méthodes qui appellent `onResponseStarted`, `onComplete`, `onFailed` ; le constructeur de réponse `(String, List, int, int)` dont le premier int est le statut HTTP | Network requests, Content response filter (attendus au lancement) |
| Feed item filtering | `Block.replaceFeedItemType`, `onMediaField`, `filterFeedMedia` | Le parseur JSON des unités du fil (lecture du nom de champ avant son dispatch) | Feed ads and suggestions filter, Sponsored post detection |
| Suggested accounts in the story tray | `Block.filterTrayEntry` | `ReelResponseItem` / `ReelResponseItemIntf` et le champ JSON `reel_type` (voir `shared/ReelModel.kt`) | Suggested stories filter |
| Limit feed to following profiles | `LimitFeed.setFollowingHeader` | La requête du fil d’accueil | Following-only feed |
| Notes tray | `Hiders.onListUpdate`, `Hiders.useComposeInbox` | Les mises à jour de liste de l’inbox Direct et le choix de l’écran Compose | Inbox list (Notes, Stories in Messages) |
| Stories in Messages (+ assets) | `MessagesStories.*` | Le contrôleur du plateau de stories et l’inbox Direct | Inbox list (Notes, Stories in Messages) |
| Hidden Home in Back history | `Hiders.backHistoryDepth` | L’historique des onglets du bouton Retour | Back from the first tab |
| Popup hiding | `Toasts.shouldSuppress` | `Toast.show` | Popup hiding |
| Force SDR display | `Display.setColorMode` | `Window.setColorMode(int)`, API Android (aucun nom Instagram) | Colour mode |
| Preserve post caption | méthode ajoutée au brouillon | Le collecteur de légende du brouillon de post | — |
| Signature check bypass | — (réécriture) | La liste blanche des empreintes de clé Meta | — (sans lui, l’app refuse de démarrer) |
| Restart relay | `RestartActivity` | Déclaration d’activité dans le manifeste | — |
| Install-packages permission | — | Manifeste | — |
| Clone | — | Nom de package et libellé (patch optionnel) | — |
| Debug bridge | `DebugBridge.install` | Builds de développement uniquement (`./build.sh … --debug`) | — |

## Maintenir

- **Un nom de vue** : tous sont dans `Ids.java`, avec la fonctionnalité et le réglage qui en
  dépendent. Le script de release les vérifie contre l’APK ; l’app les vérifie au lancement
  et la ligne du réglage concerné l’indique (« Not available on this Instagram »).
- **Une surface masquée qui réapparaît** : sa réponse arrive mais n’est plus vidée. Avec un
  build de debug et `TRACE`, `FeurResponse` logue chaque réponse suivie avec `removed=` et les
  clés racine (`keys=`) : une liste renommée se voit là, elle s’ajoute à
  `JsonContentFilter.contentField`.
- **Le bouton FeurStagram du profil** (`ProfileButton`, installé avec les hiders par le patch
  Settings entry point) : Instagram construit les boutons de l’en-tête du profil en code, sans
  layout. Le bouton se place à côté du raccourci Threads (`profile_header_barcelona_app_switcher_button`,
  « barcelona » est le nom de code de Threads), à défaut du bouton « + »
  (`profile_header_create_button`), dans le même conteneur. Si l’ancre disparaît, Diagnostics
  le signale et le long-press sur Home reste l’entrée des réglages. Le point rouge lit
  l’update mémorisée par `UpdateChecker` (`update_pending_*`).
- **Un endpoint** : les listes sont en tête de `Block.java`. N’ajouter qu’un chemin présent
  dans l’APK (les chaînes du dex suffisent à le vérifier) et assez spécifique pour ne pas
  attraper un écran de contenu ; `BlockTest` vérifie que Messages, profils, recherche et
  publication restent joignables avec tout bloqué.
- **Un patch qui ne s’applique plus** : relancer `scripts/release-check.sh` sur l’APK
  concerné, lire `build/release/build.log`, puis chercher l’ancre décrite dans l’en-tête
  du fichier du patch. Les patchs évitent les noms obfusqués : ils cherchent des chaînes,
  des signatures ou des noms de framework.
- **Nouvelle fonctionnalité incertaine** : l’ajouter à `Registry.EXPERIMENTAL`. La page de
  réglages la marque « Experimental » ; la retirer de la liste est une ligne de changelog.
