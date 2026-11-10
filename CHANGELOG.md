# Changelog

Tous les changements notables de Feurstagram sont documentés ici.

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
- Stabilisation du comportement des stories dans Messages et des écrans de paramètres.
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
