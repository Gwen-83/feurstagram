# Feurstagram pour iOS : faisabilité et plan d’action

## Verdict

**Oui, c’est faisable, mais pas comme sur Android.** Un Instagram modifié peut tourner sur iPhone et se mettre à jour, avec deux limites qu’aucun code ne lève :

- **Pas d’installation directe depuis un lien.** iOS n’installe que des apps signées par Apple ou par un certificat de développeur. L’utilisateur doit passer par un outil de sideload (SideStore, AltStore, TrollStore…), installé une fois.
- **Pas de mise à jour « en un clic » dans l’app comme avec `PackageInstaller`.** L’app peut détecter une nouvelle version et afficher les nouveautés, puis elle passe la main au sideloader, qui télécharge et installe l’IPA. C’est une à deux actions de plus que sur Android.

Le reste (blocage du feed, des Reels, des pubs, réglages, page « What’s new ») se reproduit, avec une technique différente.

---

## 1. Ce qui change par rapport à Android

| Sujet | Android (actuel) | iOS |
|---|---|---|
| Binaire de départ | APK publique (APKMirror) | IPA **chiffrée** par FairPlay : il faut une IPA déchiffrée (appareil jailbreaké ou source tierce) |
| Technique de patch | Patch du bytecode Dalvik (Morphe) + extension Java | Bibliothèque dynamique (`.dylib`) injectée dans l’IPA, qui intercepte les méthodes Objective-C/Swift à l’exécution (Theos/Logos, ElleKit) |
| Noms de classes | Obfusqués (`LX/…`), retrouvés par empreinte | En grande partie lisibles côté Objective-C (`IGMainFeedViewController`…), plus fragile côté Swift |
| Signature | Clé Feurstagram, installation par-dessus | Re-signature par le certificat de **l’utilisateur** (via le sideloader) |
| Distribution | APK sur R2 | IPA sur R2 + « source » SideStore/AltStore |
| Mise à jour | Téléchargement + `PackageInstaller` dans l’app | Détection dans l’app, installation par le sideloader |
| Notifications push | Fonctionnent | **Cassées** après re-signature (l’autorisation APNs est liée au compte Meta) |

### Effets secondaires connus d’une IPA re-signée

- Plus de notifications push (sauf jailbreak ou TrollStore, qui garde les droits d’origine).
- Les extensions (partage, widgets, service de notification) doivent être retirées ou re-signées.
- Le trousseau et les « App Groups » changent d’identifiant : connexion à refaire après installation.
- Avec un compte Apple gratuit : l’app expire **au bout de 7 jours** sans renouvellement, et 3 apps sideloadées maximum.

---

## 2. Les modes de distribution possibles

| Mode | Pour qui | Durée de vie | Mises à jour | Verdict |
|---|---|---|---|---|
| **SideStore** (compte Apple gratuit) | Tout le monde, iOS récent | 7 jours, renouvelés automatiquement sur l’appareil | Via la « source » SideStore, notification + un tap | **Cible principale** |
| **AltStore classique** | Tout le monde | 7 jours, renouvelés par un ordinateur sur le même Wi-Fi | Via la source AltStore | Alternative, moins pratique |
| **TrollStore** | iOS 14.0 à 16.6.1 et 17.0 uniquement | Permanente, notifications conservées | Lien d’installation direct (`apple-magnifier://install?url=…`) | **Meilleure expérience**, public limité |
| Compte développeur payant (99 $/an) | Proches, testeurs | 1 an | Manuelles | Limité à 100 appareils enregistrés |
| Certificat entreprise / « signing services » | — | Révoqué régulièrement | — | **À éviter** (viole les conditions Apple, certificats volés) |
| App Store / AltStore PAL (UE) | — | — | — | **Impossible** : Apple refuse une app modifiée d’un tiers (marque et code de Meta) |

**Recommandation :** publier une IPA unique, documenter SideStore comme voie principale et TrollStore pour les appareils compatibles.

---

## 3. Comment fonctionneraient les mises à jour

### Le tunnel visé

1. Au lancement, la dylib lit un manifeste iOS sur R2 (comme `version.json` aujourd’hui).
2. Si la version distante est plus récente, elle affiche la même page « Update available » / « Details » qu’Android.
3. Le bouton **Update** ouvre :
   - sous TrollStore : `apple-magnifier://install?url=<ipaUrl>`, installation immédiate ;
   - sinon : le lien de la source SideStore/AltStore, où l’utilisateur tape « Mettre à jour ».
4. Au redémarrage, la page « What’s new » s’affiche à partir des notes embarquées, comme sur Android.

### Fichiers à publier sur R2

- `feurstagram.ipa` : l’IPA injectée, non signée (le sideloader signe).
- `version-ios.json` : le manifeste lu par l’app.
- `altstore-source.json` : la source au format SideStore/AltStore (nom, icône, versions, URL, taille, notes). SideStore et AltStore la surveillent et notifient l’utilisateur tout seuls.

### Point d’attention sur `version.json`

**Ne pas ajouter de bloc iOS dans le `version.json` Android.** L’app Android lit les champs avec une recherche de texte (`indexOf("\"versionCode\"")`) : un second `versionCode` imbriqué pourrait être lu à la place du bon selon l’ordre des clés. Un fichier séparé `version-ios.json` évite tout risque et permet de publier les deux plateformes à des rythmes différents.

Format proposé :

```json
{
  "versionCode": 1,
  "versionName": "1.0.0-ios",
  "ipaUrl": "https://<r2>/feurstagram.ipa",
  "sha256": "<empreinte de l'IPA>",
  "minIOS": "15.0",
  "instagramVersion": "4xx.x.x",
  "sourceUrl": "https://<r2>/altstore-source.json",
  "releaseNotes": "# Feurstagram iOS 1.0.0\n..."
}
```

---

## 4. Plan d’action

### Phase 0 — Décision et cadre (quelques jours)

- [ ] Accepter les limites : pas de push sur SideStore, renouvellement 7 jours, mise à jour via le sideloader.
- [ ] Trancher le point juridique : distribuer une IPA d’Instagram modifiée revient à redistribuer le binaire de Meta (le même risque existe déjà pour l’APK). Option prudente : publier la dylib et un script d’injection, l’utilisateur fournit son IPA. Option simple : publier l’IPA comme la plupart des projets similaires.
- [ ] Étudier les tweaks Instagram iOS open source existants (par exemple SCInsta) : classes déjà identifiées, techniques de masquage, et **licence** avant toute réutilisation.

### Phase 1 — Chaîne d’outils et prototype (1 à 2 semaines)

- [ ] Installer Theos avec un SDK iOS. Un Mac n’est pas obligatoire : Theos fonctionne sous Linux, et la signature est faite par le sideloader.
- [ ] Obtenir une IPA déchiffrée de la version d’Instagram ciblée et la versionner dans `build/input/`, comme l’APKM aujourd’hui.
- [ ] Injecter une dylib minimale (outil type `cyan`/`pyzule`, ou `insert_dylib`), qui affiche une alerte au lancement.
- [ ] L’installer via SideStore sur un vrai iPhone et confirmer : lancement, connexion, absence de crash.
- [ ] Ajouter FLEX en développement pour explorer la hiérarchie de vues et les classes à l’exécution (l’équivalent du `DebugBridge`).

**Critère de sortie :** une IPA modifiée installée qui se lance et garde la session.

### Phase 2 — Parité fonctionnelle (3 à 6 semaines)

Par ordre de valeur :

1. [ ] **Blocage réseau** : intercepter le client HTTP d’Instagram (vérifier s’il passe par `NSURLSession` ou par sa propre pile C++, auquel cas il faut trouver la fonction d’envoi), puis réutiliser telles quelles les listes de chemins de `Block.java`.
2. [ ] **Masquage d’interface** : onglets de la barre du bas, Reels, Explore, stories, Notes, onglet Amis des Reels, en interceptant les contrôleurs de vue concernés.
3. [ ] **Filtrage du feed** : pubs et suggestions dans la réponse JSON du timeline (l’équivalent de `FeedItemFilterPatch`).
4. [ ] **Page d’ouverture** et ordre de la barre.
5. [ ] **Réglages** : écran natif UIKit ouvert par un appui long sur l’onglet Accueil, avec les mêmes catégories que sur Android (Content, Layout, App), stockés dans `NSUserDefaults` sous les mêmes clés.
6. [ ] **Verrou permanent** et presets : porter la logique de `Config.java` à l’identique, idéalement en la décrivant dans un fichier de règles partagé pour éviter deux implémentations qui divergent.
7. [ ] Stories dans Messages : à la fin, c’est la fonctionnalité la plus fragile.

### Phase 3 — Mises à jour (1 semaine)

- [ ] Vérification au lancement et au retour au premier plan, lecture de `version-ios.json` avec paramètre anti-cache.
- [ ] Pages « Update available », « Details », « What’s new » avec notes embarquées, reprises du design Android.
- [ ] Détection de TrollStore (droits de l’app) pour choisir le bouton d’installation directe, sinon ouverture de la source.
- [ ] Page Réglages › Updates : version installée, « What’s new », « Check for updates », lien vers la source.
- [ ] Rappel discret quand la signature expire bientôt (SideStore gratuit), si l’information est lisible depuis le profil embarqué.

### Phase 4 — Pipeline de publication (quelques jours)

- [ ] Script `build-ios.sh`, symétrique de `build.sh` : compilation de la dylib, injection dans l’IPA, retrait des extensions, calcul du SHA-256.
- [ ] Génération automatique de `version-ios.json` et `altstore-source.json` depuis une seule source de vérité (version, notes).
- [ ] Ajouter une section iOS à `docs/UPDATE_RELEASE_CHECKLIST.md`.
- [ ] Ordre de publication identique à Android : IPA d’abord, puis manifeste, puis source.

### Phase 5 — Documentation et bêta (2 semaines)

- [ ] Guide d’installation : SideStore pas à pas, TrollStore, ajout de la source.
- [ ] Bêta fermée avec quelques testeurs sur des iOS différents (16, 17, 18, 26).
- [ ] FAQ : expiration à 7 jours, absence de notifications, reconnexion après mise à jour.

### Maintenance continue

- Chaque nouvelle version d’Instagram iOS peut renommer des classes Swift : prévoir une vérification par mise à jour Instagram, comme aujourd’hui avec les empreintes Morphe.
- Ne cibler qu’une version d’Instagram à la fois, notée dans `instagramVersion`.

---

## 5. Risques

| Risque | Probabilité | Impact | Parade |
|---|---|---|---|
| Apple ferme une faille de SideStore/AltStore | Moyenne | Plus d’installation possible pour les nouveaux | Suivre les projets, garder TrollStore et compte payant en secours |
| Meta détecte les apps re-signées et bloque les comptes | Faible à moyenne | Élevé | Ne pas modifier les requêtes d’authentification, rester proche du trafic normal |
| Pile réseau d’Instagram iOS non interceptable simplement | Moyenne | Blocage du feed incomplet | Se rabattre sur le masquage d’interface et le filtrage des réponses |
| Notifications cassées rebutent les utilisateurs | Élevée | Moyen | L’annoncer clairement, mettre TrollStore en avant quand c’est possible |
| Plainte de Meta pour redistribution | Faible | Élevé | Option « dylib seule + script », pas de marque Instagram dans le nom |

---

## 6. Estimation globale

Environ **2 à 3 mois** à temps partiel pour une première version utilisable avec blocage, réglages et mises à jour via SideStore. Le prototype de la phase 1 (deux semaines) suffit à confirmer ou infirmer la faisabilité sur votre propre iPhone avant d’investir davantage.
