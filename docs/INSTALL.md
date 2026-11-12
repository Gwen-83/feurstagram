# Installation Guide

## Option 1: Download a prebuilt APK

Go to the latest GitHub Release and download one of the APK files.

### Classic APK

Use this if you want Feurstagram to replace your current Instagram app.

### Clone APK

Use this if you want Feurstagram to be installed alongside the official Instagram app.

## Option 2: Build it yourself

If you prefer not to trust a prebuilt APK, follow the [build-from-source guide](BUILD_FROM_SOURCE.md).

## Recommended installation flow

1. Choose classic APK or clone APK.
2. Download the APK from the official GitHub Releases page.
3. Check the release notes for the supported Instagram version.
4. Install the APK on your Android device.
5. Log in through Instagram as usual.
6. Long-press the Home tab to open Feurstagram settings.
7. Report issues on GitHub if something does not work.

## Troubleshooting

### Android blocks the installation

Enable installation from unknown sources for your browser or file manager.

### The app does not install

Check whether you are installing the classic APK over an incompatible Instagram version.

If you want to keep official Instagram installed, use the clone APK instead.

### A feature is broken

Open Settings › App › **Diagnostics**: it says what does not work on your Instagram and
what to do. **Copy report** and paste it in an issue. Instagram updates may break
patches.

### Going back to an earlier version

Android refuses to install an older version over a newer one, so going back means
uninstalling first, which erases the settings and signs you out:

1. Settings › App › Backup › **Copy settings** (or Share), and keep the text.
2. Pick the version in Settings › Updates › **Version history**, or in
   [`release-history.json`](../release-history.json), which lists every published APK
   with its SHA-256. Check the file: `sha256sum feurstagram.apk`.
3. Uninstall, install the older APK, sign in.
4. Settings › App › Backup: paste and **Review and import**.

The release notes of each version say what can break and how to go back
(« Ce qui peut casser », « Revenir en arrière »).

### You lose app data after reinstalling

For builds you sign yourself, Android treats a different signing key as a different trusted installer. Reinstall with the same keystore to preserve existing app data, or uninstall the previous build first.
