# Changelog

Tous les changements notables de Feurstagram sont documentés ici.

## [1.2.0-beta.1] - 2026-11-10 (early access)

Préversion publiée sur le canal bêta (`version-beta.json`), pas sur le canal stable.

### Ajoutés

- **Focus** : sessions de 15 minutes à 2 heures et créneaux hebdomadaires (jusqu’à 3) qui masquent un ensemble choisi de surfaces par-dessus les réglages. Une session ne peut être ni arrêtée ni raccourcie, seulement prolongée ; le profil et le planning sont figés tant que le focus tourne. La fin est mesurée sur l’horloge depuis le démarrage : avancer l’heure du téléphone ne l’arrête pas.
- **Presets** : quatre presets prêts à l’emploi (Messages et Stories seulement, Social sain, Fil propre, Confidentialité d’abord) et jusqu’à 8 presets personnels. Chaque application montre d’abord la liste exacte des changements.
- **Sauvegarde** : export de tous les réglages, du planning de focus et des presets (copie ou partage), import avec aperçu des changements. Le verrou permanent et un focus en cours restent appliqués.
- **Blocages plus fins** : « Suggested posts in the feed », « Suggested accounts in the story tray » et « Sponsored posts in the feed » se règlent séparément des suggestions et publicités ailleurs. Non réglés, ils suivent leur réglage parent.
- **Compatibilité** : page qui montre la version d’Instagram et si elle a été testée, les identifiants de vues disparus, les points d’entrée actifs et les hiders désactivés après erreur, avec un rapport copiable. Un toast prévient une fois quand Instagram passe à une version non testée.
- **Traçabilité** : l’APK embarque le commit git et sa date ; `scripts/release-check.sh` vérifie tout avant publication et produit l’empreinte SHA-256 et un manifeste de release.
- Tests unitaires sur une configuration simulée (verrou permanent, focus, presets, import, registre des réglages, cohérence de release) et CI GitHub Actions.

### Modifiés

- Les lignes verrouillées disent pourquoi (« Frozen by the permanent lock… », « Hidden by focus until 14:30… ») et l’expliquent au toucher.
- La confirmation du verrou permanent liste exactement ce qui sera figé ; un bandeau « Status » en tête des réglages rappelle le verrou, un focus en cours et les problèmes de compatibilité.
- Tous les identifiants de vues Instagram sont centralisés et mis en cache (la recherche par nom n’est plus refaite à chaque passe de layout).
- Les hiders de vues sont protégés : une erreur répétée désactive le hider concerné au lieu de risquer un crash d’Instagram.

### Corrigés

- Activer le verrou permanent avec des changements non validés les écrivait sans redémarrer l’app : ils ne s’appliquaient qu’au lancement suivant.

## [1.1.11] - 2026-11-10

### Ajoutés

- Bouton « What’s new in this version » dans la page Updates : les nouveautés de la version installée sont relisibles à tout moment, sans réseau (elles sont embarquées dans le binaire).
- `version.json` accepte un champ optionnel `sha256` (vérifié avant installation) et `apkUrlClone` pour les installations clone.

### Modifiés

- Aperçu des réglages regroupé par système : Content (Blocked surfaces, Home feed, Messages), Layout (Navigation bar, Landing page, Presets avec l’assistant), App (Privacy, Display and popups, Updates).
- Page « What’s new » d’une mise à jour disponible : Previous / Next pendant la lecture, puis Previous / Update sur la dernière page ; la page reste ouverte le temps d’accorder la permission d’installation.
- « Stories dans Messages » est désormais une option à activer (désactivée par défaut) : elle force la disposition à onglets d’Instagram, charge la page Home même quand l’app s’ouvre sur Messages, et rend la caméra story accessible depuis la boîte de réception.
- La version installée est lue depuis les constantes du binaire, plus depuis une préférence écrite avant la confirmation de l’installation.
- L’APK de mise à jour n’est téléchargée qu’en HTTPS.
- Le mode confidentialité ne bloque plus les chemins trop larges `/data/` et `/session/` ; `/logging/` et `/api/v1/stats/` sont de nouveau bloqués en permanence.

### Corrigés

- Questionnaire Interface setup : le bouton « Next question » restait inactif après la première réponse ; il se débloque dès qu’une réponse est choisie, « Previous question » revient en arrière, et les options sont affichées comme des lignes de réglage.
- Les stories réapparaissent dans Messages quand l’option est activée (les hooks de chargement de la page Home et de disposition avaient été neutralisés).
- Retour depuis les paramètres annule les toggles non validés sans redémarrer l’app pour rien ; un preset choisi après un toggle n’est plus écrasé par ce toggle à la validation ; les toggles validés passent par le verrou permanent.
- La détection du profil d’interface (Minimal / Compact / Familier / Personnalisé) correspond à ce que chaque profil applique ; le récapitulatif ne prétend plus masquer les stories.
- Vérification de mise à jour : avec « Early-access beta builds » activé et aucun manifeste bêta en ligne (404), la vérification échouait en silence ; elle retombe sur le manifeste stable. Le manifeste est demandé avec un paramètre anti-cache et le résultat de la comparaison est journalisé (`adb logcat -s FeurUpdate`).
- L’app ne se propose plus elle-même en mise à jour après une installation ; « What’s new » se déclenche sur un changement de version Feurstagram, pas seulement d’Instagram.

## [1.1.0] - 2026-11-10

### Ajoutés

- Historique des versions dans la page Updates.
- Navigation plus claire entre les sections de notes de release.
- Meilleure cohérence entre le paramétrage et les états réellement appliqués.

### Modifiés

- Les réglages reflètent désormais l’état réel de l’application au lieu de garder un bouton actif après une modification non validée.
- Le mécanisme de mise à jour a été renforcé pour mieux exposer les changements et les actions finales.
- Le fichier version.json et le changelog sont alignés sur les releases publiées.

### Corrigés

- Correction du bug où un switch restait coché sans avoir été appliqué.
- Nettoyage de la logique de versionnage et de publication des notes de release.

## [1.0.9] - 2026-11-10

### Ajoutés

- Section de personnalisation de l’interface dans les paramètres.
- Option explicite pour afficher les stories dans Messages sans passer par un mode spécial.
- Séparation claire des mises à jour stables et bêta dans le mécanisme de mise à jour.
- Page “What’s new” détaillée alimentée par le fichier version.json.

### Modifiés

- Le flux de mise à jour a été aligné sur un schéma de release lisible et réutilisable.
- La logique de personnalisation et d’affichage a été stabilisée pour les layouts Instagram variés.
- Les anciennes références obsolètes ont été nettoyées pour garder le code propre et cohérent.

### Corrigés

- Stabilisation du comportement des stories dans Messages, y compris la caméra et le viewer.
- Correction des problèmes de layout sur les grands écrans et des cas de navigation incohérents.
- Nettoyage des ressources et des noms obsolètes pour éviter les ambiguïtés dans la maintenance.

## [1.0.8] - 2026-xx-xx

### Ajoutés

- Personnalisation rapide de l’interface.
- Pages détaillées de nouveautés après mise à jour.
- Activation des préversions bêta dans les paramètres.
- Amélioration du mécanisme de mise à jour via version.json.
