package com.feurstagram.extension;

import android.app.Dialog;
import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.Set;
import java.util.Collections;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Checks GitHub for a newer Feurstagram release and, if found, shows what changed
 * and installs it in place — no browser required.
 *
 * The flow is three screens: a full-screen "update available" page carrying the
 * release's own notes, a full-screen progress page while the APK downloads and is
 * staged, and then Android's own install confirmation. Neither of ours is a popup
 * — an update is a task, not an interruption.
 *
 * The download is done here rather than handed to the system
 * {@code DownloadManager} so its progress can be shown in the page and cancelled;
 * it lives on a background thread tied to the application context, so leaving the
 * page (back gesture included) does not stop it — it carries on behind an ongoing
 * notification that mirrors the same progress and offers the same Cancel. Staging
 * goes through {@link PackageInstaller}. Anything that goes wrong falls back to
 * opening the release page.
 */
public final class UpdateChecker implements Runnable {

    private static final String REPO = "Gwen-83/feurstagram";
    private static final String STABLE_UPDATE_JSON_URL = "https://pub-8fc93b304f734838871d16cf8dfe2dc5.r2.dev/version.json";
    private static final String BETA_UPDATE_JSON_URL = "https://pub-8fc93b304f734838871d16cf8dfe2dc5.r2.dev/version-beta.json";
    private static final String RELEASES_PAGE = "https://github.com/" + REPO + "/releases";
    private static final String RELEASES_API = "https://api.github.com/repos/" + REPO + "/releases";
    private static final String USER_AGENT = "Feurstagram-UpdateCheck";

    /**
     * The Feurstagram release this build is. The build constants are the only
     * truth about what is installed: a preference written before the install was
     * confirmed used to say the update was already in, and a build updated any
     * other way kept offering itself (issue: "Update available" to the version
     * already running).
     */
    static final int CURRENT_CUSTOM_VERSION_CODE = 14;
    static final String CURRENT_CUSTOM_VERSION_NAME = "1.2.0-beta.1";

    /**
     * What this release changed, as shown by "What's new" after the update and by
     * the Updates page at any time. Embedded so it needs no network and always
     * describes the build that is running; keep it identical to the
     * {@code releaseNotes} of version.json, which older installs see in their
     * "Update available" page.
     */
    static final String CURRENT_CUSTOM_RELEASE_NOTES =
            "# Feurstagram 1.2.0-beta.1 (early access)\n"
            + "\n"
            + "Version de test, proposée uniquement aux personnes qui ont activé « Early-access beta builds ». Si quelque chose ne va pas : Settings › Compatibility › Copy report, et envoie le rapport.\n"
            + "\n"
            + "## Focus\n"
            + "- Nouvelle section Focus : une session de 15 minutes à 2 heures masque Home feed, Explore, Reels, suggestions, pubs et le bouton de notifications par-dessus tes réglages.\n"
            + "- Une session ne peut être ni arrêtée ni raccourcie, seulement prolongée.\n"
            + "- Planning hebdomadaire : jusqu’à 3 créneaux (tous les jours, semaine ou week-end, avec heures de début et de fin, y compris de nuit).\n"
            + "- Tu choisis ce que le focus masque ; ce choix et le planning sont figés pendant qu’il tourne.\n"
            + "\n"
            + "## Presets et sauvegarde\n"
            + "- Quatre presets prêts à l’emploi : Messages et Stories seulement, Social sain, Fil propre, Confidentialité d’abord.\n"
            + "- Jusqu’à 8 presets personnels : enregistre tes réglages actuels sous un nom et réapplique-les plus tard.\n"
            + "- Avant chaque application, la liste exacte des changements s’affiche.\n"
            + "- Backup : copie ou partage de tous tes réglages, et import avec aperçu (par exemple vers un autre téléphone).\n"
            + "\n"
            + "## Blocages plus fins\n"
            + "- Les suggestions du fil, les comptes suggérés dans le plateau de stories et les publicités du fil se règlent séparément.\n"
            + "- Blocked surfaces est rangé par endroit : Feed, Stories, Reels et Explore, Messages, ailleurs.\n"
            + "\n"
            + "## Verrou permanent\n"
            + "- Chaque réglage verrouillé dit pourquoi : verrou permanent ou focus en cours, avec l’heure de fin.\n"
            + "- La confirmation du verrou liste exactement ce qui sera figé.\n"
            + "- Correction : activer le verrou avec des changements en attente redémarre maintenant l’app pour les appliquer.\n"
            + "\n"
            + "## Compatibilité\n"
            + "- Nouvelle page Compatibility : version d’Instagram, fonctions actives, éléments disparus de l’interface, avec un rapport à copier.\n"
            + "- Un message prévient une fois quand Instagram passe à une version non testée.\n"
            + "- Une partie de l’interface qu’Instagram aurait modifiée est désactivée proprement au lieu de faire planter l’app.";

    /** Action prefix for the per-session PackageInstaller status callback. */
    private static final String INSTALL_ACTION = "com.feurstagram.extension.INSTALL_STATUS";

    /** Where the download lands (app-specific external dir, no permission needed). */
    private static final String UPDATE_FILE_NAME = "feurstagram-update.apk";

    private static boolean launchWatcherInstalled;
    private static final AtomicBoolean automaticCheckRunning = new AtomicBoolean();
    private static WeakReference<Activity> foregroundActivity = new WeakReference<>(null);
    private static WeakReference<Dialog> availablePrompt = new WeakReference<>(null);
    private static boolean whatsNewChecked;

    /**
     * One update at a time, process-wide. Without this a second run can create a
     * second installer session, and Android then queues a second confirmation
     * dialog behind the first — which is what made an install look like it failed
     * right after succeeding.
     */
    private static volatile boolean updateInFlight;

    private final Context context;
    /** Manual checks always run and report the outcome (up-to-date / failure). */
    private final boolean manual;

    private UpdateChecker(Context context, boolean manual) {
        this.context = context;
        this.manual = manual;
    }

    /** Install launch observation once, including returns to a still-running app. */
    public static void check(Context context) {
        if (!(context instanceof Activity) || launchWatcherInstalled) return;
        Activity activity = (Activity) context;
        launchWatcherInstalled = true;
        foregroundActivity = new WeakReference<>(activity);
        activity.getApplication().registerActivityLifecycleCallbacks(new LaunchWatcher(activity));
        checkAutomatically(activity);
    }

    private static void checkAutomatically(Activity activity) {
        if (!Config.isAutoUpdateEnabled() || !automaticCheckRunning.compareAndSet(false, true)) return;
        if (DebugBridge.isNetworkTraceEnabled()) Log.i("FeurUpdate", "automatic check started");
        new Thread(new UpdateChecker(activity, false), "FeurStagram-update-check").start();
    }

    private static final class LaunchWatcher implements Application.ActivityLifecycleCallbacks {
        private final Set<Activity> started = Collections.newSetFromMap(new WeakHashMap<>());
        private boolean foreground = true;
        private boolean checkOnResume;

        LaunchWatcher(Activity initial) {
            // The tab-bar hook may run before or after the first onStart. A set
            // avoids counting that same activity twice in either ordering.
            started.add(initial);
        }

        @Override public void onActivityStarted(Activity activity) {
            if (!foreground && started.isEmpty()) {
                foreground = true;
                checkOnResume = true;
            }
            started.add(activity);
        }

        @Override public void onActivityResumed(Activity activity) {
            foregroundActivity = new WeakReference<>(activity);
            if (checkOnResume) {
                checkOnResume = false;
                checkAutomatically(activity);
            }
        }

        @Override public void onActivityPaused(Activity activity) {
            if (foregroundActivity.get() == activity) foregroundActivity.clear();
        }

        @Override public void onActivityStopped(Activity activity) {
            started.remove(activity);
            if (started.isEmpty() && !activity.isChangingConfigurations()) foreground = false;
        }

        @Override public void onActivityDestroyed(Activity activity) { started.remove(activity); }
        @Override public void onActivityCreated(Activity activity, Bundle state) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    }

    /**
     * Run an on-demand check (from the settings menu), regardless of the
     * auto-update toggle or whether a check already ran this process. Always
     * tells the user the result.
     */
    public static void checkNow(Context context) {
        if (context == null) return;
        Toast.makeText(context, "Checking for updates…", Toast.LENGTH_SHORT).show();
        new Thread(new UpdateChecker(context, true)).start();
    }

    private static String currentUpdateJsonUrl() {
        return Config.isBetaUpdatesEnabled() ? BETA_UPDATE_JSON_URL : STABLE_UPDATE_JSON_URL;
    }

    private static boolean hasUsableReleaseMetadata(String body) {
        return body != null && !body.trim().isEmpty()
                && extractCustomVersionCode(body) > 0
                && extractCustomVersionName(body) != null;
    }

    /**
     * Only an APK served over HTTPS is downloaded and handed to the installer:
     * the URL comes from the remote manifest, and a plaintext one could be
     * swapped on the way. The manifest URLs themselves are constants.
     */
    static boolean isTrustedApkUrl(String url) {
        if (url == null) return false;
        String value = url.trim();
        if (!value.regionMatches(true, 0, "https://", 0, 8)) return false;
        try {
            URL parsed = new URL(value);
            String host = parsed.getHost();
            return host != null && !host.isEmpty() && parsed.getUserInfo() == null;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * The APK this build downloads: the plain {@code apkUrl}, or {@code apkUrlClone}
     * for a side-by-side clone (a different package name, which the plain APK
     * cannot update). A clone with no clone asset gets the release page instead.
     * Null when the URL is missing or not trusted.
     */
    static String apkUrlFor(String json, boolean clone) {
        String url = clone ? stringField(json, "\"apkUrlClone\"", 0) : extractCustomApkUrl(json);
        return isTrustedApkUrl(url) ? url.trim() : null;
    }

    /** Optional SHA-256 of the APK (hex), checked after the download when present. */
    static String extractCustomSha256(String json) {
        String value = stringField(json, "\"sha256\"", 0);
        if (value == null) return null;
        value = value.trim().toLowerCase(Locale.ROOT);
        return value.matches("[0-9a-f]{64}") ? value : null;
    }

    /**
     * The manifest: the beta one when beta builds are allowed, else the stable
     * one. A beta manifest that is missing (404: no beta is out), unreachable or
     * unusable falls back to the stable one rather than failing the whole check,
     * which used to leave "Early-access beta builds" users without any update.
     */
    private static String fetchUpdateJson() throws Exception {
        String preferred = currentUpdateJsonUrl();
        if (STABLE_UPDATE_JSON_URL.equals(preferred)) return fetch(preferred);
        try {
            String body = fetch(preferred);
            if (hasUsableReleaseMetadata(body)) return body;
        } catch (Exception beta) {
            Log.i(LOG_TAG, "beta manifest unavailable, using stable: " + beta);
        }
        return fetch(STABLE_UPDATE_JSON_URL);
    }

    /** Logcat tag of the update flow: {@code adb logcat -s FeurUpdate}. */
    private static final String LOG_TAG = "FeurUpdate";

    @Override
    public void run() {
        Handler ui = new Handler(Looper.getMainLooper());
        try {
            String body = fetchUpdateJson();

            String versionName = extractCustomVersionName(body);
            int versionCode = extractCustomVersionCode(body);
            String apkUrl = apkUrlFor(body, isCloneBuild());
            String sha256 = extractCustomSha256(body);
            String notes = extractCustomReleaseNotes(body);
            if (versionName == null || versionCode <= 0) {
                Log.w(LOG_TAG, "manifest unusable: " + (body == null ? "null" : body.substring(0, Math.min(120, body.length()))));
                if (manual) ui.post(() -> toast("Update check failed"));
                return;
            }
            Log.i(LOG_TAG, "remote " + versionName + " (" + versionCode + "), installed "
                    + CURRENT_CUSTOM_VERSION_NAME + " (" + CURRENT_CUSTOM_VERSION_CODE + ")"
                    + (apkUrl == null ? ", no installable asset" : ""));

            if (versionCode > CURRENT_CUSTOM_VERSION_CODE) {
                ui.post(() -> {
                    Context target = manual ? context : foregroundActivity.get();
                    if (target instanceof Activity
                            && !((Activity) target).isFinishing() && !((Activity) target).isDestroyed()) {
                        showPrompt(target, new Release(versionName, notes, apkUrl, -1L, sha256),
                                CURRENT_CUSTOM_VERSION_NAME);
                    }
                });
            } else if (manual) {
                final String remote = versionName;
                ui.post(() -> toast("FeurStagram is up to date (" + CURRENT_CUSTOM_VERSION_NAME
                        + ", server offers " + remote + ")"));
            }
        } catch (Throwable t) {
            Log.w(LOG_TAG, "update check failed", t);
            if (manual) ui.post(() -> toast("Update check failed: " + t.getClass().getSimpleName()));
        } finally {
            if (!manual) {
                automaticCheckRunning.set(false);
                if (DebugBridge.isNetworkTraceEnabled()) Log.i("FeurUpdate", "automatic check finished");
            }
        }
    }

    private static String fetch(String url) throws Exception {
        String fresh = url + (url.indexOf('?') < 0 ? "?" : "&") + "t=" + System.currentTimeMillis();
        HttpURLConnection connection = (HttpURLConnection) new URL(fresh).openConnection();
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setUseCaches(false);
        connection.setRequestProperty("Cache-Control", "no-cache");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(10000);
        try (InputStream input = connection.getInputStream();
             Scanner scanner = new Scanner(input, "UTF-8").useDelimiter("\\A")) {
            return scanner.hasNext() ? scanner.next() : "";
        } finally {
            connection.disconnect();
        }
    }

    private void toast(String message) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
    }

    private static int extractCustomVersionCode(String json) {
        if (json == null) return 0;
        int at = json.indexOf("\"versionCode\"");
        if (at < 0) return 0;
        int colon = json.indexOf(':', at);
        if (colon < 0) return 0;
        int start = colon + 1;
        while (start < json.length() && Character.isWhitespace(json.charAt(start))) start++;
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) end++;
        try {
            return Integer.parseInt(json.substring(start, end));
        } catch (Throwable t) {
            return 0;
        }
    }

    private static String extractCustomVersionName(String json) {
        return stringField(json, "\"versionName\"", 0);
    }

    private static String extractCustomApkUrl(String json) {
        return stringField(json, "\"apkUrl\"", 0);
    }

    private static String extractCustomReleaseNotes(String json) {
        return stringField(json, "\"releaseNotes\"", 0);
    }

    /** True when this is the side-by-side clone package (see the Clone patch). */
    private boolean isCloneBuild() {
        String pkg = context.getPackageName();
        return pkg != null && !"com.instagram.android".equals(pkg);
    }

    /** Everything the prompt and the download need about the release on offer. */
    private static final class Release {
        final String tag;
        final String notes;
        /** Trusted (HTTPS) download URL for this build, or null: no in-app install. */
        final String apkUrl;
        final long size;
        /** Expected SHA-256 of the APK, hex, or null when the manifest gives none. */
        final String sha256;

        Release(String tag, String notes, String apkUrl, long size, String sha256) {
            this.tag = tag;
            this.notes = notes;
            this.apkUrl = apkUrl;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    // --- Release JSON -------------------------------------------------------

    /** Pull the first "tag_name":"..." value out of the release JSON. */
    private static String extractTagName(String json) {
        return stringField(json, "\"tag_name\"", 0);
    }

    /** The release description (Markdown), unescaped, or null. */
    static String extractReleaseBody(String json) {
        String raw = stringField(json, "\"body\"", 0);
        return raw == null || raw.trim().isEmpty() ? null : raw;
    }

    /**
     * Read the JSON string value that follows {@code key} at or after {@code from},
     * decoding the backslash escapes GitHub actually emits: newline, carriage
     * return, tab, quote, backslash, slash and 4-digit hex code points.
     * Returns null when the key is absent or the value isn't a string.
     */
    private static String stringField(String json, String key, int from) {
        if (json == null) return null;
        int at = json.indexOf(key, from);
        if (at < 0) return null;
        int colon = json.indexOf(':', at + key.length());
        if (colon < 0) return null;
        int open = colon + 1;
        while (open < json.length() && Character.isWhitespace(json.charAt(open))) open++;
        if (open >= json.length() || json.charAt(open) != '"') return null;

        StringBuilder out = new StringBuilder();
        for (int i = open + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') return out.toString();
            if (c != '\\') {
                out.append(c);
                continue;
            }
            if (++i >= json.length()) break;
            char escape = json.charAt(i);
            switch (escape) {
                case 'n': out.append('\n'); break;
                case 'r': break;               // CRLF -> LF
                case 't': out.append('\t'); break;
                case 'b': case 'f': break;
                case 'u':
                    if (i + 4 < json.length()) {
                        try {
                            out.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                        } catch (Throwable ignored) {
                        }
                        i += 4;
                    }
                    break;
                default: out.append(escape); break; // " \ /
            }
        }
        return out.toString();
    }

    public static final class ReleaseHistoryEntry {
        public final String tag;
        public final String body;

        ReleaseHistoryEntry(String tag, String body) {
            this.tag = tag;
            this.body = body == null ? "" : body;
        }
    }

    static List<ReleaseHistoryEntry> parseReleaseHistory(String json) {
        List<ReleaseHistoryEntry> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;

        int index = 0;
        while (true) {
            int tagAt = json.indexOf("\"tag_name\"", index);
            if (tagAt < 0) break;
            int objectStart = json.lastIndexOf('{', tagAt);
            if (objectStart < 0) break;
            int objectEnd = objectStart;
            int depth = 0;
            for (int i = objectStart; i < json.length(); i++) {
                char c = json.charAt(i);
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        objectEnd = i;
                        break;
                    }
                }
            }
            if (objectEnd <= objectStart) break;
            String object = json.substring(objectStart, objectEnd + 1);
            String tag = extractTagName(object);
            String body = extractReleaseBody(object);
            if (tag != null && !tag.trim().isEmpty()) {
                out.add(new ReleaseHistoryEntry(tag, body));
            }
            index = objectEnd + 1;
        }
        return out;
    }

    public static void showVersionHistory(final Context context) {
        if (context == null) return;
        Toast.makeText(context, "Loading version history…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Handler ui = new Handler(Looper.getMainLooper());
            try {
                String json = fetch(RELEASES_API);
                final List<ReleaseHistoryEntry> releases = parseReleaseHistory(json);
                ui.post(() -> showVersionHistoryDialog(context, releases));
            } catch (Throwable t) {
                ui.post(() -> {
                    Toast.makeText(context, "Unable to load version history", Toast.LENGTH_LONG).show();
                });
            }
        }, "feurstagram-version-history").start();
    }

    private static void showVersionHistoryDialog(Context context, List<ReleaseHistoryEntry> releases) {
        if (context == null) return;
        Settings.Page page = Settings.newPage(context);
        Settings.addPageTitle(page, "Version history", "Every released Feurstagram version");

        if (releases == null || releases.isEmpty()) {
            TextView empty = new TextView(context);
            Settings.body(empty);
            empty.setText("No release history is available right now.");
            empty.setPadding(Settings.dp(context, 16), Settings.dp(context, 12), Settings.dp(context, 16), 0);
            page.content.addView(empty);
        } else {
            LinearLayout list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < releases.size(); i++) {
                final ReleaseHistoryEntry entry = releases.get(i);
                LinearLayout row = makeHistoryRow(context, entry.tag, summarizeHistory(entry.body));
                row.setOnClickListener(v -> openVersionHistoryEntry(context, entry));
                list.addView(row);
            }
            page.content.addView(list);
        }

        final Dialog dialog = Settings.newPageDialog(context, page.root);
        Button close = Settings.makeButton(context, "Close", Settings.PRIMARY, Settings.ON_PRIMARY, true);
        close.setOnClickListener(v -> dialog.dismiss());
        page.addAction(close);

        dialog.show();
    }

    private static LinearLayout makeHistoryRow(Context context, String label, String support) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Settings.dp(context, 20), Settings.dp(context, 16), Settings.dp(context, 20), Settings.dp(context, 16));
        row.setMinimumHeight(Settings.dp(context, 64));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView labelView = new TextView(context);
        labelView.setText(label);
        labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        labelView.setTextColor(Settings.ON_SURFACE);
        texts.addView(labelView);

        if (support != null) {
            TextView supportView = new TextView(context);
            supportView.setText(support);
            supportView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            supportView.setTextColor(Settings.ON_SURFACE_VARIANT);
            supportView.setLineSpacing(0f, 1.1f);
            supportView.setPadding(0, Settings.dp(context, 2), 0, 0);
            texts.addView(supportView);
        }

        row.addView(texts);
        return row;
    }

    private static void openVersionHistoryEntry(Context context, ReleaseHistoryEntry entry) {
        if (context == null || entry == null) return;
        Settings.Page page = Settings.newPage(context);
        Settings.addPageTitle(page, entry.tag, "Release notes");

        LinearLayout notes = new LinearLayout(context);
        notes.setOrientation(LinearLayout.VERTICAL);
        notes.setBackground(Settings.roundedRect(Settings.SURFACE_CONTAINER, 24f, context));
        int pad = Settings.dp(context, 20);
        notes.setPadding(pad, Settings.dp(context, 8), pad, pad);
        renderNotes(context, notes, entry.body == null || entry.body.trim().isEmpty()
                ? "No detailed notes were published for this version." : entry.body);
        page.content.addView(notes, marginParams(context, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 16));

        final Dialog dialog = Settings.newPageDialog(context, page.root);
        Button close = Settings.makeButton(context, "Back", Settings.PRIMARY, Settings.ON_PRIMARY, true);
        close.setOnClickListener(v -> dialog.dismiss());
        page.addAction(close);

        dialog.show();
    }

    private static String summarizeHistory(String body) {
        if (body == null || body.trim().isEmpty()) return "No notes published";
        String compact = body.replace("\r", "").replace("\n", " ");
        compact = compact.replaceAll("\\s+", " ").trim();
        if (compact.length() <= 100) return compact;
        return compact.substring(0, 97).trim() + "...";
    }

    // --- "What's new" after an update -------------------------------------------

    /**
     * Show the release notes of the version that is running, once, the first time
     * the app starts after it changed. A fresh install shows nothing — there is no
     * "new" to report — it just records where it started from.
     *
     * Deliberately not gated on the automatic-update-check toggle: that toggle is
     * about being nagged to update, not about being told what an update did.
     */
    public static void checkWhatsNew(final Context context) {
        if (context == null || whatsNewChecked) return;
        whatsNewChecked = true;
        // Keyed on the Feurstagram version, not Instagram's: a Feurstagram-only
        // release on the same Instagram base is still news.
        final String installed = CURRENT_CUSTOM_VERSION_NAME;
        String seen = Config.getLastSeenVersion();
        if (seen == null) {
            Config.setLastSeenVersion(installed);
            return;
        }
        if (seen.equals(installed)) return;
        // The notes travel with the build: nothing to fetch. The tab-bar hook runs
        // while the activity is still laying out, so the page waits a moment.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (context instanceof Activity
                    && (((Activity) context).isFinishing() || ((Activity) context).isDestroyed())) {
                return;
            }
            Config.setLastSeenVersion(installed);
            showCurrentNotes(context);
        }, WHATS_NEW_DELAY_MS);
    }

    private static final long WHATS_NEW_DELAY_MS = 800L;

    /** The running release's notes, on demand (the Updates page). */
    public static void showCurrentNotes(Context context) {
        showWhatsNew(context, CURRENT_CUSTOM_VERSION_NAME, CURRENT_CUSTOM_RELEASE_NOTES, null, null);
    }

    /** Development hook: show the latest release's notes on demand. */
    static void showLatestNotes(final Context context) {
        new Thread(() -> {
            try {
                String json = fetchUpdateJson();
                String tag = extractCustomVersionName(json);
                String notes = extractCustomReleaseNotes(json);
                if (notes == null) return;
                new Handler(Looper.getMainLooper())
                        .post(() -> showWhatsNew(context, tag == null ? "" : tag, notes, null, null));
            } catch (Throwable ignored) {
            }
        }, "feurstagram-whatsnew-debug").start();
    }

    static List<String> splitReleaseSections(String markdown) {
        List<String> sections = new ArrayList<>();
        if (markdown == null || markdown.trim().isEmpty()) {
            sections.add("No detailed release notes were provided for this update.");
            return sections;
        }

        String[] lines = markdown.split("\\R");
        StringBuilder current = new StringBuilder();
        for (String raw : lines) {
            String line = raw == null ? "" : raw.trim();
            if (line.isEmpty()) {
                if (current.length() > 0 && current.charAt(current.length() - 1) != '\n') {
                    current.append('\n');
                }
                continue;
            }
            if (line.startsWith("#") || line.startsWith("---")) {
                if (current.length() > 0) {
                    String block = current.toString().trim();
                    if (!block.isEmpty()) sections.add(block);
                    current.setLength(0);
                }
                if (line.startsWith("#")) {
                    current.append(line).append('\n');
                }
                continue;
            }
            if (current.length() > 0 && current.charAt(current.length() - 1) != '\n') {
                current.append('\n');
            }
            current.append(line);
        }
        if (current.length() > 0) {
            String block = current.toString().trim();
            if (!block.isEmpty()) sections.add(block);
        }
        if (sections.isEmpty()) {
            sections.add(markdown.trim());
        }
        return sections;
    }

    static String whatsNewPrimaryActionLabel(String apkUrl) {
        if (apkUrl == null || apkUrl.trim().isEmpty()) return "Release page";
        return "Update";
    }

    private static void showWhatsNew(Context context, String version, String notes, String apkUrl) {
        showWhatsNew(context, version, notes, apkUrl, null);
    }

    private static void showWhatsNew(Context context, String version, String notes, String apkUrl,
                                     String sha256) {
        if (context == null) return;
        final List<String> sections = splitReleaseSections(notes);
        final int[] index = {0};
        final String primaryAction = whatsNewPrimaryActionLabel(apkUrl);
        final boolean hasUpdateAction = apkUrl != null && !apkUrl.trim().isEmpty();

        final Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        Settings.Page page = Settings.newPage(context);
        final Runnable[] refresh = new Runnable[1];
        refresh[0] = new Runnable() {
            @Override
            public void run() {
                page.header.removeAllViews();
                page.content.removeAllViews();
                page.actions.removeAllViews();

                Settings.addPageTitle(page,
                        "What's new",
                        "FeurStagram " + version + "  •  " + (index[0] + 1) + "/" + sections.size());

                LinearLayout body = new LinearLayout(context);
                body.setOrientation(LinearLayout.VERTICAL);
                body.setBackground(Settings.roundedRect(Settings.SURFACE_CONTAINER, 24f, context));
                int pad = Settings.dp(context, 20);
                body.setPadding(pad, Settings.dp(context, 10), pad, pad);
                renderNotes(context, body, sections.get(index[0]));
                page.content.addView(body, marginParams(context,
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 12));

                // The action row is two pills at most, so it never cramps a narrow
                // screen: Previous | Next while reading, then Previous | Update (or
                // Done) on the last page. Back and a tap outside close the page.
                boolean last = index[0] == sections.size() - 1;
                if (sections.size() > 1) {
                    Button previous = Settings.makeButton(context, "Previous", 0, Settings.ON_SURFACE, false);
                    previous.setBackground(Settings.outlined(context, Settings.OUTLINE_VARIANT));
                    previous.setEnabled(index[0] > 0);
                    previous.setAlpha(index[0] > 0 ? 1f : 0.45f);
                    previous.setOnClickListener(v -> {
                        if (index[0] > 0) {
                            index[0]--;
                            refresh[0].run();
                        }
                    });
                    page.addAction(previous);
                } else if (hasUpdateAction) {
                    Button later = Settings.makeButton(context, "Later", 0, Settings.ON_SURFACE, false);
                    later.setBackground(Settings.outlined(context, Settings.OUTLINE_VARIANT));
                    later.setOnClickListener(v -> dialog.dismiss());
                    page.addAction(later);
                }

                if (!last) {
                    Button next = Settings.makeButton(context, "Next", Settings.PRIMARY, Settings.ON_PRIMARY, true);
                    next.setOnClickListener(v -> {
                        index[0]++;
                        refresh[0].run();
                    });
                    page.addAction(next);
                } else if (hasUpdateAction) {
                    Button update = Settings.makeButton(context, primaryAction, Settings.PRIMARY, Settings.ON_PRIMARY, true);
                    update.setOnClickListener(v -> {
                        // The page stays up while the install permission is granted,
                        // so "tap Update again" has an Update to tap.
                        if (!canRequestInstall(context)) {
                            requestInstallPermission(context);
                            Toast.makeText(context, "Allow installing apps, then tap Update again.", Toast.LENGTH_LONG).show();
                            return;
                        }
                        dialog.dismiss();
                        Updater.start(context, new Release(version, notes, apkUrl, -1L, sha256));
                    });
                    page.addAction(update);
                } else {
                    Button done = Settings.makeButton(context, sections.size() > 1 ? "Done" : "Got it",
                            Settings.PRIMARY, Settings.ON_PRIMARY, true);
                    done.setOnClickListener(v -> dialog.dismiss());
                    page.addAction(done);
                }
            }
        };

        dialog.setContentView(page.root);
        dialog.setCanceledOnTouchOutside(true);
        Settings.styleWindow(dialog, 0, 0.6f);
        refresh[0].run();
        dialog.show();
    }

    // --- "Update available" page ----------------------------------------------

    private static void showPrompt(Context context, Release release, String installed) {
        try {
            Dialog existing = availablePrompt.get();
            if (updateInFlight || (existing != null && existing.isShowing())) return;
            Settings.Page page = Settings.newPage(context);
            Settings.addPageTitle(page, "Update available",
                    "FeurStagram " + release.tag + "  ·  you have " + installed);

            final Dialog dialog = Settings.newPageDialog(context, page.root);
            dialog.setOnDismissListener(d -> {
                if (availablePrompt.get() == dialog) availablePrompt.clear();
            });

            if (release.notes != null) {
                LinearLayout notes = new LinearLayout(context);
                notes.setOrientation(LinearLayout.VERTICAL);
                notes.setBackground(Settings.roundedRect(Settings.SURFACE_CONTAINER, 24f, context));
                int pad = Settings.dp(context, 20);
                notes.setPadding(pad, Settings.dp(context, 8), pad, pad);
                renderNotes(context, notes, release.notes);
                page.content.addView(notes, marginParams(context,
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 16));
            }

            boolean canInstall = release.apkUrl != null;
            if (!canInstall) {
                TextView note = new TextView(context);
                note.setText("No installable asset in this release — open the release page instead.");
                Settings.body(note);
                page.content.addView(note, marginParams(context,
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 16));
            }

            Button later = Settings.makeButton(context, "Later", 0, Settings.ON_SURFACE, false);
            later.setBackground(Settings.outlined(context, Settings.OUTLINE_VARIANT));
            later.setOnClickListener(v -> dialog.dismiss());
            page.addAction(later);

            Button details = Settings.makeButton(context, "Details", Settings.SURFACE_CONTAINER_HIGH,
                    Settings.ON_SURFACE, true);
            details.setOnClickListener(v -> {
                dialog.dismiss();
                if (release.notes != null) {
                    showWhatsNew(context, release.tag, release.notes, release.apkUrl, release.sha256);
                }
            });
            page.addAction(details);

            Button update = Settings.makeButton(context,
                    canInstall ? "Update" : "Release page", Settings.PRIMARY, Settings.ON_PRIMARY, true);
            update.setOnClickListener(v -> {
                if (!canInstall) {
                    dialog.dismiss();
                    openReleasePage(context);
                    return;
                }
                // The system installer needs "install unknown apps" for this app.
                // Send the user to grant it and let them tap Update again, keeping
                // the page up so the flow can resume.
                if (!canRequestInstall(context)) {
                    requestInstallPermission(context);
                    Toast.makeText(context,
                            "Allow installing apps, then tap Update again.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                dialog.dismiss();
                Updater.start(context, release);
            });
            page.addAction(update);

            dialog.show();
            availablePrompt = new WeakReference<>(dialog);
        } catch (Throwable ignored) {
        }
    }

    private static LinearLayout.LayoutParams marginParams(Context context, int width, int height, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, height);
        lp.setMargins(0, Settings.dp(context, topDp), 0, 0);
        return lp;
    }

    /**
     * Render the release's Markdown as a small stack of text views: headings in
     * the surface colour, everything else in the muted one, bullets normalised.
     * Deliberately shallow — this is a changelog, not a document viewer.
     */
    static void renderNotes(Context context, LinearLayout parent, String markdown) {
        for (String rawLine : markdown.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("---")) continue;

            boolean heading = line.startsWith("#");
            while (line.startsWith("#")) line = line.substring(1);
            line = line.trim();
            if (line.startsWith("- ") || line.startsWith("* ")) {
                line = "•  " + line.substring(2);
            }
            line = stripInline(line);
            if (line.isEmpty()) continue;

            TextView view = new TextView(context);
            view.setText(line);
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, heading ? 16f : 14f);
            view.setTextColor(heading ? Settings.ON_SURFACE : Settings.ON_SURFACE_VARIANT);
            view.setLineSpacing(0f, 1.15f);
            if (heading) {
                view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                view.setLetterSpacing(-0.01f);
            }
            view.setPadding(0, Settings.dp(context, heading ? 16 : 6), 0, 0);
            parent.addView(view);
        }
    }

    /** Drop the inline Markdown syntax that would otherwise show up as noise. */
    static String stripInline(String line) {
        String out = line.replace("**", "").replace("`", "");
        // [label](url) -> label
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < out.length(); i++) {
            char c = out.charAt(i);
            if (c != '[') {
                sb.append(c);
                continue;
            }
            int close = out.indexOf(']', i);
            if (close < 0 || close + 1 >= out.length() || out.charAt(close + 1) != '(') {
                sb.append(c);
                continue;
            }
            int end = out.indexOf(')', close);
            if (end < 0) {
                sb.append(c);
                continue;
            }
            sb.append(out, i + 1, close);
            i = end;
        }
        return sb.toString().trim();
    }

    // --- Download + install -------------------------------------------------

    /**
     * Owns one update attempt: the progress card, the download thread, and the
     * handover to {@link PackageInstaller}. One instance exists at a time, guarded
     * by {@link #updateInFlight}.
     */
    private static final class Updater {

        /** Ongoing-download notification. One at a time, so one id is enough. */
        private static final int NOTIFICATION_ID = 0x4645_5552;
        private static final String CHANNEL_ID = "feurstagram_update";
        private static final String CANCEL_ACTION = "com.feurstagram.extension.UPDATE_CANCEL";

        private final Context context;
        private final Context app;
        private final Release release;
        private final Handler ui = new Handler(Looper.getMainLooper());

        private Dialog dialog;
        private ProgressBar bar;
        private TextView status;
        private TextView detail;

        private BroadcastReceiver cancelReceiver;
        private long lastNotified;

        private volatile boolean cancelled;

        private Updater(Context context, Release release) {
            this.context = context;
            this.app = context.getApplicationContext();
            this.release = release;
        }

        static void start(Context context, Release release) {
            if (updateInFlight) {
                Toast.makeText(context, "An update is already in progress", Toast.LENGTH_SHORT).show();
                return;
            }
            updateInFlight = true;
            Updater updater = new Updater(context, release);
            updater.registerCancelAction();
            updater.showProgressPage();
            new Thread(updater::download, "feurstagram-update").start();
        }

        /** Tear down everything on-screen and in the shade. */
        private void finish() {
            updateInFlight = false;
            try {
                NotificationManager manager = app.getSystemService(NotificationManager.class);
                if (manager != null) manager.cancel(NOTIFICATION_ID);
            } catch (Throwable ignored) {
            }
            if (cancelReceiver != null) {
                try {
                    app.unregisterReceiver(cancelReceiver);
                } catch (Throwable ignored) {
                }
                cancelReceiver = null;
            }
            ui.post(this::dismissPage);
        }

        private void dismissPage() {
            if (dialog == null) return;
            try {
                dialog.dismiss();
            } catch (Throwable ignored) {
            }
            dialog = null;
            bar = null;
            status = null;
            detail = null;
        }

        // --- the progress page ---

        private void showProgressPage() {
            try {
                Settings.Page page = Settings.newPage(context);
                Settings.addPageTitle(page, "Updating FeurStagram",
                        "FeurStagram " + release.tag);

                LinearLayout block = new LinearLayout(context);
                block.setOrientation(LinearLayout.VERTICAL);
                block.setBackground(Settings.roundedRect(Settings.SURFACE_CONTAINER, 24f, context));
                int pad = Settings.dp(context, 24);
                block.setPadding(pad, pad, pad, pad);
                page.content.addView(block, marginParams(context,
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20));

                status = new TextView(context);
                status.setText("Starting download…");
                Settings.titleLarge(status);
                status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
                block.addView(status);

                bar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(1000);
                bar.setIndeterminate(true);
                bar.setProgressDrawable(progressTrack(context));
                bar.setIndeterminateTintList(ColorStateList.valueOf(Settings.PRIMARY));
                block.addView(bar, marginParams(context, ViewGroup.LayoutParams.MATCH_PARENT,
                        Settings.dp(context, 10), 20));

                detail = new TextView(context);
                detail.setText(release.size > 0 ? "0 B / " + human(release.size) : "");
                Settings.body(detail);
                detail.setPadding(0, Settings.dp(context, 14), 0, 0);
                block.addView(detail);

                TextView hint = new TextView(context);
                hint.setText("You can leave this page — the download carries on in a notification.");
                Settings.body(hint);
                page.content.addView(hint, marginParams(context,
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20));

                Button cancel = Settings.makeButton(context, "Cancel download", 0, Settings.ON_SURFACE, false);
                cancel.setBackground(Settings.outlined(context, Settings.OUTLINE_VARIANT));
                cancel.setOnClickListener(v -> requestCancel());
                page.addAction(cancel);

                Dialog d = Settings.newPageDialog(context, page.root);
                // Leaving the page only detaches the UI: the thread and the
                // notification carry the download on.
                d.setOnCancelListener(x -> {
                    dismissPage();
                    if (!cancelled) {
                        Toast.makeText(app, "Download continues in the notification",
                                Toast.LENGTH_SHORT).show();
                    }
                });
                d.show();
                dialog = d;
            } catch (Throwable ignored) {
                // No window to attach to: the download still runs, with the
                // notification as its only surface.
            }
        }

        /** A monochrome M3-style track: rounded, white fill. */
        private static Drawable progressTrack(Context context) {
            Drawable track = Settings.roundedRect(Settings.OUTLINE_VARIANT, 8f, context);
            Drawable fill = Settings.roundedRect(Settings.PRIMARY, 8f, context);
            ClipDrawable clip = new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL);
            LayerDrawable layers = new LayerDrawable(new Drawable[]{track, clip});
            layers.setId(0, android.R.id.background);
            layers.setId(1, android.R.id.progress);
            return layers;
        }

        // --- the notification the download survives behind ---

        private void requestCancel() {
            cancelled = true;
            ui.post(() -> {
                if (status != null) status.setText("Cancelling…");
            });
        }

        /** A Cancel the user can reach from the shade once the page is gone. */
        private void registerCancelAction() {
            try {
                cancelReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context c, Intent intent) {
                        requestCancel();
                    }
                };
                IntentFilter filter = new IntentFilter(CANCEL_ACTION);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(cancelReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    app.registerReceiver(cancelReceiver, filter);
                }
            } catch (Throwable ignored) {
                cancelReceiver = null;
            }
        }

        private void notifyProgress(String text, long done, long total, boolean force) {
            long now = android.os.SystemClock.uptimeMillis();
            if (!force && now - lastNotified < 500) return;
            lastNotified = now;
            try {
                NotificationManager manager = app.getSystemService(NotificationManager.class);
                if (manager == null) return;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                            "Feurstagram updates", NotificationManager.IMPORTANCE_LOW);
                    channel.setShowBadge(false);
                    manager.createNotificationChannel(channel);
                }
                Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? new Notification.Builder(app, CHANNEL_ID)
                        : new Notification.Builder(app);
                builder.setContentTitle("Updating FeurStagram")
                        .setContentText(text)
                        .setSmallIcon(android.R.drawable.stat_sys_download)
                        .setOngoing(true)
                        .setOnlyAlertOnce(true)
                        .setProgress(1000, total > 0 ? (int) (done * 1000L / total) : 0, total <= 0);

                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    flags |= PendingIntent.FLAG_IMMUTABLE;
                }
                PendingIntent cancel = PendingIntent.getBroadcast(app, 0,
                        new Intent(CANCEL_ACTION).setPackage(app.getPackageName()), flags);
                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancel);

                manager.notify(NOTIFICATION_ID, builder.build());
            } catch (Throwable ignored) {
                // Notifications may be denied; the page (if open) still shows progress.
            }
        }

        private void setStatus(String text) {
            ui.post(() -> {
                if (status != null) status.setText(text);
            });
            notifyProgress(text, 0, 0, true);
        }

        private void setProgress(long done, long total) {
            final String text = total > 0
                    ? human(done) + " / " + human(total) + "  ·  " + (done * 100L / total) + "%"
                    : human(done);
            ui.post(() -> {
                if (bar == null || detail == null) return;
                if (total > 0 && bar.isIndeterminate()) bar.setIndeterminate(false);
                if (total > 0) bar.setProgress((int) (done * 1000L / total));
                detail.setText(text);
            });
            notifyProgress(text, done, total, false);
        }

        private void fail(String message) {
            finish();
            ui.post(() -> {
                Toast.makeText(app, message + " Opening release page…", Toast.LENGTH_LONG).show();
                openReleasePage(app);
            });
        }

        // --- download ---

        private void download() {
            File dest = null;
            HttpURLConnection connection = null;
            try {
                File dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                if (dir == null) throw new IllegalStateException("no download dir");
                dest = new File(dir, UPDATE_FILE_NAME);
                if (dest.exists() && !dest.delete()) {
                    throw new IllegalStateException("could not clear previous download");
                }

                connection = (HttpURLConnection) new URL(release.apkUrl).openConnection();
                connection.setRequestProperty("User-Agent", USER_AGENT);
                connection.setInstanceFollowRedirects(true);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.connect();

                long total = connection.getContentLengthLong();
                if (total <= 0) total = release.size;
                setStatus("Downloading update…");

                long done = 0;
                long lastPost = 0;
                byte[] buffer = new byte[131072];
                try (InputStream in = connection.getInputStream();
                     OutputStream out = new FileOutputStream(dest)) {
                    int n;
                    while ((n = in.read(buffer)) > 0) {
                        if (cancelled) break;
                        out.write(buffer, 0, n);
                        done += n;
                        // Repainting on every 128 KB chunk would post hundreds of
                        // runnables a second; a percent of the file is plenty.
                        if (total <= 0 || done - lastPost >= Math.max(total / 200, 262144L)) {
                            lastPost = done;
                            setProgress(done, total);
                        }
                    }
                }

                if (cancelled) {
                    dest.delete();
                    finish();
                    ui.post(() -> Toast.makeText(app, "Update cancelled", Toast.LENGTH_SHORT).show());
                    return;
                }
                setProgress(done, total > 0 ? total : done);

                if (total > 0 && done < total) {
                    throw new IllegalStateException("truncated download");
                }

                if (release.sha256 != null) {
                    setStatus("Verifying download…");
                    String actual = sha256Hex(dest);
                    if (!release.sha256.equals(actual)) {
                        throw new IllegalStateException("checksum mismatch");
                    }
                }

                setStatus("Preparing installation…");
                stage(dest);
            } catch (Throwable t) {
                if (dest != null) dest.delete();
                fail("Update download failed.");
            } finally {
                if (connection != null) connection.disconnect();
            }
        }

        // --- staging + install ---

        /**
         * Write the APK into a {@link PackageInstaller} session and commit it, which
         * makes Android show its install confirmation.
         *
         * Any session left over from an earlier attempt is abandoned first. A stale
         * one re-raises its own confirmation dialog, which is what produced the
         * second "update failed" prompt right after a successful install.
         */
        private void stage(File apk) {
            PackageInstaller installer = app.getPackageManager().getPackageInstaller();
            abandonStaleSessions(installer);

            PackageInstaller.Session session = null;
            boolean committed = false;
            try {
                PackageInstaller.SessionParams params =
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                int sessionId = installer.createSession(params);
                session = installer.openSession(sessionId);

                long length = apk.length();
                long written = 0;
                try (InputStream in = new FileInputStream(apk);
                     OutputStream out = session.openWrite("feurstagram", 0, length)) {
                    byte[] buffer = new byte[131072];
                    int n;
                    while ((n = in.read(buffer)) > 0) {
                        out.write(buffer, 0, n);
                        written += n;
                        setProgress(written, length);
                    }
                    session.fsync(out);
                }

                setStatus("Waiting for Android's install prompt…");

                String action = INSTALL_ACTION + "." + sessionId;
                registerInstallReceiver(app, action, apk);

                Intent intent = new Intent(action).setPackage(app.getPackageName());
                int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    flags |= android.app.PendingIntent.FLAG_MUTABLE;
                }
                android.app.PendingIntent pending =
                        android.app.PendingIntent.getBroadcast(app, sessionId, intent, flags);
                session.commit(pending.getIntentSender());
                committed = true;
                // The card's job ends here: Android's own confirmation takes over.
                finish();
            } catch (Throwable t) {
                if (session != null) {
                    try {
                        session.abandon();
                    } catch (Throwable ignored) {
                    }
                }
                apk.delete();
                fail("Install failed.");
            } finally {
                if (session != null && committed) {
                    session.close();
                }
            }
        }

        private void abandonStaleSessions(PackageInstaller installer) {
            try {
                for (PackageInstaller.SessionInfo info : installer.getMySessions()) {
                    try {
                        installer.abandonSession(info.getSessionId());
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        /** Hex SHA-256 of a file, or null if it cannot be read. */
        private static String sha256Hex(File file) {
            try (InputStream in = new FileInputStream(file)) {
                java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
                byte[] buffer = new byte[131072];
                int n;
                while ((n = in.read(buffer)) > 0) digest.update(buffer, 0, n);
                StringBuilder hex = new StringBuilder();
                for (byte b : digest.digest()) hex.append(String.format(Locale.US, "%02x", b));
                return hex.toString();
            } catch (Throwable t) {
                return null;
            }
        }

        private static String human(long bytes) {
            if (bytes < 1024) return bytes + " B";
            double value = bytes / 1024.0;
            if (value < 1024) return String.format(Locale.US, "%.0f KB", value);
            value /= 1024.0;
            if (value < 1024) return String.format(Locale.US, "%.1f MB", value);
            return String.format(Locale.US, "%.2f GB", value / 1024.0);
        }
    }

    /**
     * Bridge Android's install status back to the user.
     *
     * {@code STATUS_PENDING_USER_ACTION} is handled <em>once</em>: the platform can
     * re-deliver it (and a leftover session delivers its own), and every delivery
     * used to start another confirmation activity — the second one surfacing after
     * the first install had already succeeded, reporting a failure for an APK that
     * was no longer there.
     */
    private static void registerInstallReceiver(Context app, String action, File apk) {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            private boolean promptShown;

            @Override
            public void onReceive(Context c, Intent intent) {
                int statusCode = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Integer.MIN_VALUE);
                if (statusCode == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    if (promptShown) return; // never raise a second confirmation
                    Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm == null) return;
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        c.startActivity(confirm);
                        promptShown = true;
                    } catch (Throwable ignored) {
                    }
                    return;
                }
                // Terminal status: clean up.
                try {
                    c.unregisterReceiver(this);
                } catch (Throwable ignored) {
                }
                updateInFlight = false;
                apk.delete();
                if (statusCode == PackageInstaller.STATUS_SUCCESS) {
                    try {
                        Toast.makeText(c, "Update installed. Restarting Instagram…", Toast.LENGTH_LONG).show();
                    } catch (Throwable ignored) {
                    }
                    try {
                        CacheCleaner.clearAndRestart(c.getApplicationContext());
                    } catch (Throwable ignored) {
                    }
                    return;
                }
                // A cancelled install is a choice, not an error worth a stack of
                // toasts; anything else gets the platform's own message.
                String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Toast.makeText(c,
                        statusCode == PackageInstaller.STATUS_FAILURE_ABORTED
                                ? "Update cancelled"
                                : "Update failed" + (message == null ? "" : ": " + message),
                        Toast.LENGTH_LONG).show();
            }
        };
        IntentFilter filter = new IntentFilter(action);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.registerReceiver(receiver, filter);
        }
    }

    /** Whether this app may install packages (API 26+ gates on a per-app toggle). */
    private static boolean canRequestInstall(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true;
        try {
            return context.getPackageManager().canRequestPackageInstalls();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Open the per-app "install unknown apps" settings screen. */
    private static void requestInstallPermission(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable t) {
            try {
                Intent intent = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void openReleasePage(Context context) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_PAGE));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(context, "No browser available", Toast.LENGTH_LONG).show();
        }
    }
}
