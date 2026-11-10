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
 * The Compatibility page shows all of it, and its report can be copied for an
 * issue: Instagram and Feurstagram versions, build commit, every check.
 */
public final class Health {

    private Health() {}

    private static final String TAG = "FeurHealth";

    /** A patched entry point, as the user would name what it does. */
    public enum Hook {
        SETTINGS_ENTRY("Settings entry point", true),
        NETWORK("Network blocking", true),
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

    // --- The report -----------------------------------------------------------

    enum Level { OK, INFO, WARNING, ERROR }

    /** One line of the Compatibility page. */
    static final class Check {
        final Level level;
        final String label;
        final String detail;

        Check(Level level, String label, String detail) {
            this.level = level;
            this.label = label;
            this.detail = detail;
        }
    }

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
        if (instagram != null && !isTestedInstagram(instagram)) {
            out.add(new Check(Level.WARNING, "Instagram " + instagram,
                    "Not one of the builds this release was checked against ("
                            + BuildConfig.TESTED_INSTAGRAM.replace(",", ", ")
                            + "). Most features usually keep working; the checks below say which do."));
        }

        for (Ids.Entry entry : missingResources(context)) {
            out.add(new Check(entry.critical ? Level.ERROR : Level.WARNING, entry.feature,
                    "Instagram no longer has the view \"" + entry.name + "\": this feature is off."));
        }

        synchronized (DISABLED) {
            for (String name : DISABLED) {
                out.add(new Check(Level.ERROR, name,
                        "Turned off after repeated errors on this Instagram build."));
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
                    "Not patched into this build: suggested accounts stay in the story tray."));
        }

        long elapsed = System.currentTimeMillis() - STARTED_AT;
        for (Hook hook : Hook.values()) {
            if (wasSeen(hook)) {
                out.add(new Check(Level.OK, hook.label, "Active"));
            } else if (hook.expectedAtLaunch && elapsed > LAUNCH_GRACE_MS) {
                out.add(new Check(Level.ERROR, hook.label,
                        "Never called since launch: the patch did not apply to this build."));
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
        out.append("Feurstagram compatibility report\n");
        out.append("Feurstagram: ").append(UpdateChecker.CURRENT_CUSTOM_VERSION_NAME)
                .append(" (").append(UpdateChecker.CURRENT_CUSTOM_VERSION_CODE).append(")\n");
        out.append("Build: ").append(BuildConfig.GIT_COMMIT).append(", ").append(BuildConfig.COMMIT_DATE).append('\n');
        String instagram = context == null ? null : instagramVersion(context);
        out.append("Instagram: ").append(instagram == null ? "unknown" : instagram)
                .append(isTestedInstagram(instagram) ? " (tested)" : " (not tested)").append('\n');
        out.append("Package: ").append(context == null ? "unknown" : context.getPackageName()).append('\n');
        out.append("Android: ").append(android.os.Build.VERSION.RELEASE)
                .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
        out.append("Uptime: ").append((System.currentTimeMillis() - STARTED_AT) / 1000).append(" s\n\n");
        for (Check check : checks(context)) {
            out.append('[').append(check.level).append("] ").append(check.label)
                    .append(": ").append(check.detail).append('\n');
        }
        return out.toString();
    }

    /**
     * Once per Instagram version: the first launch on a build this release was
     * not checked against says so, pointing at the Compatibility page.
     */
    static void noteInstagramVersion(Context context) {
        try {
            String version = instagramVersion(context);
            if (version == null || version.equals(Config.getLastInstagramVersion())) return;
            Config.setLastInstagramVersion(version);
            if (!isTestedInstagram(version)) {
                android.widget.Toast.makeText(context,
                        "Feurstagram has not been tested with Instagram " + version
                                + ". See Settings › Compatibility if something looks off.",
                        android.widget.Toast.LENGTH_LONG).show();
            }
        } catch (Throwable t) {
            failure("Version check", t);
        }
    }
}
