# Audit de sécurité / risques de fuite / blocage publicitaire

## Résumé exécutif

Le projet contient une base de code qui vise explicitement à masquer certains contenus Instagram (feed, stories, reels, suggestions, pubs) en patchant des appels réseau et des vues internes. Le point le plus sérieux n’est pas un exfiltration passive de données dans le build standard, mais plusieurs failles de conception / sécurité qui deviennent critiques si le binaire est construit en mode debug, installé avec un certificat différent, ou si la chaîne de mise à jour est compromise.

Les principaux risques sont :

- un pont de debug exporté, accessible localement depuis le système et potentiellement depuis n’importe quelle app si le build est activé ;
- un mécanisme d’installation d’APK directement dans l’application, avec permission d’installation et sans vérification robuste de signature ;
- un contournement explicite de la vérification de signature Meta/Instagram ;
- des filtres publicitaires et de tracking basés sur des listes de chemins / tokens connus, donc incomplets et facilement contournables par de nouveaux formats ;
- des variables et états de configuration stockés localement sans chiffrement, exposés si le terminal est rooté / débbugeable.

## 1) Pont ADB de debug exporté et accessible

### Problème

Le code injecte un BroadcastReceiver exporté et expose un ensemble complet de commandes de test et de manipulation du UI / settings : GET, SET, DUMP, NAV, TREE, CLICK, TOUCH, FIELDS, UPDATE, RESET, etc.

Cette fonctionnalité est explicitement conçue pour être pilotée par ADB et exposée à tout appelant capable d’envoyer un broadcast.

### Preuves dans le code

- Le patch de debug force l’application en mode debuggable : [patches/src/main/kotlin/com/feurstagram/patches/debug/DebugBridgePatch.kt](patches/src/main/kotlin/com/feurstagram/patches/debug/DebugBridgePatch.kt)
- Le commentaire dit explicitement : “any app on the device could send those broadcasts.” : [patches/src/main/kotlin/com/feurstagram/patches/debug/DebugBridgePatch.kt](patches/src/main/kotlin/com/feurstagram/patches/debug/DebugBridgePatch.kt#L31-L40)
- L’install du receiver est fait avec un registerReceiver exporté et le commentaire dit clairement que cela doit être réservé au debug : [extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java](extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java#L101-L123)
- Les actions permettent la lecture de toutes les préférences, l’inspection complète de l’arbre de vue, et même le déclenchement de clics/touches : [extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java](extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java#L132-L166) et [extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java](extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java#L323-L438)

### Risque

Ce mécanisme n’est pas une simple aide de dev : il donne accès à:

- l’état exact des préférences stockées ;
- la hiérarchie de vues et les ids de tous les écrans ;
- la possibilité d’enclencher des actions dans l’interface ;
- la lecture de l’état interne du comportement de blocage.

Si l’application est compilée avec ce patch activé, cela équivaut à un canal d’attaque local de très haut niveau. Un autre app ou un shell non autorisé peut potentiellement déverrouiller ou reconfigurer la logique de blocage, ou manipuler l’UI sans interaction utilisateur.

### Gravité

Critique si debug activé, modérée si laissé désactivé dans un build de release.

---

## 2) Installation directe d’APK avec permission REQUEST_INSTALL_PACKAGES

### Problème

Le projet déclare explicitement la permission d’installation d’APK et le code de mise à jour s’en sert pour installer une version téléchargée en interne.

### Preuves dans le code

- Patch de permission : [patches/src/main/kotlin/com/feurstagram/patches/update/InstallPermissionPatch.kt](patches/src/main/kotlin/com/feurstagram/patches/update/InstallPermissionPatch.kt)
- La description dit qu’il faut “download and install a new release directly instead of opening the browser.” : [patches/src/main/kotlin/com/feurstagram/patches/update/InstallPermissionPatch.kt](patches/src/main/kotlin/com/feurstagram/patches/update/InstallPermissionPatch.kt#L8-L19)
- Le code de mise à jour télécharge un APK depuis GitHub et l’installe via PackageInstaller : [extensions/extension/src/main/java/com/feurstagram/extension/UpdateChecker.java](extensions/extension/src/main/java/com/feurstagram/extension/UpdateChecker.java#L60-L72) et [extensions/extension/src/main/java/com/feurstagram/extension/UpdateChecker.java](extensions/extension/src/main/java/com/feurstagram/extension/UpdateChecker.java#L988-L1038)

### Risque

Cela transforme l’application en canal d’installation de code tiers. Si la source de mise à jour est détournée, si la réponse GitHub est modifiée, ou si un attaquant peut pousser un faux binaire, l’application a la capacité de l’installer en arrière-plan. Sans vérification forte de chaîne de confiance, vérification de signature, et pinning de certificat, le mécanisme est sensible à la manipulation.

### Gravité

Élevée.

---

## 3) Contournement explicite de la vérification de signature APK

### Problème

Le patch de signature force les contrôles de confiance Meta/Instagram à retourner “true” pour qu’un APK re-signé soit traité comme un build officiel.

### Preuves dans le code

- Le patch remplace le corps de la méthode pour retourner true : [patches/src/main/kotlin/com/feurstagram/patches/signature/SignatureCheckBypassPatch.kt](patches/src/main/kotlin/com/feurstagram/patches/signature/SignatureCheckBypassPatch.kt#L23-L45)
- La description dit explicitement : “Forces Instagram's signing-certificate trust checks to always pass” : [patches/src/main/kotlin/com/feurstagram/patches/signature/SignatureCheckBypassPatch.kt](patches/src/main/kotlin/com/feurstagram/patches/signature/SignatureCheckBypassPatch.kt#L47-L87)

### Risque

Cela casse l’intégrité de la chaîne de confiance du binaire. L’application peut accepter un build re-signé comme s’il était officiel, ce qui ouvre la porte à des clones / APK modifiés / potentiellement malveillants, et à des comportements de navigation / deep-link non fiables.

### Gravité

Élevée pour l’intégrité du système, même si l’objectif est de “contourner” une vérification de sécurité du logiciel original.

---

## 4) Stockage local des préférences sans chiffrement / protection supplémentaire

### Problème

Les réglages sont stockés dans SharedPreferences “feurstagram_prefs” avec MODE_PRIVATE. C’est un stockage local, donc lisible depuis le profil de l’application, mais pas chiffré. Sur un appareil rooté, dans un environnement de debug, ou via un outil de collecte de données système, cette zone peut être lue.

### Preuves dans le code

- Le store est clairement nommé : [extensions/extension/src/main/java/com/feurstagram/extension/Config.java](extensions/extension/src/main/java/com/feurstagram/extension/Config.java#L9-L18) et [extensions/extension/src/main/java/com/feurstagram/extension/Config.java](extensions/extension/src/main/java/com/feurstagram/extension/Config.java#L44-L49)
- Le debug bridge expose DUMP et GET sur ce même store : [extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java](extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java#L145-L180) et [extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java](extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java#L238-L261)

### Risque

Ce stockage contient la vue de l’utilisateur sur sa configuration et les préférences du mod. Ce n’est pas un secret bancaire, mais cela permet de déduire les habitudes / les choix de blocage / les réglages “hardcore” etc. La compréhension est plus forte quand le debug bridge ou un environnement rooté est disponible.

### Gravité

Moyenne à élevée selon le contexte de menace.

---

## 5) Blocage publicitaire et de tracking : heuristique, incomplet et facilement contournable

### Problème

La logique de blocage des pubs s’appuie sur des listes connues de chemins URL et de tokens JSON, pas sur une analyse complète des réponses. Le code admet lui-même qu’il faut découvrir les nouveaux endpoints via logs de debug.

### Preuves dans le code

- Le blocage est fait au niveau réseau sur des chemins connus, avec une liste “ADS” et des tokens “AD_FEED_UNITS” : [extensions/extension/src/main/java/com/feurstagram/extension/Block.java](extensions/extension/src/main/java/com/feurstagram/extension/Block.java#L38-L84)
- Le patch de réseau appelle le blocage juste après le chargement de l’URI : [patches/src/main/kotlin/com/feurstagram/patches/network/NetworkBlockPatch.kt](patches/src/main/kotlin/com/feurstagram/patches/network/NetworkBlockPatch.kt#L19-L62)
- Le commentaire dit explicitement : “how a surface that started arriving over a new endpoint gets found.” : [extensions/extension/src/main/java/com/feurstagram/extension/Block.java](extensions/extension/src/main/java/com/feurstagram/extension/Block.java#L92-L110)

### Risque

C’est un blocage de type allowlist/denylist connus. Les risques sont :

- de nouvelles ad endpoints qui ne sont pas dans la liste passent ;
- de nouveaux formats de media sponsorisé avec un nom de field différent passent ;
- de nouvelles requêtes de tracking / sales / commerce peuvent échapper si elles n’utilisent pas les patterns connus ;
- un blocage partiel sur les feed-item types laisse des “publicités” ou des éléments sponsorisés passer lors des prochains changements Instagram.

### Gravité

Moyenne à élevée pour la protection de la vie privée et la qualité du blocage.

---

## 6) Le code dit lui-même qu’une pub ou un tracking peut encore “arriver sur un nouveau endpoint”

### Problème

Le projet est clairement construit comme un patch de “découverte / blocage via heuristiques”, ce qui signifie qu’il ne garantit pas un blocage complet des contenus sponsorisés ou tracking. C’est précisément le type de mécanisme qui se casse dès qu’Instagram change ses endpoints ou ses JSON.

### Evidence

- “debug builds only … how a surface that started arriving over a new endpoint gets found” : [extensions/extension/src/main/java/com/feurstagram/extension/Block.java](extensions/extension/src/main/java/com/feurstagram/extension/Block.java#L92-L110)
- “new unit starts … the way to tell a patch that no longer runs from one whose unit list is out of date” : [extensions/extension/src/main/java/com/feurstagram/extension/Block.java](extensions/extension/src/main/java/com/feurstagram/extension/Block.java#L146-L165)

### Risque

Le système ne fournit pas un blocage robustement exhaustif ; il est donc idéalement un filtre “best effort” et non une garantie de confidentialité. Les utilisateurs peuvent croire qu’ils sont à l’abri de la publicité / du tracking alors qu’une partie continue de circuler.

### Gravité

Moyenne.

---

## 7) Risques d’exécution de code, d’automatisation et d’instrumentation du UI

### Problème

Le debug bridge permet pas seulement de lire, mais aussi d’automatiser le UI via click/touch sur n’importe quelle vue, et de parcourir les champs privés d’objets du layout.

### Evidences

- CALLBACKS de “click”, “touch”, “fields”, “tree” : [extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java](extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java#L318-L438)
- Le commentaire dit explicitement qu’il peut parcourir la fenêtre de l’application : [extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java](extensions/extension/src/main/java/com/feurstagram/extension/DebugBridge.java#L291-L321)

### Risque

C’est un puissant outil d’instrumentation côté app, utilisable pour des interactions non voulues, des actions automatisées, ou une inspection très profonde des objets de l’UI. Sans garde-fou, cela augmente le risque de fuite d’information sur l’état de l’interface et des données affichées.

### Gravité

Élevée si activé.

---

## 8) Points à corriger dans une version “production sûre”

1. Définir un garde-fou strict sur le bridge de debug : impossible en production, désactivation totale, ou compilation bloquée derrière un flag impossible à activer en release.
2. Ne pas exposer de BroadcastReceiver exporté. Utiliser RECEIVER_NOT_EXPORTED ou une protection de permission signature-level si vraiment nécessaire.
3. Supprimer REQUEST_INSTALL_PACKAGES de la permission de production, ou ne l’utiliser qu’avec vérification de signature du binaire téléchargé et pinning HTTPS.
4. Vérifier la signature du paquet téléchargé avant installation, et ne pas installer un APK sans validation explicite de l’éditeur / hash / cert.
5. Ne pas réécrire les contrôles de signature Meta/Instagram ; si une modif de compatibilité est nécessaire, la faire dans un mécanisme isolé et auditée, avec sécurité explicite.
6. Traiter le blocage publicitaire comme un “best effort” et ne pas le présenter comme un blocage complet de traçage / ad-tech.
7. Minimiser les données utilisateur dans les logs et désactiver toute sortie de debug par défaut.

## Conclusion

Le code ne montre pas une fuite générale de données personnelles “automatique” dans le flux normal de l’application, mais il expose plusieurs vecteurs de risque sérieux :

- un debug bridge potentiellement catastrophique si activé ;
- une installation d’APK dans l’application sans chaîne de confiance forte ;
- des contournements de signature qui cassent l’intégrité du paquet ;
- un blocage de pub/track basé sur des listes heuristiques qui ne protège pas de manière exhaustive.

En clair : c’est au moins une menace de sécurité et de confidentialité si le build n’est pas strictement verrouillé, et un risque de publicité / tracking incomplet dans le cas nominal.
