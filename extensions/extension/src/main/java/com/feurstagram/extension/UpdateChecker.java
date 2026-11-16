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
import android.content.SharedPreferences;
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
    static final int CURRENT_CUSTOM_VERSION_CODE = 20;
    static final String CURRENT_CUSTOM_VERSION_NAME = "1.3.1";

    /**
     * What this release changed, as shown by "What's new" after the update and by
     * the Updates page at any time. Embedded so it needs no network and always
     * describes the build that is running; keep it identical to the
     * {@code releaseNotes} of version.json, which older installs see in their
     * "Update available" page.
     */
    static final String CURRENT_CUSTOM_RELEASE_NOTES =
            "# Feurstagram 1.3.1\n"
            + "\n"
            + "## Confidentialité\n"
            + "- La télémétrie, les trackers, les pubs et les promotions d’Instagram sont de nouveau bloqués par défaut, avant même de quitter le téléphone (niveau 3 de Privacy).\n"
            + "- Pour laisser passer la télémétrie, repassez Privacy au niveau 1. Les réglages que vous aviez déjà changés sont conservés, et les avis de sécurité du compte ne sont jamais bloqués.\n"
            + "\n"
            + "## Instagram 456 (1.3.0)\n"
            + "- Basé sur Instagram 456.0.0.24.78.\n"
            + "\n"
            + "## Profil (1.3.0)\n"
            + "- Nouveau bouton FeurStagram (icône diamant) dans l’en-tête de votre profil, à côté du menu ☰ : un tap ouvre les réglages. Le long-press sur Home fonctionne toujours.\n"
            + "- Le raccourci Threads du profil est masqué par défaut. Pour le remettre : Blocked surfaces › Profile › Threads button.\n"
            + "\n"
            + "## Mises à jour (1.3.0)\n"
            + "- Un point rouge sur le bouton du profil signale une mise à jour jusqu’à son installation ; les réglages s’ouvrent alors sur « Update available ».\n"
            + "- La page « Update available » ne revient plus à chaque ouverture de l’app : au plus une fois par jour pour une même version.\n"
            + "- Une version trop ancienne affiche « Update required » avec l’explication.\n"
            + "\n"
            + "## Contenu masqué (1.3.0)\n"
            + "- Instagram charge le fil, les stories, Explore, les Reels et les suggestions comme d’habitude, et Feurstagram vide ce qui est masqué à l’arrivée. Cela consomme un peu plus de données.\n"
            + "- Nouveau réglage « Instagram promotions » (expérimental) pour les invites du type « Booster ce post ».\n"
            + "\n"
            + "## Réglages (1.3.0)\n"
            + "- Pause des filtres pour 15 minutes à 1 heure, planning « Work hours », preset « Anti-obsession » et partage d’un preset.\n"
            + "- Page Diagnostics : ce qui fonctionne sur votre Instagram, quoi faire sinon, et un rapport à copier.\n"
            + "- Chaque ligne dit si elle est verrouillée, indisponible ou sans effet ; Done récapitule les changements avant de redémarrer.";

    /** Action prefix for the per-session PackageInstaller status callback. */
    private static final String INSTALL_ACTION = "com.feurstagram.extension.INSTALL_STATUS";

    /** Where the download lands (app-specific external dir, no permission needed). */
    private static final String UPDATE_FILE_NAME = "feurstagram-update.apk";

    private static boolean launchWatcherInstalled;
    private static boolean leftoversDiscarded;
    private static final AtomicBoolean automaticCheckRunning = new AtomicBoolean();
    private static WeakReference<Activity> foregroundActivity = new WeakReference<>(null);
    private static boolean whatsNewChecked;

    /**
     * The "Update available" page on screen, the release it offers and the
     * activity that hosts it. Main thread only. The host is kept because a dialog
     * whose activity was destroyed still answers {@code isShowing() == true}: the
     * page then blocked every later offer until it was garbage-collected.
     */
    private static WeakReference<Dialog> availablePrompt = new WeakReference<>(null);
    private static WeakReference<Activity> availablePromptHost = new WeakReference<>(null);
    private static Release availableRelease;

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
        discardLeftovers(activity.getApplicationContext());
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
            // An install confirmation that arrived while the app was in the
            // background is shown now that there is a screen to show it from.
            Updater.onForeground(activity);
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

        @Override public void onActivityDestroyed(Activity activity) {
            started.remove(activity);
            // Pages die with their activity; forget them so they neither leak
            // nor keep claiming to be on screen.
            Updater.onHostDestroyed(activity);
            if (availablePromptHost.get() == activity) {
                Dialog prompt = availablePrompt.get();
                forgetPrompt();
                dismissQuietly(prompt);
            }
        }

        @Override public void onActivityCreated(Activity activity, Bundle state) {}
        @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    }

    /**
     * Run an on-demand check (from the settings menu), regardless of the
     * auto-update toggle or whether a check already ran this process. Always
     * tells the user the result. With an update already under way it brings that
     * one back (its progress page, or Android's install confirmation) instead of
     * starting a second.
     */
    public static void checkNow(Context context) {
        if (context == null) return;
        discardLeftovers(context.getApplicationContext());
        Updater running = Updater.live();
        if (running != null) {
            running.reattach(context);
            return;
        }
        // The channel is the written preference: a beta switch flipped on the page
        // only counts once Done writes it. Say so rather than check the "wrong" one.
        boolean draftDiffers = Config.isBetaUpdatesEnabled() != Config.isBetaUpdatesCommitted();
        Toast.makeText(context, draftDiffers
                ? "Checking for updates… The beta setting applies after Done."
                : "Checking for updates…", Toast.LENGTH_SHORT).show();
        new Thread(new UpdateChecker(context, true), "FeurStagram-update-check").start();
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
     * One manifest read as a release, every field from that same body so the
     * version, the APK and its checksum can never come from different channels.
     * Null when the body is missing or unusable.
     */
    static Release parseRelease(String body, boolean beta, boolean betaAllowed, boolean clone) {
        if (!hasUsableReleaseMetadata(body)) return null;
        Release release = new Release(extractCustomVersionCode(body), extractCustomVersionName(body),
                extractCustomReleaseNotes(body), apkUrlFor(body, clone), -1L,
                extractCustomSha256(body), beta, betaAllowed);
        release.minSupported = intField(body, "\"minSupportedVersionCode\"");
        return release;
    }

    /**
     * The one release to offer. The stable channel is always a candidate; the
     * beta one is an extra candidate when beta builds are allowed, never a
     * replacement: the highest version code wins, and a tie goes to stable. A
     * beta manifest left behind by a newer stable (beta 1.2.0-beta.1 while
     * stable is at 1.2.0) used to hide that stable from beta users entirely.
     */
    static Release chooseRelease(String stableBody, String betaBody, boolean betaAllowed, boolean clone) {
        Release stable = parseRelease(stableBody, false, betaAllowed, clone);
        Release beta = betaAllowed ? parseRelease(betaBody, true, true, clone) : null;
        if (beta != null && (stable == null || beta.versionCode > stable.versionCode)) return beta;
        return stable;
    }

    /**
     * Fetch the manifests of the allowed channels and choose between them. One
     * unreachable manifest does not fail the check when the other answered (a
     * missing beta manifest is the normal state between betas). Null when every
     * manifest that answered was unusable.
     */
    private static Release fetchRelease(boolean betaAllowed, boolean clone) throws Exception {
        String stableBody = null;
        String betaBody = null;
        Exception failure = null;
        try {
            stableBody = fetch(STABLE_UPDATE_JSON_URL);
        } catch (Exception e) {
            failure = e;
            Log.i(LOG_TAG, "stable manifest unavailable: " + e);
        }
        if (betaAllowed) {
            try {
                betaBody = fetch(BETA_UPDATE_JSON_URL);
            } catch (Exception e) {
                if (failure == null) failure = e;
                Log.i(LOG_TAG, "beta manifest unavailable: " + e);
            }
        }
        Release release = chooseRelease(stableBody, betaBody, betaAllowed, clone);
        if (release == null && stableBody == null && betaBody == null && failure != null) throw failure;
        return release;
    }

    /** Logcat tag of the update flow: {@code adb logcat -s FeurUpdate}. */
    private static final String LOG_TAG = "FeurUpdate";

    @Override
    public void run() {
        Handler ui = new Handler(Looper.getMainLooper());
        try {
            // Snapshot of the channel this check answers for. The release carries
            // it, and is dropped wherever it no longer matches the preference.
            boolean betaAllowed = Config.isBetaUpdatesCommitted();
            Release release = fetchRelease(betaAllowed, isCloneBuild(context));
            if (release == null) {
                Log.w(LOG_TAG, "manifest unusable");
                if (manual) ui.post(() -> toast("Update check failed"));
                return;
            }
            Log.i(LOG_TAG, "remote " + release.tag + " (" + release.versionCode + ", "
                    + (release.beta ? "beta" : "stable") + "), installed "
                    + CURRENT_CUSTOM_VERSION_NAME + " (" + CURRENT_CUSTOM_VERSION_CODE + ")"
                    + (release.apkUrl == null ? ", no installable asset" : ""));

            if (release.isNewerThanInstalled()) {
                // Remembered across launches: the profile button's red dot and the
                // settings' "Update available" row keep saying so until it is in.
                rememberPending(release);
                ui.post(() -> {
                    Context target = manual ? context : foregroundActivity.get();
                    if (isAlive(target)) offer((Activity) target, release, manual);
                });
            } else {
                // Nothing newer for this channel (a beta left behind, a release
                // pulled): no dot for an update that is not on offer any more.
                clearPending();
                if (manual) {
                    ui.post(() -> toast("FeurStagram is up to date (" + CURRENT_CUSTOM_VERSION_NAME
                            + ", server offers " + release.tag + ")"));
                }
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

    /**
     * Show a release found by a check, unless it is no longer the answer. Main
     * thread. An update already under way always wins: an automatic check stays
     * silent, a manual one brings that update back on screen.
     */
    private static void offer(Activity activity, Release release, boolean manual) {
        Updater running = Updater.live();
        if (running != null) {
            if (manual) running.reattach(activity);
            return;
        }
        if (!release.matchesChannel(Config.isBetaUpdatesCommitted())) {
            // The channel changed while the manifests were in flight: this result
            // answers a question nobody asks anymore. Ask the current one.
            new Thread(new UpdateChecker(activity, manual), "FeurStagram-update-check").start();
            return;
        }
        if (!release.isNewerThanInstalled()) return;
        Dialog existing = availablePrompt.get();
        if (existing != null && existing.isShowing()) {
            Release shown = availableRelease;
            if (shown != null && shown.versionCode >= release.versionCode
                    && shown.betaAllowed == release.betaAllowed) {
                return; // the page on screen already offers this (or better)
            }
            forgetPrompt();
            dismissQuietly(existing);
        }
        // An automatic check comes back on every return to the app: the page itself
        // comes at most once a day per version, the dot says the rest. A required
        // update is not optional, so it is not held back.
        if (!manual && !release.installedIsUnsupported()) {
            SharedPreferences prefs = Config.prefs();
            if (prefs != null && !promptDue(System.currentTimeMillis(),
                    prefs.getLong(KEY_PROMPT_AT, 0L), prefs.getInt(KEY_PROMPT_CODE, 0), release.versionCode)) {
                return;
            }
            if (prefs != null) {
                prefs.edit().putLong(KEY_PROMPT_AT, System.currentTimeMillis())
                        .putInt(KEY_PROMPT_CODE, release.versionCode).apply();
            }
        }
        showPrompt(activity, release, CURRENT_CUSTOM_VERSION_NAME);
    }

    // --- The update waiting to be installed -------------------------------------

    static final String KEY_PENDING_CODE = "update_pending_code";
    static final String KEY_PENDING_NAME = "update_pending_name";
    static final String KEY_PENDING_BETA_ALLOWED = "update_pending_beta_allowed";
    static final String KEY_PROMPT_AT = "update_prompt_at";
    static final String KEY_PROMPT_CODE = "update_prompt_code";
    /** The automatic "Update available" page comes back at most this often for one version. */
    static final long PROMPT_INTERVAL_MS = 24L * 60 * 60 * 1000;

    /**
     * Whether the automatic page may show {@code code} now, given when it last
     * showed and for which version. A newer version is news at once; a clock set
     * back (now before the last time) does not hold the page back forever.
     */
    static boolean promptDue(long now, long lastAt, int lastCode, int code) {
        if (code != lastCode) return true;
        if (now < lastAt) return true;
        return now - lastAt >= PROMPT_INTERVAL_MS;
    }

    static void rememberPending(Release release) {
        SharedPreferences prefs = Config.prefs();
        if (prefs == null || release == null) return;
        prefs.edit()
                .putInt(KEY_PENDING_CODE, release.versionCode)
                .putString(KEY_PENDING_NAME, release.tag)
                .putBoolean(KEY_PENDING_BETA_ALLOWED, release.betaAllowed)
                .apply();
    }

    static void clearPending() {
        SharedPreferences prefs = Config.prefs();
        if (prefs == null || !prefs.contains(KEY_PENDING_CODE)) return;
        prefs.edit().remove(KEY_PENDING_CODE).remove(KEY_PENDING_NAME).remove(KEY_PENDING_BETA_ALLOWED).apply();
    }

    /**
     * Whether a check found an update that is still not installed, for the
     * channel in force. Read on every layout pass by the profile button: it only
     * reads preferences, which are in memory. The installed build constants
     * settle it once the update is in; a channel changed since the check (beta
     * builds turned off after a beta was found) drops it until the next check.
     */
    static boolean hasPendingUpdate() {
        SharedPreferences prefs = Config.prefs();
        if (prefs == null) return false;
        int code = prefs.getInt(KEY_PENDING_CODE, 0);
        if (code <= CURRENT_CUSTOM_VERSION_CODE) return false;
        return prefs.getBoolean(KEY_PENDING_BETA_ALLOWED, false) == Config.isBetaUpdatesCommitted();
    }

    /** The version the pending update installs, as the server names it. */
    static String pendingUpdateName() {
        SharedPreferences prefs = Config.prefs();
        String name = prefs == null ? null : prefs.getString(KEY_PENDING_NAME, null);
        return name == null ? "update" : name;
    }

    /** An update is downloading or waiting for Android's confirmation. */
    static boolean isUpdating() {
        return Updater.live() != null;
    }

    private static boolean isAlive(Context context) {
        return context instanceof Activity
                && !((Activity) context).isFinishing() && !((Activity) context).isDestroyed();
    }

    private static void dismissQuietly(Dialog dialog) {
        if (dialog == null) return;
        try {
            dialog.dismiss();
        } catch (Throwable ignored) {
        }
    }

    private static void forgetPrompt() {
        availablePrompt.clear();
        availablePromptHost.clear();
        availableRelease = null;
    }

    private static File updateFile(Context app) {
        File dir = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        return dir == null ? null : new File(dir, UPDATE_FILE_NAME);
    }

    /**
     * Clear what an earlier process of the app left of an update, once per
     * process and before any update of this one exists. Nothing of it can still
     * complete: the status receiver and the confirmation intent died with that
     * process. Left alone, a committed session could re-raise its confirmation
     * later, the "Updating" notification stayed ongoing with a dead Cancel, and a
     * partial APK lingered. The automatic check then offers whatever is current
     * for the channel as it is now.
     */
    private static void discardLeftovers(Context app) {
        if (leftoversDiscarded || app == null) return;
        leftoversDiscarded = true;
        if (Updater.live() != null) return;
        try {
            Updater.abandonOwnSessions(app.getPackageManager().getPackageInstaller());
        } catch (Throwable ignored) {
        }
        Updater.cancelNotification(app);
        try {
            File leftover = updateFile(app);
            if (leftover != null && leftover.exists()) leftover.delete();
        } catch (Throwable ignored) {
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
        return intField(json, "\"versionCode\"");
    }

    /** The non-negative integer value that follows {@code key}, or 0. */
    private static int intField(String json, String key) {
        if (json == null) return 0;
        int at = json.indexOf(key);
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
    private static boolean isCloneBuild(Context context) {
        String pkg = context == null ? null : context.getPackageName();
        return pkg != null && !"com.instagram.android".equals(pkg);
    }

    /**
     * Everything the prompt and the download need about the release on offer,
     * read from one manifest. Immutable: it travels from the check to the
     * prompt, the download and the install unchanged.
     */
    static final class Release {
        final int versionCode;
        final String tag;
        final String notes;
        /** Trusted (HTTPS) download URL for this build, or null: no in-app install. */
        final String apkUrl;
        final long size;
        /** Expected SHA-256 of the APK, hex, or null when the manifest gives none. */
        final String sha256;
        /** Read from the beta manifest. */
        final boolean beta;
        /** Whether beta builds were allowed when this release was chosen. */
        final boolean betaAllowed;
        /**
         * The oldest version code still supported ({@code minSupportedVersionCode}
         * of the manifest), or 0. Set when Instagram's servers or a broken patch
         * leave older builds unusable, so the prompt says it is not optional.
         */
        int minSupported;

        Release(int versionCode, String tag, String notes, String apkUrl, long size, String sha256,
                boolean beta, boolean betaAllowed) {
            this.versionCode = versionCode;
            this.tag = tag;
            this.notes = notes;
            this.apkUrl = apkUrl;
            this.size = size;
            this.sha256 = sha256;
            this.beta = beta;
            this.betaAllowed = betaAllowed;
        }

        /** The running build is older than the oldest one the release still supports. */
        boolean installedIsUnsupported() {
            return minSupported > CURRENT_CUSTOM_VERSION_CODE;
        }

        /** The build constants are the only truth about what is installed. */
        boolean isNewerThanInstalled() {
            return versionCode > CURRENT_CUSTOM_VERSION_CODE;
        }

        /** Chosen under the channel setting that is in force now: still the answer. */
        boolean matchesChannel(boolean betaAllowedNow) {
            return betaAllowed == betaAllowedNow;
        }

        /** May still be installed: a beta build only while beta builds are allowed. */
        boolean isAllowed(boolean betaAllowedNow) {
            return !beta || betaAllowedNow;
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
        showWhatsNew(context, CURRENT_CUSTOM_VERSION_NAME, CURRENT_CUSTOM_RELEASE_NOTES, null);
    }

    /** Development hook: show the latest release's notes on demand. */
    static void showLatestNotes(final Context context) {
        new Thread(() -> {
            try {
                Release latest = fetchRelease(Config.isBetaUpdatesCommitted(), isCloneBuild(context));
                if (latest == null || latest.notes == null) return;
                new Handler(Looper.getMainLooper())
                        .post(() -> showWhatsNew(context, latest.tag, latest.notes, null));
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

    /**
     * @param offer the release this page can install (from "Details" of an
     *              available update), or null for notes only. It is handed to the
     *              updater as is, with its version and channel.
     */
    private static void showWhatsNew(Context context, String version, String notes, Release offer) {
        if (context == null) return;
        final List<String> sections = splitReleaseSections(notes);
        final int[] index = {0};
        final String apkUrl = offer == null ? null : offer.apkUrl;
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
                        Updater.start(context, offer);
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

    private static void showPrompt(Activity context, Release release, String installed) {
        try {
            Settings.Page page = Settings.newPage(context);
            Settings.addPageTitle(page, release.installedIsUnsupported() ? "Update required" : "Update available",
                    "FeurStagram " + release.tag + "  ·  you have " + installed);
            if (release.installedIsUnsupported()) {
                TextView warning = new TextView(context);
                Settings.body(warning);
                warning.setTextColor(Settings.ON_SURFACE);
                warning.setText("FeurStagram " + installed + " is no longer supported: Instagram changed in a way "
                        + "this version can't follow, so blocks may stop working or the app may not load. "
                        + "Update to keep it working; your settings are kept.");
                page.content.addView(warning, marginParams(context,
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 16));
            }

            final Dialog dialog = Settings.newPageDialog(context, page.root);
            dialog.setOnDismissListener(d -> {
                if (availablePrompt.get() == dialog) forgetPrompt();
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
                    showWhatsNew(context, release.tag, release.notes, canInstall ? release : null);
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
            availablePromptHost = new WeakReference<>(context);
            availableRelease = release;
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
     * One update attempt, from the tap on Update to Android's final verdict on
     * the install, and the single source of truth about it: at most one exists
     * per process ({@link #current}), and it is released only by a terminal
     * outcome — cancel, failure, the channel turning it down, or the installer's
     * final status. It owns the download thread, the notification, the installer
     * session and the confirmation; the progress page is only a view of it, which
     * can be closed, lost with its activity and attached again.
     *
     * It used to end at {@code session.commit()}, before the user had answered
     * Android: the next check offered the same update again, and that second
     * attempt abandoned the first session, whose late "aborted" status then
     * cleared the in-flight flag of the second.
     */
    private static final class Updater {

        /** Ongoing-download notification. One at a time, so one id is enough. */
        private static final int NOTIFICATION_ID = 0x4645_5552;
        private static final String CHANNEL_ID = "feurstagram_update";
        private static final String CANCEL_ACTION = "com.feurstagram.extension.UPDATE_CANCEL";

        private enum Phase { DOWNLOADING, STAGING, AWAITING_CONFIRMATION }

        private static final Object LOCK = new Object();
        /** The attempt of this process, or null. Guarded by {@link #LOCK}. */
        private static Updater current;

        private final Context app;
        private final Release release;
        private final Handler ui = new Handler(Looper.getMainLooper());

        private volatile Phase phase = Phase.DOWNLOADING;
        private volatile boolean cancelled;
        /** The committed installer session, or -1 before the commit. */
        private volatile int sessionId = -1;
        private volatile BroadcastReceiver cancelReceiver;
        private volatile BroadcastReceiver installReceiver;
        private long lastNotified;

        // Last known progress, so a page attached later starts where the download is.
        private volatile String statusText = "Starting download…";
        private volatile String detailText = "";
        private volatile int permille = -1;

        // Main thread only.
        private Activity host;
        private Dialog dialog;
        private ProgressBar bar;
        private TextView status;
        private TextView detail;
        /** Android's confirmation for the committed session, once it asked for it. */
        private Intent confirmIntent;
        private boolean confirmLaunched;

        private Updater(Context context, Release release) {
            this.app = context.getApplicationContext();
            this.release = release;
            this.detailText = release.size > 0 ? "0 B / " + human(release.size) : "";
        }

        /**
         * Start an update, or bring back the one already under way: the same
         * release tapped again, from another page or another activity, never
         * creates a second download or a second session. Main thread.
         */
        static void start(Context context, Release release) {
            Updater running = live();
            if (running != null) {
                running.reattach(context);
                return;
            }
            if (!release.isNewerThanInstalled()) return;
            if (!release.matchesChannel(Config.isBetaUpdatesCommitted())) {
                // Offered under the other channel setting: it may no longer be the
                // release to install (or be allowed at all). Ask again.
                Toast.makeText(context, "Update channel changed, checking again…", Toast.LENGTH_SHORT).show();
                new Thread(new UpdateChecker(context, true), "FeurStagram-update-check").start();
                return;
            }
            Updater updater = new Updater(context, release);
            synchronized (LOCK) {
                current = updater;
            }
            updater.registerCancelAction();
            updater.attachPage(context);
            new Thread(updater::download, "feurstagram-update").start();
        }

        /**
         * The attempt under way, if any. One waiting on a session that no longer
         * exists (its final status never reached us) is closed here rather than
         * blocking every later update. Main thread.
         */
        static Updater live() {
            Updater attempt;
            synchronized (LOCK) {
                attempt = current;
            }
            if (attempt != null && attempt.phase == Phase.AWAITING_CONFIRMATION && !attempt.sessionAlive()) {
                Log.i(LOG_TAG, "install session " + attempt.sessionId + " is gone, closing the attempt");
                attempt.end();
                return null;
            }
            return attempt;
        }

        /** An activity came to the front: the deferred confirmation can show. */
        static void onForeground(Activity activity) {
            Updater attempt;
            synchronized (LOCK) {
                attempt = current;
            }
            if (attempt != null) attempt.showConfirmation(activity);
        }

        /** The page dies with its activity; the attempt carries on without it. */
        static void onHostDestroyed(Activity activity) {
            Updater attempt;
            synchronized (LOCK) {
                attempt = current;
            }
            if (attempt != null && attempt.host == activity) attempt.detachPage();
        }

        private boolean isCurrent() {
            synchronized (LOCK) {
                return current == this;
            }
        }

        /**
         * The user asked for this update again (Update, Check for updates): show
         * where it is. Main thread.
         */
        void reattach(Context context) {
            if (phase == Phase.AWAITING_CONFIRMATION) {
                if (confirmIntent == null) {
                    Toast.makeText(context, "Waiting for Android's install prompt…", Toast.LENGTH_SHORT).show();
                    return;
                }
                // The user is back in the app and asking: the confirmation is no
                // longer in front of them. Same session, same prompt — no new one.
                confirmLaunched = false;
                showConfirmation(isAlive(context) ? (Activity) context : foregroundActivity.get());
                return;
            }
            // Moves the page here when it is on another activity (another
            // instance, another task): the user sees it where they asked.
            attachPage(context);
            if (dialog == null) {
                Toast.makeText(context, "An update is already in progress", Toast.LENGTH_SHORT).show();
            }
        }

        /** Close this attempt for good. Idempotent, any thread. */
        private void end() {
            synchronized (LOCK) {
                if (current == this) current = null;
            }
            cancelNotification(app);
            unregister(cancelReceiver);
            cancelReceiver = null;
            unregister(installReceiver);
            installReceiver = null;
            ui.post(this::detachPage);
        }

        private void unregister(BroadcastReceiver receiver) {
            if (receiver == null) return;
            try {
                app.unregisterReceiver(receiver);
            } catch (Throwable ignored) {
            }
        }

        private void detachPage() {
            Dialog d = dialog;
            dialog = null;
            bar = null;
            status = null;
            detail = null;
            host = null;
            dismissQuietly(d);
        }

        // --- the progress page ---

        /** Show the progress page on {@code context}, at the current progress. Main thread. */
        private void attachPage(Context context) {
            if (!isAlive(context) || phase == Phase.AWAITING_CONFIRMATION) return;
            if (dialog != null) {
                if (dialog.isShowing() && host == context) return;
                detachPage();
            }
            Activity activity = (Activity) context;
            try {
                Settings.Page page = Settings.newPage(activity);
                Settings.addPageTitle(page, "Updating FeurStagram",
                        "FeurStagram " + release.tag);

                LinearLayout block = new LinearLayout(activity);
                block.setOrientation(LinearLayout.VERTICAL);
                block.setBackground(Settings.roundedRect(Settings.SURFACE_CONTAINER, 24f, activity));
                int pad = Settings.dp(activity, 24);
                block.setPadding(pad, pad, pad, pad);
                page.content.addView(block, marginParams(activity,
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20));

                TextView statusView = new TextView(activity);
                statusView.setText(cancelled ? "Cancelling…" : statusText);
                Settings.titleLarge(statusView);
                statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
                block.addView(statusView);

                ProgressBar barView = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
                barView.setMax(1000);
                barView.setProgressDrawable(progressTrack(activity));
                barView.setIndeterminateTintList(ColorStateList.valueOf(Settings.PRIMARY));
                int at = permille;
                barView.setIndeterminate(at < 0);
                if (at >= 0) barView.setProgress(at);
                block.addView(barView, marginParams(activity, ViewGroup.LayoutParams.MATCH_PARENT,
                        Settings.dp(activity, 10), 20));

                TextView detailView = new TextView(activity);
                detailView.setText(detailText);
                Settings.body(detailView);
                detailView.setPadding(0, Settings.dp(activity, 14), 0, 0);
                block.addView(detailView);

                TextView hint = new TextView(activity);
                hint.setText("You can leave this page — the download carries on in a notification.");
                Settings.body(hint);
                page.content.addView(hint, marginParams(activity,
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 20));

                Button cancel = Settings.makeButton(activity, "Cancel download", 0, Settings.ON_SURFACE, false);
                cancel.setBackground(Settings.outlined(activity, Settings.OUTLINE_VARIANT));
                cancel.setOnClickListener(v -> requestCancel());
                page.addAction(cancel);

                Dialog d = Settings.newPageDialog(activity, page.root);
                // Leaving the page only detaches the UI: the thread and the
                // notification carry the download on.
                d.setOnCancelListener(x -> {
                    if (dialog == d) detachPage();
                    if (!cancelled && isCurrent()) {
                        Toast.makeText(app, "Download continues in the notification",
                                Toast.LENGTH_SHORT).show();
                    }
                });
                d.show();
                dialog = d;
                bar = barView;
                status = statusView;
                detail = detailView;
                host = activity;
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
            if (phase == Phase.AWAITING_CONFIRMATION) return; // Android's prompt owns it now
            cancelled = true;
            ui.post(() -> {
                if (status != null) status.setText("Cancelling…");
            });
        }

        /** A Cancel the user can reach from the shade once the page is gone. */
        private void registerCancelAction() {
            try {
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context c, Intent intent) {
                        if (isCurrent()) requestCancel();
                    }
                };
                IntentFilter filter = new IntentFilter(CANCEL_ACTION);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    app.registerReceiver(receiver, filter);
                }
                cancelReceiver = receiver;
            } catch (Throwable ignored) {
                cancelReceiver = null;
            }
        }

        static void cancelNotification(Context app) {
            try {
                NotificationManager manager = app.getSystemService(NotificationManager.class);
                if (manager != null) manager.cancel(NOTIFICATION_ID);
            } catch (Throwable ignored) {
            }
        }

        private void notifyProgress(String text, long done, long total, boolean force) {
            // Only the live attempt, and only while it downloads or stages: a late
            // post after the end would leave an ongoing notification nobody clears.
            if (!isCurrent() || phase == Phase.AWAITING_CONFIRMATION) return;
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
            statusText = text;
            ui.post(() -> {
                if (status != null && !cancelled) status.setText(text);
            });
            notifyProgress(text, 0, 0, true);
        }

        private void setProgress(long done, long total) {
            final String text = total > 0
                    ? human(done) + " / " + human(total) + "  ·  " + (done * 100L / total) + "%"
                    : human(done);
            detailText = text;
            if (total > 0) permille = (int) (done * 1000L / total);
            ui.post(() -> {
                if (bar == null || detail == null) return;
                if (total > 0 && bar.isIndeterminate()) bar.setIndeterminate(false);
                if (total > 0) bar.setProgress((int) (done * 1000L / total));
                detail.setText(text);
            });
            notifyProgress(text, done, total, false);
        }

        private void abort(String message) {
            end();
            ui.post(() -> Toast.makeText(app, message, Toast.LENGTH_SHORT).show());
        }

        private void fail(String message) {
            end();
            ui.post(() -> {
                Toast.makeText(app, message + " Opening release page…", Toast.LENGTH_LONG).show();
                openReleasePage(app);
            });
        }

        /**
         * Whether this release may still be installed. A beta build stops as soon
         * as beta builds are turned off, wherever the attempt is, and a fresh
         * check offers what the stable channel has: the two never mix. A stable
         * build stays valid when beta is turned on; a newer beta, if any, is
         * offered once it is in.
         */
        private boolean stillAllowed() {
            if (release.isAllowed(Config.isBetaUpdatesCommitted())) return true;
            Log.i(LOG_TAG, "beta updates turned off, dropping " + release.tag);
            end();
            ui.post(() -> {
                Toast.makeText(app, "Beta updates are off: update stopped", Toast.LENGTH_LONG).show();
                Activity front = foregroundActivity.get();
                if (isAlive(front)) {
                    new Thread(new UpdateChecker(front, false), "FeurStagram-update-check").start();
                }
            });
            return false;
        }

        // --- download ---

        private void download() {
            File dest = null;
            HttpURLConnection connection = null;
            try {
                if (!stillAllowed()) return;
                dest = updateFile(app);
                if (dest == null) throw new IllegalStateException("no download dir");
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
                    abort("Update cancelled");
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
                Log.w(LOG_TAG, "update download failed", t);
                if (dest != null) dest.delete();
                fail("Update download failed.");
            } finally {
                if (connection != null) connection.disconnect();
            }
        }

        // --- staging + install ---

        /**
         * Write the APK into a {@link PackageInstaller} session and commit it, which
         * makes Android ask for its install confirmation.
         *
         * Any session left over from an earlier attempt is abandoned first: only
         * one attempt exists, so any other session is stale, and a stale one
         * re-raises its own confirmation dialog — the second "update failed"
         * prompt right after a successful install. Cancel and the channel are
         * checked one last time right before the commit, the last point where the
         * attempt can still be stopped without asking Android.
         */
        private void stage(File apk) {
            phase = Phase.STAGING;
            PackageInstaller installer = app.getPackageManager().getPackageInstaller();
            abandonOwnSessions(installer);

            PackageInstaller.Session session = null;
            boolean committed = false;
            try {
                PackageInstaller.SessionParams params =
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                int id = installer.createSession(params);
                session = installer.openSession(id);

                long length = apk.length();
                long written = 0;
                try (InputStream in = new FileInputStream(apk);
                     OutputStream out = session.openWrite("feurstagram", 0, length)) {
                    byte[] buffer = new byte[131072];
                    int n;
                    while (!cancelled && (n = in.read(buffer)) > 0) {
                        out.write(buffer, 0, n);
                        written += n;
                        setProgress(written, length);
                    }
                    session.fsync(out);
                }

                if (cancelled) {
                    session.abandon();
                    apk.delete();
                    abort("Update cancelled");
                    return;
                }
                if (!stillAllowed()) {
                    session.abandon();
                    apk.delete();
                    return;
                }

                setStatus("Waiting for Android's install prompt…");

                String action = INSTALL_ACTION + "." + id;
                sessionId = id;
                registerInstallReceiver(action);
                phase = Phase.AWAITING_CONFIRMATION;

                Intent intent = new Intent(action).setPackage(app.getPackageName());
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    flags |= PendingIntent.FLAG_MUTABLE;
                }
                PendingIntent pending = PendingIntent.getBroadcast(app, id, intent, flags);
                session.commit(pending.getIntentSender());
                committed = true;

                // Android's confirmation takes over. The session holds its own copy
                // of the APK; the page and the notification have done their job.
                // The attempt itself lives on until the session's final status.
                apk.delete();
                cancelNotification(app);
                unregister(cancelReceiver);
                cancelReceiver = null;
                ui.post(this::detachPage);
            } catch (Throwable t) {
                Log.w(LOG_TAG, "staging failed", t);
                if (session != null && !committed) {
                    try {
                        session.abandon();
                    } catch (Throwable ignored) {
                    }
                }
                apk.delete();
                fail("Install failed.");
            } finally {
                if (session != null) {
                    try {
                        session.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        static void abandonOwnSessions(PackageInstaller installer) {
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

        private void abandonSession() {
            if (sessionId < 0) return;
            try {
                app.getPackageManager().getPackageInstaller().abandonSession(sessionId);
            } catch (Throwable ignored) {
            }
        }

        /** Whether the committed session still exists (not installed, not abandoned). */
        private boolean sessionAlive() {
            if (sessionId < 0) return true;
            try {
                return app.getPackageManager().getPackageInstaller().getSessionInfo(sessionId) != null;
            } catch (Throwable t) {
                return true;
            }
        }

        /**
         * Bridge Android's install status back to this attempt.
         *
         * {@code STATUS_PENDING_USER_ACTION} is taken <em>once</em>: the platform can
         * re-deliver it, and every delivery used to start another confirmation
         * activity — the second one surfacing after the first install had already
         * succeeded, reporting a failure for an APK that was no longer there.
         */
        private void registerInstallReceiver(String action) {
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    onInstallStatus(intent);
                }
            };
            IntentFilter filter = new IntentFilter(action);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                app.registerReceiver(receiver, filter);
            }
            installReceiver = receiver;
        }

        /** Main thread (receivers run there). */
        private void onInstallStatus(Intent intent) {
            if (!isCurrent()) return; // a closed attempt: its receiver is already gone
            int statusCode = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, Integer.MIN_VALUE);
            if (statusCode == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                if (confirmIntent != null) return; // never a second confirmation
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm == null) return;
                confirmIntent = confirm;
                showConfirmation(foregroundActivity.get());
                return;
            }
            // Terminal status: the attempt is over, whatever it says.
            end();
            if (statusCode == PackageInstaller.STATUS_SUCCESS) {
                try {
                    Toast.makeText(app, "Update installed. Restarting Instagram…", Toast.LENGTH_LONG).show();
                } catch (Throwable ignored) {
                }
                try {
                    CacheCleaner.clearAndRestart(app);
                } catch (Throwable ignored) {
                }
                return;
            }
            // A cancelled install is a choice, not an error worth a stack of
            // toasts; anything else gets the platform's own message.
            String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Toast.makeText(app,
                    statusCode == PackageInstaller.STATUS_FAILURE_ABORTED
                            ? "Update cancelled"
                            : "Update failed" + (message == null ? "" : ": " + message),
                    Toast.LENGTH_LONG).show();
        }

        /**
         * Hand the session to Android's confirmation, started from the activity
         * on screen so it sits in the app's own task: leaving the app and coming
         * back finds it still there. With no activity on screen (the app went to
         * the background before Android asked) it waits for the next resume —
         * a start from the background is silently refused since Android 10, which
         * left the update promised and never asked. Main thread.
         */
        private void showConfirmation(Activity activity) {
            if (phase != Phase.AWAITING_CONFIRMATION || confirmIntent == null || confirmLaunched) return;
            if (!release.isAllowed(Config.isBetaUpdatesCommitted())) {
                abandonSession();
                stillAllowed(); // ends the attempt and offers the stable channel
                return;
            }
            if (!isAlive(activity)) return;
            try {
                activity.startActivity(new Intent(confirmIntent));
                confirmLaunched = true;
            } catch (Throwable t) {
                Log.w(LOG_TAG, "install confirmation could not start", t);
                abandonSession();
                fail("Install failed.");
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
