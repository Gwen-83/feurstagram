1. Sécurité & confidentialité
   Renforcer le blocage des trackers tiers, des SDK publicitaires et des appels de télémétrie non nécessaires.
   Mettre en place une liste bloquée de domaines et endpoints connus pour les publicités, analytics, attribution et fingerprinting, avec un mode “Très strict” qui coupe encore plus de flux réseau sans casser les fonctions essentielles.
   Vérifier toutes les dépendances et chemins réseau internes pour détecter les appels de suivi encore présents après le patching.
   Ajouter une politique de confidentialité explicite dans l’app : afficher quelles données sont filtrées, quelles clés sont stockées localement et quelles permissions restent strictement nécessaires.
   Réduire la surface d’exposition en ne conservant dans SharedPreferences que les réglages utilisateur essentiels, sans stocker de données sensibles ou de jetons externes.
   Séparer clairement les données de debug et de diagnostic des données utilisateur : les traces de réseau doivent être désactivées par défaut et ne jamais être envoyées hors de l’app sans consentement explicite.
   Prévoir une vérification automatisée des appels réseau avant chaque release pour s’assurer qu’aucun tracker ou SDK non autorisé n’a été réintroduit.
   Mettre en place un “mode confidentialité” dédié, distinct du mode visuel, afin que sa logique de blocage réseau soit indépendante des réglages d’interface et ne soit jamais désactivée par accident.
2. Mises à jour / OTA
   Ajouter un signal clair “mise à jour disponible” dans l’app lors du lancement, avec un message précis indiquant si la nouvelle version est stable ou beta et ce qu’elle apporte.
   Mettre en place un historique des versions téléchargeables dans le JSON, avec la date de publication, le type de build, la cible compatible et le lien de téléchargement associé.
   Vérifier la signature du .apk avant installation, puis valider son package et sa version attendue avant de lancer le flux d’installation.
   Ajouter une vérification d’intégrité du fichier téléchargé avant installation, par checksum ou hash, pour éviter les APK corrompus ou altérés.
   Prévoir un comportement explicite en cas d’échec réseau, d’APK incomplet ou d’erreur de signature : message clair, aucune installation partielle, retour automatique au canal stable.
3. Expérience utilisateur
   Ajouter un menu “Mode rapide” : “Par défaut / Minimal / Plus strict / Personnalisé”, avec un résumé immédiat de ce que chaque mode change dans l’interface et le blocage de contenu.
   Mettre en place un aperçu visuel de ce que chaque mode bloque, par exemple une liste synthétique de “réseaux, feed, reels, suggestions, publicités, nav bar”.
   Ajouter des descriptions courtes pour chaque option afin que l’utilisateur comprenne immédiatement les effets et les limites de chaque profil.
   Simplifier l’interface pour les utilisateurs novices en regroupant les réglages avancés sous un sous-menu dédié et en gardant les options essentielles visibles en premier.
   Prévoir une confirmation explicite lors de l’application d’un profil complet, avec un message du type “ce profil va masquer X, Y et Z, voulez-vous continuer ?”.
4. Contrôle des modes
   Limiter encore les modes disponibles à un ensemble bien documenté et stable, afin de garder une compatibilité claire entre les versions et éviter les configurations incohérentes.
   Ajouter une détection automatique si la configuration actuelle sort des presets connus, avec un message explicite : “Mode personnalisé activé”.
   Empêcher les réglages incohérents entre eux en verrouillant les combinaisons incompatibles ou en les signalant visuellement avant validation.
   Prévoir une fonction de restauration rapide à un profil connu si l’utilisateur a modifié trop de réglages ou si une configuration a cassé le bon fonctionnement de l’app.
5. Stabilité de l’app
   Ajouter un journal interne de debug plus lisible pour les erreurs de blocage réseau, avec un niveau de détail configurable pour les diagnostics sans exposer trop de données sensibles.
   Vérifier la réouverture automatique après chaque changement de paramètre, notamment après un changement de mode, de landing page ou de blocage réseau.
   Gérer les cas où Instagram ne redémarre pas après update ou changement de configuration, en ajoutant un fallback de relance explicite et un message d’état humain.
   Ajouter un fallback si l’APK téléchargé ne correspond pas à la version attendue, pour éviter d’installer un mauvais build ou d’ouvrir un flux d’installation incohérent.
   Prévoir un mécanisme de “rollback” ou de restauration de la version précédente si l’installation d’une mise à jour échoue ou casse une fonction essentielle.
6. Qualité de vie / maintenance
   Ajouter un bouton “Test de compatibilité” ou “Vérifier si le build actuel est stable”, avec le résultat affiché de manière claire : compatible, partiellement compatible, ou incompatible.
   Préparer un fichier de release complet : version, notes, checksum, lien apk, date de publication et canal de diffusion (stable / beta).
   Ajouter un changelog plus lisible côté app et côté site, avec sections claires, résumé rapide et détails techniques optionnels.
   Centraliser les règles de versionnement et de publication dans une seule procédure de release pour éviter les écarts entre le JSON, le build et le code embarqué.
7. Site de téléchargement
   Ajouter un bouton “Télécharger la dernière version” bien visible, au-dessus du contenu et dans la page principale du site.
   Ajouter une section “Changelog” qui affiche les notes détaillées par version, avec pagination ou sections claires si le texte est long.
   Afficher la dernière version et la date de publication de manière visible, sans ambiguïté entre stable et beta.
   Ajouter une vérification de checksum pour éviter les téléchargements non fiables et permettre à l’utilisateur de vérifier l’intégrité du fichier qu’il télécharge.
   Prévoir une séparation explicite entre la version stable et la version beta sur le site, avec des badges visuels et des filtres par canal.
