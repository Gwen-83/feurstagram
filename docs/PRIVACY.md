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

By default Instagram's requests are left as they are: the feed, stories, Explore, Reels,
suggestion and ad requests still go out, and the surfaces you hide are emptied **after**
their response arrives (only successful responses; HTTP errors, checkpoints and security
notices keep Instagram's own handling). Logging, "seen" receipts, statistics, uploads and
commerce requests are sent natively. Hidden content therefore still uses mobile data. No
fake views, interactions or periodic traffic are generated.

Only what you opt into cancels requests:

| Level | Setting | What it blocks |
|---|---|---|
| 1 | default | nothing: hidden surfaces are filtered on arrival |
| 2 | Privacy mode | logging, telemetry, metrics, tracking, attribution, statistics and shopping paths |
| 3 | Very strict privacy | also Meta client events, performance logging, uploads to Meta and "seen" receipts |
| – | Instagram promotions | `qp/batch_fetch/` ("Boost this post"…) |

Levels 2 and 3 make the app look less like stock Instagram: a client that never reports
what it showed stands out. Use them at your own risk for your account.
`/async_critical_notices/` (security and account notices) is never blocked.

Settings › Privacy › **What is blocked** lists these paths and counts, since Instagram
started, the responses hidden and the requests blocked per category.

The same card counts **tracking-like requests let through**: requests whose path looks
like tracking (`logging`, `telemetry`, `metrics`…) and that no list caught. A few of
their paths are shown, numeric ids masked. They are how tracking that moved to a new
endpoint shows up; the Diagnostics report includes them.

The lists themselves are at the top of `Block.java`.

## Third parties

Feurstagram is not affiliated with Instagram, Meta, Facebook, or any third party.

## Recommendation

If you do not want to trust a prebuilt APK, build Feurstagram yourself from source.
