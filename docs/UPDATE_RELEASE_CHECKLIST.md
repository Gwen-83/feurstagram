# Checklist de publication pour une version détectée automatiquement

Ce document décrit tout ce qu’il faut faire pour qu’une nouvelle version Feurstagram soit correctement détectée à distance par le flux de mise à jour basé sur `version.json`.

## 0) Clarifier la terminologie : “APK”, “build complet” et “release”

Il faut distinguer clairement 2 artefacts différents :

- le build complet patché de l’application, qui est le vrai APK final de Feurstagram utilisé pour tester / installer / livrer la version modifiée ;
- la build Gradle de type `assembleRelease`, qui produit un APK Java/Android de release, mais pas forcément le paquet complet patché final du projet.

### Quand on dit “faire l’APK”

Dans le contexte de ce projet, “faire l’APK” signifie généralement la commande complète du pipeline patché :

```bash
./gradlew :patches:compileKotlin :extensions:extension:compileDebugJavaWithJavac -x lint && ./build.sh build/input/instagram_454_0_0_54_77.apkm
```

Cela produit le vrai fichier final de l’application :

```bash
feurstagram.apk
```

### Quand on dit “release”

Le mot “release” désigne la build Gradle de publication, typiquement :

```bash
./gradlew :extensions:extension:assembleRelease --console=plain
```

Cela produit un APK de type release, par exemple :

```bash
extensions/extension/build/outputs/apk/release/extension-release-unsigned.apk
```

### Règle simple

- “APK complet / build final / patché” = la vraie application Feurstagram finale du projet.
- “release” = build de publication technique Android, unsigned ou signée selon le cas.

Si un ordre dit “fais l’APK”, il faut utiliser la commande complète patchée. Si on dit “fais la release”, il faut utiliser la build `assembleRelease`.

---

## 0) Tout vérifier en une commande

```bash
scripts/release-check.sh build/input/instagram_<version>.apkm --write-version-json
```

Le script vérifie la version d’Instagram et ses identifiants de vues, met à jour `compatibility.json`, lance les tests unitaires (dont la cohérence `version.json` / notes embarquées / CHANGELOG), construit `build/release/feurstagram.apk`, vérifie que tous les patches s’appliquent et la signature, puis écrit `feurstagram.apk.sha256` et `release-manifest.json` (versions, commit git, empreintes, certificat). Avec `--write-version-json`, il reporte le SHA-256 dans `version.json`.

Pour une préversion (nom en `-beta.N`), ajouter `--beta` : le script vérifie `version-beta.json` au lieu de `version.json` et produit `feurstagram-beta.apk`, à uploader sous ce nom pour ne jamais écraser l’APK stable. Seuls les utilisateurs ayant activé « Early-access beta builds » la voient. Le `versionCode` d’une bêta doit dépasser celui de la stable, et la stable suivante doit dépasser celui de la bêta.

Avec `--write-version-json`, il ajoute aussi l’artefact à `release-history.json` (version, canal, Instagram, SHA-256, commit, date) : c’est l’historique fiable des APK publiés, celui qu’on suit pour revenir en arrière. Si des identifiants de vues disparaissent par rapport à la version d’Instagram précédente, ou si le statut se dégrade, il affiche « MAJOR compatibility change » : le reporter dans le changelog sous « Ce qui peut casser ».

Il s’arrête sur « NOT releasable » au moindre échec. Committer avant de lancer le script pour que le build soit traçable (le commit est inscrit dans l’APK et dans le manifeste). Voir aussi [COMPATIBILITY.md](COMPATIBILITY.md).

Les étapes ci-dessous restent la référence de ce que le script vérifie.

---

## 1) Mettre à jour la version du build

La version de l’APK et la version installée côté app doivent correspondre à la version qui sera publiée.

### À modifier dans le code

Dans `extensions/extension/src/main/java/com/feurstagram/extension/UpdateChecker.java` :

- `CURRENT_CUSTOM_VERSION_CODE`
- `CURRENT_CUSTOM_VERSION_NAME`
- `CURRENT_CUSTOM_RELEASE_NOTES` : le même texte Markdown que `releaseNotes` dans `version.json` (c’est ce que montrent l’écran « What’s new » après la mise à jour et le bouton « What’s new in this version » de la page Updates)

Exemple :

```java
private static final int CURRENT_CUSTOM_VERSION_CODE = 4;
private static final String CURRENT_CUSTOM_VERSION_NAME = "1.0.3";
```

Important :

- `versionCode` doit être un entier strictement croissant à chaque release.
- `versionName` doit refléter la version publique visible pour l’utilisateur.
- ne jamais laisser une ancienne valeur figée (comme `3` / `1.0.2`) dans le code d’une nouvelle version.

---

## 2) Recompiler l’APK avec les bons identifiants de version

Une fois le code modifié, il faut reconstruire l’APK complète.

Commande typique :

```bash
./build.sh build/input/instagram_454_0_0_54_77.apkm
```

Ou, si besoin en mode continu:

```bash
java -jar tools/morphe-desktop-2.1.1-all.jar patch -p patches/build/libs/patches-1.0.0.mpp -f -r build/patch-report.json -o feurstagram.apk --continue-on-error build/merged/instagram_454_0_0_54_77.apk
```

Vérifier ensuite que le binaire nouvellement généré est bien présent :

```bash
ls -lh feurstagram.apk
```

---

## 3) Mettre à jour `version.json`

Le fichier `version.json` doit refléter exactement la version livrée.

Format attendu :

```json
{
  "versionCode": 4,
  "versionName": "1.0.3",
  "apkUrl": "https://<ton-domaine>/feurstagram.apk",
  "apkUrlClone": "https://<ton-domaine>/feurstagram-clone.apk",
  "sha256": "<empreinte SHA-256 hexadécimale de feurstagram.apk>",
  "releaseNotes": "Version 1.0.3 : message de release"
}
```

### Champs obligatoires

- `versionCode` : entier, doit être supérieur à la précédente version
- `versionName` : chaîne publique, exemple `"1.0.3"`
- `apkUrl` : URL complète de l’APK téléchargée, **en HTTPS** (une URL `http://` est ignorée : l’app propose alors la page des releases au lieu d’installer)
- `releaseNotes` : texte affiché dans l’écran de mise à jour

### Champs optionnels

- `sha256` : empreinte SHA-256 (64 caractères hexadécimaux) de l’APK pointée par `apkUrl`. Si présente, l’app vérifie le fichier téléchargé avant de le passer à l’installateur et abandonne en cas d’écart. À générer avec :

  ```bash
  sha256sum feurstagram.apk
  ```

- `apkUrlClone` : URL (HTTPS) de l’APK construite avec le patch `Clone`. Une installation clone (autre nom de package) ne peut pas être mise à jour avec l’APK standard ; sans ce champ, elle ne propose pas d’installation directe.
- `minSupportedVersionCode` : le plus ancien `versionCode` encore supporté. Une installation plus ancienne voit « Update required » et un message qui explique que sa version ne suit plus Instagram, au lieu d’un simple « Update available ». À ne renseigner que si les anciennes versions sont réellement cassées (changement côté serveurs Instagram, patch devenu dangereux).

Important :

- `apkUrl` doit pointer vers l’APK publique qui est réellement en ligne
- le fichier JSON doit être hébergé sur le même domaine ou un domaine accessible
- le JSON ne doit pas contenir de format invalide JSON (virgules, guillemets, encodage UTF-8 correct)

---

## 4) Vérifier que le JSON est réellement accessible

Le flux de mise à jour appelle cette URL :

```java
private static final String STABLE_UPDATE_JSON_URL = "https://pub-8fc93b304f734838871d16cf8dfe2dc5.r2.dev/version.json";
```

Il faut donc tester directement la ressource distante :

```bash
curl -I https://pub-8fc93b304f734838871d16cf8dfe2dc5.r2.dev/version.json
curl https://pub-8fc93b304f734838871d16cf8dfe2dc5.r2.dev/version.json
```

Contrôles :

- HTTP 200 OK
- réponse JSON valide
- pas d’erreur 403 / 404 / 500
- contenu correct et cohérent avec la version publiée

Le site de téléchargement (`render-site`) lit ce même fichier depuis le navigateur : la version, le lien et les notes affichés suivent le bucket sans rien redéployer. Il faut pour cela une règle CORS sur le bucket (R2 → bucket → Settings → CORS policy) :

```json
[{ "AllowedOrigins": ["*"], "AllowedMethods": ["GET", "HEAD"], "AllowedHeaders": ["*"], "MaxAgeSeconds": 3600 }]
```

```bash
curl -sI -H "Origin: https://example.com" https://pub-8fc93b304f734838871d16cf8dfe2dc5.r2.dev/version.json | grep -i access-control-allow-origin
```

---

## 5) Vérifier que l’APK est bien accessible

La clé `apkUrl` du JSON doit pointer vers une URL qui retourne bien le fichier APK.

Exemple :

```bash
curl -I https://pub-8fc93b304f734838871d16cf8dfe2dc5.r2.dev/feurstagram.apk
```

Contrôles :

- HTTP 200 OK
- `Content-Type` compatible APK / application/octet-stream
- le fichier est bien téléchargeable
- la taille correspond à la version livrée

---

## 6) Vérifier la logique de comparaison côté app

Le code de détection lit le JSON puis compare les valeurs suivantes :

- `versionCode` distant
- `versionCode` installé
- `versionName` distant
- `versionName` installé

Le cœur est dans `UpdateChecker.run()`.

La logique attendue est :

```java
if (versionCode > installed) {
    // update available
}
```

### Règle importante

Le `versionCode` installé ne doit pas rester figé à une ancienne valeur. Si le build courant est `1.0.3` et `versionCode = 4`, alors la constante mise en cache / de référence doit refléter cela.

Sinon, l’app croira à tort qu’une mise à jour est disponible.

---

## 7) La version installée est celle du binaire, pas une préférence

L’app ne stocke plus la version installée dans les `SharedPreferences`. Les deux constantes `CURRENT_CUSTOM_VERSION_CODE` / `CURRENT_CUSTOM_VERSION_NAME` compilées dans `UpdateChecker` sont la seule source de vérité :

- la comparaison « mise à jour disponible » se fait contre `CURRENT_CUSTOM_VERSION_CODE` ;
- l’écran « What’s new » se déclenche quand `CURRENT_CUSTOM_VERSION_NAME` change par rapport à la dernière version vue (clé `last_seen_version`), et seulement si `version.json` décrit encore cette version.

Conséquence : oublier d’incrémenter les constantes avant de construire l’APK fait que la nouvelle build se propose elle-même en mise à jour. C’est le point 1 de cette checklist.

---

## 8) Vérifier le comportement après installation

Une fois l’APK installée sur un appareil :

1. lancer Instagram
2. ouvrir les paramètres Feurstagram via long appui sur l’icône d’accueil
3. vérifier l’état de la mise à jour automatique
4. observer si un écran de mise à jour apparaît ou non selon le JSON distant

Cas attendus :

- si le JSON pointe vers une version plus récente, l’application propose la mise à jour
- si la version du JSON correspond à la version installée, l’application ne doit pas proposer de mise à jour

---

## 9) Vérifier le flux complet de mise à jour

Le flux complet inclut :

1. téléchargement du JSON distant
2. extraction de `versionCode`, `versionName`, `apkUrl`, `releaseNotes`
3. comparaison avec la version installée
4. affichage d’un écran “Update available”
5. téléchargement du fichier APK
6. staging via `PackageInstaller`
7. confirmation Android pour installation

Il est prudent de tester un cas de mise à jour réelle avec une version plus récente que celle installée, puis un cas à jour pour s’assurer qu’aucune fausse alerte n’apparaît.

---

## 10) Checklist finale avant publication

Avant de dire qu’une version est “prête” :

- [ ] `scripts/release-check.sh` termine sur « Releasable »
- [ ] aucun « MAJOR compatibility change » non expliqué dans le changelog
- [ ] les notes suivent `.github/RELEASE_TEMPLATE.md` : « Ce qui change », « Ce qui peut casser », « Revenir en arrière »
- [ ] `release-history.json` contient la nouvelle version (commité avec `version.json`)
- [ ] `CURRENT_CUSTOM_VERSION_CODE` a été incrémenté
- [ ] `CURRENT_CUSTOM_VERSION_NAME` a été mis à jour
- [ ] `CURRENT_CUSTOM_RELEASE_NOTES` contient les mêmes notes que `releaseNotes` de `version.json`
- [ ] le code a été recompilé
- [ ] l’APK générée est bien la nouvelle version
- [ ] `version.json` a été modifié avec les mêmes valeurs
- [ ] `apkUrl` pointe vers la bonne APK publique, en HTTPS
- [ ] `sha256` (si renseigné) correspond à l’APK réellement en ligne
- [ ] le JSON est accessible via HTTP 200
- [ ] l’APK est accessible via HTTP 200
- [ ] le JSON est bien encodé UTF-8 et valide JSON
- [ ] la comparaison de versions est cohérente
- [ ] le test “version déjà installée” ne déclenche pas d’alerte
- [ ] le test “version plus récente distante” déclenche bien l’alerte

---

## 11) Bonnes pratiques recommandées

- incrémenter `versionCode` à chaque release
- ne jamais réutiliser un ancien `versionCode`
- ne jamais laisser une ancienne valeur de version installée codée en dur
- garder `version.json` et `apkUrl` synchronisés avec la vraie release
- vérifier l’URL distante sur un vrai terminal avant publication
- tester le flux de mise à jour sur au moins un appareil réel avant de considérer la publication stable

---

## 12) Résumé compact

Pour qu’une mise à jour soit détectée à distance, il faut que toutes ces pièces soient alignées :

- le code de la version courante
- le fichier APK produit
- le JSON distant
- l’URL de téléchargement
- la logique d’égal / supérieur de comparaison
- la version installée mémorisée côté app

Sans cette cohérence, l’application peut soit ne pas détecter la mise à jour, soit la détecter à tort.
