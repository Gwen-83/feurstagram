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

The list is compiled into the app (`BuildConfig.TESTED_INSTAGRAM`, and
`BuildConfig.PARTIAL_INSTAGRAM` for the `partial` ones; `broken` entries are left out).
The Diagnostics page then tells users where their Instagram stands:

| In the app | From `compatibility.json` |
|---|---|
| **Tested** | `ok` |
| **Partially compatible** | `partial`: the page lists the features that are off |
| **Not tested** | not in the list, or `broken` |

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

When the new build loses view ids the previous reference build had, or its status gets
worse (`ok` → `partial`), the script prints a **MAJOR compatibility change** warning: say
it in the changelog under « Ce qui peut casser ». A unit test keeps `compatibility.json`
coherent (known statuses, missing ids that exist in `Ids.java`, a releasable reference
build).

After it passes, install the APK on a device and go through the screens below, then
write what you saw in the entry's `notes`.

1. Long-press Home: the settings open.
2. Home feed, Reels, Explore stay empty when blocked; stories load.
3. Messages: Notes hidden; with Stories in Messages on, the tray shows.
4. Settings › Diagnostics: no problem listed after using the app a minute.

## What the app checks by itself

Settings › App › **Diagnostics** shows, live:

- the Feurstagram version and the git commit it was built from;
- the Instagram version, and whether it is a tested build;
- every view id Instagram no longer has, with the feature it turns off;
- every patched entry point, as **Active** once Instagram has called it. The
  network hook must be called within 30 seconds of launch, or it is reported as
  not applied;
- every view hider that threw: it is switched off after 3 errors instead of
  crashing Instagram, and listed. **Restart to retry** brings it back;
- every hider that **refused** to act: before hiding a view, a hider checks it is
  not a container of the navigation bar. If Instagram moved the name onto a
  container, hiding it would blank the screen, so the hider leaves it alone and the
  page says so (safe mode);
- for each problem, **What to do**;
- the last changes applied (Done, presets, imports, focus, pause, permanent lock),
  with what the permanent lock refused.

A setting whose view is missing says so on its own row: « Not available on this
Instagram ». **Check again** looks every view name up again.

**Copy report** puts all of it on the clipboard as text, for an issue, with the
settings in force and the number of requests blocked by category.

When Instagram updates to a build the release was not tested with, or only partly,
the app says so once, with a toast pointing at this page.

## Known incompatibilities

| Instagram | Feature | Note |
|---|---|---|
| 451 | Create icon | Instagram has no Create tab: the toggle is greyed out. |
| 446 and later | Signature check | Different method shape, handled by the patch. |
| Builds without `isCurrentTab` | Story camera from Messages | The patch skips that part; the tray still works. |
