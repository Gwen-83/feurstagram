package com.feurstagram.extension;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;
import android.view.View;
import android.view.ViewTreeObserver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What of Feurstagram actually works on the Instagram build that is running.
 *
 * Three kinds of evidence, each cheap enough to gather all the time:
 * <ul>
 *   <li><b>Hooks seen.</b> Every patched entry point reports itself the first
 *       time Instagram calls it ({@link #seen}). A hook never seen is not proof
 *       of a failure (its screen may not have been opened yet), but the network
 *       hook is called within seconds of any launch, so its silence is.</li>
 *   <li><b>Resource names.</b> {@link Ids} lists every view id looked up by
 *       name; one that no longer resolves means the new Instagram build changed
 *       its structure, and the feature behind it is off.</li>
 *   <li><b>Listener failures.</b> The view hiders run on every layout pass; one
 *       that throws is counted and, after a few failures, removed
 *       ({@link #guard}) so a reshaped screen never takes Instagram down.</li>
 * </ul>
 *
 * The Diagnostics page shows all of it, and its report can be copied for an
 * issue: Instagram and Feurstagram versions, build commit, every check.
 */
public final class Health {

    private Health() {}

    private static final String TAG = "FeurHealth";

    /** A patched entry point, as the user would name what it does. */
    public enum Hook {
        SETTINGS_ENTRY("Settings entry point", true),
        NETWORK("Network requests", true),
        RESPONSES("Content response filter", true),
        FEED_UNITS("Feed ads and suggestions filter", false),
        AD_MEDIA("Sponsored post detection", false),
        STORY_TRAY("Suggested stories filter", false),
        FOLLOWING_FEED("Following-only feed", false),
        LIST_UPDATES("Inbox list (Notes, Stories in Messages)", false),
        BACK_HISTORY("Back from the first tab", false),
        POPUPS("Popup hiding", false),
        DISPLAY("Colour mode", false);

        final String label;
        /** Called within seconds of any launch: never seen by then is a failure. */
        final boolean expectedAtLaunch;

        Hook(String label, boolean expectedAtLaunch) {
            this.label = label;
            this.expectedAtLaunch = expectedAtLaunch;
        }
    }

    /** How long after launch a hook "expected at launch" may stay silent. */
    private static final long LAUNCH_GRACE_MS = 30_000L;

    /** Failures before a guarded listener is removed. */
    private static final int MAX_FAILURES = 3;

    private static final long STARTED_AT = System.currentTimeMillis();
    private static final boolean[] SEEN = new boolean[Hook.values().length];
    private static final Map<String, Integer> FAILURES = Collections.synchronizedMap(new LinkedHashMap<>());
    private static final List<String> DISABLED = Collections.synchronizedList(new ArrayList<>());
    private static final Map<String, String> REFUSED = Collections.synchronizedMap(new LinkedHashMap<>());

    /**
     * A hider found its view but did not touch it, because the view no longer
     * looks like the one it was written for (see {@link Hiders}). Kept once per
     * hider, for the Diagnostics page.
     */
    static void refused(String where, String why) {
        REFUSED.putIfAbsent(where, why);
    }

    /** Called by every hook on each call: a single array write. */
    public static void seen(Hook hook) {
        SEEN[hook.ordinal()] = true;
    }

    static boolean wasSeen(Hook hook) {
        return SEEN[hook.ordinal()];
    }

    /** A hook or listener threw: counted, never rethrown. */
    static void failure(String where, Throwable t) {
        Integer count = FAILURES.get(where);
        FAILURES.put(where, count == null ? 1 : count + 1);
        Log.w(TAG, where + " failed", t);
    }

    /**
     * Wrap a layout listener that stays installed for the life of the window,
     * so an Instagram screen it no longer understands only switches that one
     * feature off. Not for listeners that remove themselves: they would remove
     * the inner listener, not this wrapper.
     */
    static ViewTreeObserver.OnGlobalLayoutListener guard(final View owner, final String name,
                                                         final ViewTreeObserver.OnGlobalLayoutListener inner) {
        return new ViewTreeObserver.OnGlobalLayoutListener() {
            private int failures;

            @Override
            public void onGlobalLayout() {
                try {
                    inner.onGlobalLayout();
                } catch (Throwable t) {
                    failure(name, t);
                    if (++failures >= MAX_FAILURES) {
                        try {
                            owner.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        } catch (Throwable ignored) {
                            // observer gone with its window
                        }
                        DISABLED.add(name);
                    }
                }
            }
        };
    }

    /** Whether a hider was switched off after errors: only a restart brings it back. */
    static boolean hasDisabled() {
        return !DISABLED.isEmpty();
    }

    // --- The report -----------------------------------------------------------

    enum Level { OK, INFO, WARNING, ERROR }

    /** One line of the Diagnostics page. */
    static final class Check {
        final Level level;
        final String label;
        final String detail;
        /** What the user can do about it, or null when there is nothing to do. */
        final String fix;

        Check(Level level, String label, String detail) {
            this(level, label, detail, null);
        }

        Check(Level level, String label, String detail, String fix) {
            this.level = level;
            this.label = label;
            this.detail = detail;
            this.fix = fix;
        }
    }

    /** How this release stands with an Instagram build, from compatibility.json. */
    enum Status {
        TESTED("Tested"),
        PARTIAL("Partially compatible"),
        UNTESTED("Not tested");

        final String label;

        Status(String label) {
            this.label = label;
        }
    }

    static Status status(String version) {
        if (!isTestedInstagram(version)) return Status.UNTESTED;
        for (String partial : BuildConfig.PARTIAL_INSTAGRAM.split(",")) {
            if (partial.trim().equals(version)) return Status.PARTIAL;
        }
        return Status.TESTED;
    }

    private static final String SEND_REPORT = "Send the diagnostics report in an issue so the patch can be updated.";

    /** The running Instagram's versionName, or null. */
    static String instagramVersion(Context context) {
        try {
            PackageManager pm = context.getPackageManager();
            return pm.getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Whether this Instagram build is one the release was checked against. */
    static boolean isTestedInstagram(String version) {
        if (version == null) return false;
        for (String tested : BuildConfig.TESTED_INSTAGRAM.split(",")) {
            if (tested.trim().equals(version)) return true;
        }
        return false;
    }

    /** Resource names of {@link Ids} that do not resolve in this build. */
    static List<Ids.Entry> missingResources(Context context) {
        List<Ids.Entry> missing = new ArrayList<>();
        if (context == null) return missing;
        for (Ids.Entry entry : Ids.ALL) {
            if (Hiders.resolveId(context, entry.name) == 0) missing.add(entry);
        }
        return missing;
    }

    /** Every check, worst first within each group. */
    static List<Check> checks(Context context) {
        List<Check> out = new ArrayList<>();
        String instagram = context == null ? null : instagramVersion(context);
        Status status = status(instagram);
        if (instagram != null && status == Status.UNTESTED) {
            out.add(new Check(Level.WARNING, "Instagram " + instagram,
                    "Not one of the builds this release was checked against ("
                            + BuildConfig.TESTED_INSTAGRAM.replace(",", ", ")
                            + "). Most features usually keep working; the checks below say which do.",
                    "If something looks off, install the Feurstagram build made for your Instagram, "
                            + "or wait for one."));
        } else if (instagram != null && status == Status.PARTIAL) {
            out.add(new Check(Level.WARNING, "Instagram " + instagram,
                    "Checked with this release, with some features known to be off (listed below).",
                    null));
        }

        for (Ids.Entry entry : missingResources(context)) {
            out.add(new Check(entry.critical ? Level.ERROR : Level.WARNING, entry.feature,
                    "Instagram no longer has the view \"" + entry.name + "\": this feature is off.",
                    entry.critical ? "Feurstagram needs an update for this Instagram. " + SEND_REPORT
                            : "Everything else keeps working. " + SEND_REPORT));
        }

        synchronized (REFUSED) {
            for (Map.Entry<String, String> refused : REFUSED.entrySet()) {
                out.add(new Check(Level.WARNING, refused.getKey(), "Not applied: " + refused.getValue(),
                        "Instagram changed this screen, so Feurstagram leaves it alone rather than hide "
                                + "the wrong thing. " + SEND_REPORT));
            }
        }

        synchronized (DISABLED) {
            for (String name : DISABLED) {
                out.add(new Check(Level.ERROR, name,
                        "Turned off after repeated errors on this Instagram build.",
                        "Restart Instagram to try it again. If it is turned off again, " + SEND_REPORT));
            }
        }
        synchronized (FAILURES) {
            for (Map.Entry<String, Integer> failure : FAILURES.entrySet()) {
                if (DISABLED.contains(failure.getKey())) continue;
                out.add(new Check(Level.WARNING, failure.getKey(),
                        failure.getValue() + " error(s) this session, recovered."));
            }
        }

        if (Block.trayEntryTypeGetter().isEmpty()) {
            out.add(new Check(Level.WARNING, Hook.STORY_TRAY.label,
                    "Not patched into this build: suggested accounts stay in the story tray.",
                    SEND_REPORT));
        }

        long elapsed = System.currentTimeMillis() - STARTED_AT;
        for (Hook hook : Hook.values()) {
            if (wasSeen(hook)) {
                out.add(new Check(Level.OK, hook.label, "Active"));
            } else if (hook.expectedAtLaunch && elapsed > LAUNCH_GRACE_MS) {
                out.add(new Check(Level.ERROR, hook.label,
                        "Never called since launch: the patch did not apply to this build.",
                        "Install the Feurstagram build made for this Instagram version. " + SEND_REPORT));
            } else {
                out.add(new Check(Level.INFO, hook.label,
                        "Not used yet this session (open the screen it acts on to check it)."));
            }
        }
        return out;
    }

    /** Count of checks at WARNING or worse. */
    static int problemCount(List<Check> checks) {
        int count = 0;
        for (Check check : checks) {
            if (check.level == Level.WARNING || check.level == Level.ERROR) count++;
        }
        return count;
    }

    /** Plain-text report, for an issue or a message. */
    static String report(Context context) {
        StringBuilder out = new StringBuilder();
        out.append("Feurstagram diagnostics report\n");
        out.append("Feurstagram: ").append(UpdateChecker.CURRENT_CUSTOM_VERSION_NAME)
                .append(" (").append(UpdateChecker.CURRENT_CUSTOM_VERSION_CODE).append(")\n");
        out.append("Build: ").append(BuildConfig.GIT_COMMIT).append(", ").append(BuildConfig.COMMIT_DATE).append('\n');
        String instagram = context == null ? null : instagramVersion(context);
        out.append("Instagram: ").append(instagram == null ? "unknown" : instagram)
                .append(" (").append(status(instagram).label.toLowerCase(java.util.Locale.ROOT)).append(")\n");
        out.append("Package: ").append(context == null ? "unknown" : context.getPackageName()).append('\n');
        out.append("Android: ").append(android.os.Build.VERSION.RELEASE)
                .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
        out.append("Uptime: ").append((System.currentTimeMillis() - STARTED_AT) / 1000).append(" s\n\n");

        out.append("Checks\n");
        for (Check check : checks(context)) {
            out.append('[').append(check.level).append("] ").append(check.label)
                    .append(": ").append(check.detail).append('\n');
            if (check.fix != null) out.append("    What to do: ").append(check.fix).append('\n');
        }

        out.append("\nIn force\n");
        out.append("Hidden now: ").append(hiddenNow().isEmpty() ? "nothing" : String.join(", ", hiddenNow()))
                .append('\n');
        out.append("Focus: ").append(Focus.isActive() ? "on, " + Focus.untilLabel() : "off").append('\n');
        out.append("Pause: ").append(Focus.isPaused() ? "on, " + Focus.pauseLabel() : "off").append('\n');
        out.append("Permanent lock: ").append(Config.isHardcoreMode() ? "on" : "off").append('\n');
        out.append("Privacy: ").append(Config.isStrictPrivacyModeEnabled() ? "very strict"
                : Config.isPrivacyModeEnabled() ? "privacy mode" : "standard").append('\n');

        out.append("\nNetwork this session\n");
        for (Block.Reason reason : Block.Reason.values()) {
            out.append(reason.label).append(": ").append(Block.blockedCount(reason)).append(" blocked\n");
        }
        out.append("Tracking-like requests let through: ").append(Block.letThroughCount()).append('\n');
        for (String path : Block.letThroughPaths()) out.append("    ").append(path).append('\n');

        List<String> history = history();
        if (!history.isEmpty()) {
            out.append("\nRecent changes\n");
            for (String line : history) out.append(line).append('\n');
        }
        return out.toString();
    }

    /** Labels of the surfaces hidden right now: settings, focus and pause together. */
    static List<String> hiddenNow() {
        List<String> out = new ArrayList<>();
        for (Registry.Toggle toggle : Registry.TOGGLES) {
            if (!toggle.isSurface()) continue;
            boolean value = toggle.key.startsWith("nav_show_") ? Config.isNavTabShown(toggle.key)
                    : Config.getBlocked(toggle.key, Config.getConfigured(toggle.key));
            if (Config.hidesSurface(toggle.key, value)) out.add(toggle.label);
        }
        return out;
    }

    // --- What was applied and refused ---------------------------------------------

    static final String KEY_HISTORY = "history";
    static final int MAX_HISTORY = 15;

    /**
     * Note something the user applied (Done, a preset, an import, focus, a
     * pause), and what the permanent lock refused, newest first. Kept on the
     * phone; the Diagnostics page and its report show it.
     */
    static void record(String line) {
        try {
            android.content.SharedPreferences prefs = Config.prefs();
            if (prefs == null || line == null) return;
            String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                    .format(new java.util.Date(Focus.sClock.wallMillis()));
            List<Object> lines = new ArrayList<>();
            lines.add(stamp + "  " + line);
            for (String old : history()) {
                if (lines.size() >= MAX_HISTORY) break;
                lines.add(old);
            }
            prefs.edit().putString(KEY_HISTORY, Json.write(lines)).apply();
        } catch (Throwable t) {
            // a history is never worth a crash
        }
    }

    static List<String> history() {
        List<String> out = new ArrayList<>();
        android.content.SharedPreferences prefs = Config.prefs();
        String raw = prefs == null ? null : prefs.getString(KEY_HISTORY, null);
        if (raw == null) return out;
        try {
            Object parsed = Json.parse(raw);
            if (parsed instanceof List) {
                for (Object line : (List<?>) parsed) if (line instanceof String) out.add((String) line);
            }
        } catch (Json.ParseException ignored) {
            // a damaged history reads as empty
        }
        return out;
    }

    /**
     * Once per Instagram version: the first launch on a build this release was
     * not checked against, or only partly, says so, pointing at Diagnostics.
     */
    static void noteInstagramVersion(Context context) {
        try {
            String version = instagramVersion(context);
            if (version == null || version.equals(Config.getLastInstagramVersion())) return;
            Config.setLastInstagramVersion(version);
            Status status = status(version);
            if (status != Status.TESTED) {
                android.widget.Toast.makeText(context,
                        (status == Status.PARTIAL
                                ? "Some Feurstagram features are off on Instagram " + version
                                : "Feurstagram has not been tested with Instagram " + version)
                                + ". See Settings › Diagnostics.",
                        android.widget.Toast.LENGTH_LONG).show();
            }
        } catch (Throwable t) {
            failure("Version check", t);
        }
    }
}
