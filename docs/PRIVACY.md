# Privacy

Feurstagram is designed to remove distracting and intrusive parts of Instagram.

## Data collection

Feurstagram itself does not collect analytics, credentials, personal data, or usage data.

Two things are kept **on the phone only**, never sent anywhere:

- how many times Instagram was opened at each hour of the day (24 counters), so the
  Focus page can suggest a window around the hour you open it most;
- the last 15 changes you applied in the settings, shown in Diagnostics.

Clearing the app's data erases both.

The GitHub Pages site does not load third-party analytics scripts.

## Credentials

Feurstagram does not collect, store, proxy, or transmit Instagram usernames, passwords, or session tokens.

Authentication is handled by Instagram inside the app.

## Network behavior

Feurstagram may block or modify some Instagram app behavior depending on the active patches.

Settings › Privacy › **What is blocked** lists every blocked path, by level, and how many
requests each category blocked since Instagram started:

| Level | Setting | What it adds |
|---|---|---|
| 1 | always | analytics, "seen" receipts, commerce, and the content you chose to hide |
| 2 | Privacy mode | telemetry, metrics, tracking and attribution paths |
| 3 | Very strict privacy | Meta client events, performance logging (may cost Instagram some performance data) |

The same card counts **tracking-like requests let through**: requests whose path looks
like tracking (`logging`, `telemetry`, `metrics`…) and that no list caught. A few of
their paths are shown, numeric ids masked. They are how tracking that moved to a new
endpoint shows up; the Diagnostics report includes them.

The lists themselves are at the top of `Block.java`.

## Third parties

Feurstagram is not affiliated with Instagram, Meta, Facebook, or any third party.

## Recommendation

If you do not want to trust a prebuilt APK, build Feurstagram yourself from source.
