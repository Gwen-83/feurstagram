# Compatibility with Instagram versions

Feurstagram patches a specific Instagram build. Most patches find their target by
stable strings and shapes rather than obfuscated names, so a new Instagram usually
only needs a rebuild, but each new build has to be checked.

## The list of tested builds

[`compatibility.json`](../compatibility.json) is the single list. Each entry records
an Instagram version, the Feurstagram version checked against it, the date, the view
ids that were missing and a status:

| Status | Meaning |
|---|---|
| `ok` | Every patch applies and every view id exists. |
| `partial` | Every patch applies, some non-critical view ids are gone: the features behind them are off. |
| `broken` | A patch fails or a critical view id (tab bar, Home tab) is gone. Do not release. |

The list is compiled into the app (`BuildConfig.TESTED_INSTAGRAM`). The
Compatibility page then tells users whether their Instagram is one of these builds.

Current reference build: **Instagram 454.0.0.54.77**, status `ok`, all 14 patches.

## Checking a new Instagram build

```bash
scripts/release-check.sh build/input/instagram_<version>.apkm
```

The script merges the bundle if needed, reads the Instagram version, checks every
view name of `Ids.java` against the APK's resources, adds or updates the entry in
`compatibility.json`, runs the unit tests, builds `build/release/feurstagram.apk`,
checks that every default patch applied, verifies the signature and writes a release
manifest. It never touches the published `./feurstagram.apk`.

After it passes, install the APK on a device and go through the screens below, then
write what you saw in the entry's `notes`.

1. Long-press Home: the settings open.
2. Home feed, Reels, Explore stay empty when blocked; stories load.
3. Messages: Notes hidden; with Stories in Messages on, the tray shows.
4. Settings › Compatibility: no problem listed after using the app a minute.

## What the app checks by itself

Settings › App › **Compatibility** shows, live:

- the Feurstagram version and the git commit it was built from;
- the Instagram version, and whether it is a tested build;
- every view id Instagram no longer has, with the feature it turns off;
- every patched entry point, as **Active** once Instagram has called it. The
  network hook must be called within 30 seconds of launch, or it is reported as
  not applied;
- every view hider that threw: it is switched off after 3 errors instead of
  crashing Instagram, and listed.

**Copy report** puts all of it on the clipboard as text, for an issue.

When Instagram updates to a build the release was not tested with, the app says so
once, with a toast pointing at this page.

## Known incompatibilities

| Instagram | Feature | Note |
|---|---|---|
| 451 | Create icon | Instagram has no Create tab: the toggle is greyed out. |
| 446 and later | Signature check | Different method shape, handled by the patch. |
| Builds without `isCurrentTab` | Story camera from Messages | The patch skips that part; the tray still works. |
