package com.feurstagram.extension;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime configuration backed by SharedPreferences ("feurstagram_prefs").
 *
 * Independent block toggles (feed, explore, reels, stories, instants, notes,
 * suggested, ads) plus the permanent "hardcore" lock. The application Context
 * is resolved reflectively so no patched class needs to hand us one.
 */
public final class Config {

    private static final String PREFS = "feurstagram_prefs";

    /**
     * Set once any setting changes in this process. While true, leaving the
     * settings page forces a clean restart instead of returning to a stale UI.
     * Cleared implicitly on every process start.
     */
    private static boolean sNeedsRestart;
    private static boolean sApplyingDefaultMode;

    /**
     * Draft values of the boolean toggles flipped on the settings page but not
     * yet confirmed with Done. {@link #getBlocked} reads them first, so the UI
     * (and the hiders behind it) preview the draft; {@link #applyPendingChanges}
     * persists them, {@link #clearPendingChanges} drops them (Back). Read from
     * the network thread too, hence the concurrent map.
     */
    private static final Map<String, Boolean> sPendingChanges = new ConcurrentHashMap<>();

    /**
     * Snapshot of every block_* toggle captured when the settings page opens.
     * The permanent lock only freezes surfaces that were already blocked at this
     * snapshot, so a mis-toggle made during the current session can still be
     * undone until Done restarts the app. Null until captureBaseline() runs.
     */
    private static HashMap<String, Boolean> sBaseline;

    private Config() {}

    /** Resolve the process Application context via ActivityThread, or null. */
    public static Context getAppContext() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Object app = activityThread.getMethod("currentApplication").invoke(null);
            return (Context) app;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Replaces the real store in JVM unit tests, which have no Android context. */
    static SharedPreferences sPrefsOverride;

    static SharedPreferences prefs() {
        if (sPrefsOverride != null) return sPrefsOverride;
        Context context = getAppContext();
        return context == null ? null : context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * The effective value of a toggle: what the app applies right now. A running
     * focus session or window hides its surfaces whatever the toggle says; a
     * pause shows the rest of them until it ends. Focus wins over a pause.
     */
    public static boolean getBlocked(String key, boolean defaultValue) {
        if (key == null) return defaultValue;
        if (Focus.forces(key)) return true;
        if (Focus.pauseReveals(key)) return false;
        return getConfigured(key, defaultValue);
    }

    /** The value the user configured (draft, else stored, else default), ignoring focus. */
    static boolean getConfigured(String key, boolean defaultValue) {
        if (key == null) return defaultValue;
        Boolean pending = sPendingChanges.get(key);
        if (pending != null) return pending;
        SharedPreferences prefs = prefs();
        return prefs == null ? defaultValue : prefs.getBoolean(key, defaultValue);
    }

    /**
     * {@link #getConfigured(String, boolean)} with the registry's default; a finer
     * toggle that was never set follows its parent.
     */
    static boolean getConfigured(String key) {
        Registry.Toggle toggle = Registry.find(key);
        if (toggle == null) return getConfigured(key, false);
        boolean fallback = toggle.parent != null ? getConfigured(toggle.parent) : toggle.defaultValue;
        return getConfigured(key, fallback);
    }

    /** Whether the key has a stored value (not just a default). */
    static boolean isStored(String key) {
        SharedPreferences prefs = prefs();
        return prefs != null && key != null && prefs.contains(key);
    }

    /** Many writes as one: the preset bookkeeping runs once, at the end. */
    static void beginBulkWrite() {
        sApplyingDefaultMode = true;
    }

    static void endBulkWrite() {
        sApplyingDefaultMode = false;
        persistDefaultMode("custom");
        for (String mode : new String[]{"mode1", "mode2", "mode3"}) {
            if (matchesPreset(mode)) {
                persistDefaultMode(mode);
                break;
            }
        }
    }

    /**
     * Why a toggle cannot be changed right now, as the settings page says it, or
     * null when it can. Only revealing a surface is ever refused.
     */
    static String lockReason(String key) {
        if (key == null) return null;
        if (Focus.forces(key)) {
            return "Hidden by focus " + Focus.untilLabel() + ". Focus can't be stopped early.";
        }
        if (isHardcoreMode() && isLockable(key) && wasHiddenAtBaseline(key)) {
            return "Frozen by the permanent lock. Only reinstalling Feurstagram unlocks it.";
        }
        return null;
    }

    /** Stage a toggle without writing it. */
    public static void setPendingBlocked(String key, boolean value) {
        if (key == null) return;
        sPendingChanges.put(key, value);
    }

    /**
     * Drop one draft: the row went back to the value it opened with, so there is
     * nothing to write and no reason for Done to restart the app.
     */
    public static void clearPendingChange(String key) {
        if (key != null) sPendingChanges.remove(key);
    }

    public static boolean hasPendingChanges() {
        return !sPendingChanges.isEmpty();
    }

    /**
     * One line per draft, as the settings page names it ("Reels: Shown →
     * Hidden"), so Done can say what it is about to write.
     */
    static java.util.List<String> describePendingChanges() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (Map.Entry<String, Boolean> draft : new HashMap<>(sPendingChanges).entrySet()) {
            String key = draft.getKey();
            boolean stored = storedValue(key);
            // A key toggled away and back on two pages leaves a draft equal to what is written.
            if (stored == draft.getValue()) continue;
            out.add(Registry.label(key) + ": " + Registry.describe(key, stored)
                    + " → " + Registry.describe(key, draft.getValue()));
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** What is written for a toggle, drafts ignored; an unset finer toggle follows its parent. */
    private static boolean storedValue(String key) {
        Registry.Toggle toggle = Registry.find(key);
        boolean fallback = toggle == null ? false
                : toggle.parent != null ? storedValue(toggle.parent) : toggle.defaultValue;
        SharedPreferences prefs = prefs();
        return prefs == null ? fallback : prefs.getBoolean(key, fallback);
    }

    public static void clearPendingChanges() {
        sPendingChanges.clear();
    }

    /**
     * Persist the drafts through {@link #setBlocked}, so the permanent lock and
     * the preset bookkeeping apply exactly as they do to a direct write. Marks
     * the app for a restart when at least one toggle was written.
     *
     * @return whether anything was written
     */
    public static boolean applyPendingChanges() {
        if (sPendingChanges.isEmpty()) return false;
        java.util.List<String> lines = describePendingChanges();
        HashMap<String, Boolean> drafts = new HashMap<>(sPendingChanges);
        sPendingChanges.clear();
        boolean applied = false;
        java.util.List<String> refused = new java.util.ArrayList<>();
        for (Map.Entry<String, Boolean> draft : drafts.entrySet()) {
            if (setBlocked(draft.getKey(), draft.getValue())) {
                applied = true;
            } else {
                refused.add(Registry.label(draft.getKey()));
            }
        }
        if (applied) sNeedsRestart = true;
        if (!lines.isEmpty() || !refused.isEmpty()) {
            Health.record("Saved: " + (lines.isEmpty() ? "nothing" : String.join(", ", lines))
                    + (refused.isEmpty() ? "" : ". Refused by the permanent lock: " + String.join(", ", refused)));
        }
        return applied;
    }

    /**
     * Write a toggle now. A persisted write supersedes any draft of the same key,
     * otherwise a preset applied after a toggle would be undone by Done.
     *
     * @return whether the value was written (false when the permanent lock refused it)
     */
    public static boolean setBlocked(String key, boolean value) {
        if (key == null) return false;
        sPendingChanges.remove(key);
        // Hardcore lock only forbids *revealing* a surface. Hiding one is always
        // allowed so users can still tighten. A surface may be revealed only when
        // it was already visible at the start of the current settings session
        // (undo of a mis-toggle); one hidden at session open stays frozen until a
        // reinstall.
        if (isHardcoreMode()
                && isLockable(key)
                && !hidesSurface(key, value)
                && wasHiddenAtBaseline(key)) {
            return false;
        }
        SharedPreferences prefs = prefs();
        if (prefs == null) return false;
        prefs.edit().putBoolean(key, value).apply();
        if (!sApplyingDefaultMode) {
            syncDefaultModeToCustomIfOutsidePresets();
        }
        return true;
    }

    /**
     * Toggles the permanent lock can freeze: the content blocks and the
     * navigation-bar icons. The nav icons are cosmetic, but hiding one is how
     * people cut off a surface they keep falling back into (the Direct tab's
     * search behaves like Explore), so leaving them freely re-enabled defeated
     * the lock — issue #93. "Following feed only" counts too: it is what keeps the
     * ranked feed away for people who keep the feed itself — issue #150.
     */
    public static boolean isLockable(String key) {
        return key != null && (key.startsWith("block_") || key.startsWith("nav_show_")
                || "limit_following_feed".equals(key));
    }

    /**
     * Whether this value leaves the surface hidden. The two families store
     * opposite polarities: {@code block_*} (and {@code limit_following_feed}, which
     * hides the ranked feed) is true when hidden, {@code nav_show_*} is true when
     * shown.
     */
    public static boolean hidesSurface(String key, boolean value) {
        if (key == null) return false;
        return key.startsWith("nav_show_") ? !value : value;
    }

    public static boolean isHardcoreMode() {
        return getBlocked("hardcore_mode", false);
    }

    public static void enableHardcoreMode() {
        SharedPreferences prefs = prefs();
        if (prefs == null) return;
        prefs.edit().putBoolean("hardcore_mode", true).apply();
    }

    /** Whether to check GitHub for a newer release on launch. On by default. */
    public static boolean isAutoUpdateEnabled() {
        return getBlocked("auto_update", true);
    }

    /** Whether beta / pre-release update channels are allowed. Off by default. */
    public static boolean isBetaUpdatesEnabled() {
        return getBlocked("beta_updates", false);
    }

    /**
     * The update channel the updater acts on: the written preference, never a
     * draft. A switch flipped on the settings page and then dropped with Back
     * must not have picked a release, or stopped one, in the meantime.
     */
    public static boolean isBetaUpdatesCommitted() {
        SharedPreferences prefs = prefs();
        return prefs != null && prefs.getBoolean("beta_updates", false);
    }

    /**
     * Privacy mode (level 2) cancels Instagram's logging, analytics, tracking and
     * commerce requests. On by default: telemetry is blocked unless the user lets
     * it through.
     */
    public static boolean isPrivacyModeEnabled() {
        return getBlocked("privacy_mode", true);
    }

    /**
     * Very strict privacy (level 3) also cancels performance data, uploads to Meta
     * and "seen" receipts. On by default, with level 2: every tracker on the lists
     * is blocked unless the user lowers the level.
     */
    public static boolean isStrictPrivacyModeEnabled() {
        return getBlocked("strict_privacy_mode", true);
    }

    /**
     * Whether Instagram's window is pinned to SDR (COLOR_MODE_DEFAULT) instead of
     * the HDR mode Instagram forces on some accounts. On by default: the HDR
     * window mode only lifts the black floor of the dark UI (washed-out fond) with
     * no visible benefit. Not a block_* surface, so the permanent lock ignores it.
     */
    public static boolean isForceSdr() { return getBlocked("force_sdr", true); }

    /** Whether Instagram is drawn in grayscale ({@link Grayscale}). Off by default; not a surface. */
    public static boolean isGrayscale() { return getBlocked("grayscale", false); }

    /**
     * Whether the home feed is restricted to accounts you follow (chronological
     * "Following" feed) instead of the recommended feed. Off by default. The
     * permanent lock freezes it once it is on (see {@link #isLockable}).
     */
    public static boolean isFollowingFeedOnly() {
        return getBlocked("limit_following_feed", false);
    }

    public static boolean isFeedBlocked()      { return getBlocked("block_feed", true); }
    public static boolean isExploreBlocked()   { return getBlocked("block_explore", true); }
    public static boolean isReelsBlocked()     { return getBlocked("block_reels", true); }
    /**
     * Whether the "Friends" tab and its avatar facepile are hidden from the Reels
     * viewer's header. On by default: Instagram gates that entry point behind a
     * server flag ({@code friends_lane_floating_pogs_entrypoint_enabled}) only
     * reachable from an internal developer menu, so the only way out is to drop
     * it from the view tree — issue #94.
     */
    public static boolean isFriendsLaneBlocked() { return getBlocked("block_friends_lane", true); }
    public static boolean isStoriesBlocked()   { return getBlocked("block_stories", false); }
    /** Suggested posts and units injected in the home feed; follows Suggested accounts until set. */
    public static boolean isSuggestedInFeedBlocked() {
        return getBlocked("block_suggested_feed", getConfigured("block_suggested"));
    }
    /** Suggested accounts mixed into the story tray; follows Suggested accounts until set. */
    public static boolean isSuggestedStoriesBlocked() {
        return getBlocked("block_suggested_stories", getConfigured("block_suggested"));
    }
    /** Sponsored posts and ad units of the home feed; follows Ads until set. */
    public static boolean isAdsInFeedBlocked() {
        return getBlocked("block_ads_feed", getConfigured("block_ads"));
    }
    /**
     * Instagram's own promotions ("Boost this post", "Try this feature"),
     * fetched in batches by its QuickPromotion client. On by default, with the
     * ads: the request is cancelled.
     */
    public static boolean isPromotionsBlocked() {
        return getBlocked("block_promotions", true);
    }
    /**
     * Whether the stories tray is shown at the top of the Messages inbox. Off by
     * default: it is opt-in, as it also forces the navigation layout the tray
     * stands on, loads the Home page even when the app does not start on it, and
     * reaches the story camera from Messages (see {@link MessagesStories}).
     */
    public static boolean isStoriesInMessagesShown() { return getBlocked("show_stories_in_messages", false); }
    public static boolean isInstantsBlocked()  { return getBlocked("block_instants", true); }
    public static boolean isNotesBlocked()     { return getBlocked("block_notes", true); }
    public static boolean isSuggestedBlocked() { return getBlocked("block_suggested", true); }
    public static boolean isAdsBlocked()       { return getBlocked("block_ads", true); }

    /**
     * Comment buttons, counts, previews and lists on posts, Reels and stories
     * ({@link Comments}). Off by default; a surface, so the permanent lock keeps it.
     */
    public static boolean isCommentsBlocked()  { return getBlocked("block_comments", false); }

    /**
     * Ghost mode ({@link Ghost}): three privacy choices, all off by default. Not
     * surfaces: the permanent lock never freezes them.
     */
    public static boolean isGhostDmSeen()      { return getBlocked("ghost_dm_seen", false); }
    public static boolean isGhostTyping()      { return getBlocked("ghost_typing", false); }
    public static boolean isGhostStoryViews()  { return getBlocked("ghost_story_views", false); }

    /**
     * Whether the notifications ("heart") button in the feed header is hidden.
     * Off by default: it's an opt-in distraction cut, and people expect their
     * notifications entry-point to still be there after an update.
     */
    public static boolean isNotificationsButtonBlocked() { return getBlocked("block_notifications", false); }

    /**
     * Whether the Threads shortcut in the header of your own profile is hidden.
     * On by default: it only sends you to another Meta app.
     */
    public static boolean isThreadsButtonBlocked() { return getBlocked("block_threads_button", true); }

    /**
     * Whether Instagram's popups (its own toasts: "Couldn't refresh feed",
     * "Impossible d'actualiser le fil", ...) are dropped. On by default: blocking
     * a surface makes Instagram see a failed request and raise one every time, so
     * they are noise the mod creates itself. All of them go, not just the errors —
     * see {@link Toasts}. Deliberately not a {@code block_*} key: it is not a
     * content surface, so the permanent lock must not freeze it.
     */
    public static boolean arePopupsHidden() { return getBlocked("hide_toasts", true); }

    /**
     * Bottom-navigation icon visibility, stored per tab as {@code nav_show_<tab>}
     * (true = shown). Independent of the content blocks, so hiding the Reels
     * *icon* is decoupled from blocking Reels *content*. Reels defaults to hidden
     * to preserve the previous behaviour (blocking reels used to also hide the tab).
     */
    public static boolean isReelsTabShown() { return getBlocked("nav_show_reels", false); }

    /**
     * Whether the Home icon is on the bar (issue #127). Long-pressing a tab is the
     * only way into the settings: with Home hidden the gesture moves to the first
     * icon left on the bar, so Home only goes once another icon is there to take
     * it over — hiding every icon keeps Home, or the settings would be unreachable.
     */
    public static boolean isHomeTabShown() {
        if (getBlocked("nav_show_home", true)) return true;
        for (String key : NAV_KEYS) {
            if (!"nav_show_home".equals(key) && getBlocked(key, navDefault(key))) return false;
        }
        return true;
    }

    /**
     * Whether the first-run coach mark (long-press Home to open settings) has
     * already been shown on this installation. Set once, never cleared: the guide
     * is a one-time thing, not a setting.
     */
    public static boolean isOnboardingDone() { return getBlocked("onboarding_done", false); }

    public static void setOnboardingDone() { setBlocked("onboarding_done", true); }

    /** Navigation-bar icons, with the default the getters use (true = shown). */
    private static final String[] NAV_KEYS = {
            "nav_show_home", "nav_show_search", "nav_show_reels", "nav_show_create",
            "nav_show_direct", "nav_show_profile",
    };

    /** Only Reels defaults to hidden; see {@link #isReelsTabShown()}. */
    public static boolean navDefault(String key) {
        return !"nav_show_reels".equals(key);
    }

    /** Whether the bottom-bar icon for a {@code nav_show_*} key is currently shown. */
    public static boolean isNavTabShown(String navKey) {
        if ("nav_show_home".equals(navKey)) return isHomeTabShown();
        return getBlocked(navKey, navDefault(navKey));
    }

    /** The {@code nav_show_*} key behind a bottom-bar tab's resource name, or null. */
    public static String navKeyForTab(String tab) {
        if (tab == null) return null;
        switch (tab) {
            case "feed_tab": return "nav_show_home";
            case "search_tab": return "nav_show_search";
            case "clips_tab": return "nav_show_reels";
            case "creation_tab": return "nav_show_create";
            case "direct_tab": return "nav_show_direct";
            case "profile_tab": return "nav_show_profile";
            default: return null;
        }
    }

    /**
     * The {@code nav_show_*} key whose icon a landing page rides on, or null for
     * anything unrecognised.
     */
    public static String navKeyForLanding(String landing) {
        if ("home".equals(landing)) return "nav_show_home";
        if ("search".equals(landing)) return "nav_show_search";
        if ("direct".equals(landing)) return "nav_show_direct";
        if ("profile".equals(landing)) return "nav_show_profile";
        return null;
    }

    /**
     * Whether a surface may be used as the landing page. Landing on a tab that was
     * hidden from the bottom bar would hand back the very surface the user removed —
     * and under the permanent lock it was a way around a frozen toggle, since the
     * landing picker was never locked (issue #116). So a hidden tab is not a
     * candidate, lock or no lock.
     */
    public static boolean isLandingAvailable(String landing) {
        String navKey = navKeyForLanding(landing);
        return navKey == null || isNavTabShown(navKey);
    }

    /** Snapshot every lockable toggle's current value for the permanent lock. */
    public static void captureBaseline() {
        // What the user configured, not what focus forces: focus ends on its own,
        // and must not leave surfaces frozen by the lock behind it.
        HashMap<String, Boolean> baseline = new HashMap<>();
        for (Registry.Toggle toggle : Registry.TOGGLES) {
            if (isLockable(toggle.key)) baseline.put(toggle.key, getConfigured(toggle.key));
        }
        sBaseline = baseline;
    }

    /**
     * True if the given key's surface was already hidden at the start of the
     * current settings session. Falls back to the live persisted value when no
     * baseline was captured (calls outside the settings page).
     */
    public static boolean wasHiddenAtBaseline(String key) {
        Boolean captured = sBaseline == null ? null : sBaseline.get(key);
        boolean value = captured != null ? captured
                : Registry.find(key) != null ? getConfigured(key) : getConfigured(key, lockableDefault(key));
        return hidesSurface(key, value);
    }

    /**
     * Default for a lockable key, used only when no baseline was captured (a write
     * from outside the settings page). block_* falls back to false — "not blocked
     * at baseline" — which errs on the permissive side rather than freezing a
     * surface the user never locked.
     */
    private static boolean lockableDefault(String key) {
        if (key == null) return false;
        if (key.startsWith("nav_show_")) return navDefault(key);
        return false;
    }

    /**
     * The surface the app should jump to on cold start: one of "home" (default),
     * "search", "direct", "profile".
     */
    /** The landing page as chosen, even if its tab is hidden right now. */
    static String getStoredLandingPage() {
        SharedPreferences prefs = prefs();
        String stored = prefs == null ? "home" : prefs.getString("landing_page", "home");
        return navKeyForLanding(stored) == null ? "home" : stored;
    }

    public static String getLandingPage() {
        SharedPreferences prefs = prefs();
        String stored = prefs == null ? "home" : prefs.getString("landing_page", "home");
        // The stored choice is kept as-is so re-showing the tab restores it, but a
        // landing page whose tab is hidden right now falls back to "home": the home
        // feed, or with the Home icon hidden too, the first icon on the bar.
        return isLandingAvailable(stored) ? stored : "home";
    }

    /** Preset modes shared by the settings UI: mode1 = Messages/Search/Profile, mode2 = Messages/Profile, mode3 = Home/Messages/Search/Profile. */
    public static String getDefaultMode() {
        SharedPreferences prefs = prefs();
        String mode = prefs == null ? "custom" : prefs.getString("default_mode", "custom");
        return "custom".equals(mode) || "mode1".equals(mode) || "mode2".equals(mode) || "mode3".equals(mode)
                ? mode : "custom";
    }

    private static void persistDefaultMode(String value) {
        SharedPreferences prefs = prefs();
        if (prefs == null) return;
        prefs.edit().putString("default_mode", value == null ? "custom" : value).apply();
    }

    public static void setDefaultMode(String value) {
        if (!"custom".equals(value) && !"mode1".equals(value) && !"mode2".equals(value) && !"mode3".equals(value)) return;
        persistDefaultMode(value);
        if (!"custom".equals(value)) applyDefaultMode(value);
    }

    public static String interfaceProfileTitle(String profile) {
        if ("minimal".equals(profile)) return "Minimal";
        if ("compact".equals(profile)) return "Compact";
        if ("familiar".equals(profile)) return "Familiar";
        return "Custom";
    }

    public static String interfaceProfileSummary(String profile) {
        if ("minimal".equals(profile)) return "Messages-first, few icons, deepest cuts";
        if ("compact".equals(profile)) return "Slim bar, home still possible, fewer distractions";
        if ("familiar".equals(profile)) return "Classic Instagram feel with Reels and ads muted";
        return "Quick setup / advanced customization";
    }

    public static void applyInterfaceProfile(String profile) {
        if (profile == null) return;
        sApplyingDefaultMode = true;
        try {
            persistDefaultMode("custom");
            if ("minimal".equals(profile)) {
                setBlocked("block_feed", true);
                setBlocked("block_explore", true);
                setBlocked("block_reels", true);
                setBlocked("block_friends_lane", true);
                setBlocked("block_stories", false);
                setBlocked("block_instants", true);
                setBlocked("block_notes", true);
                setBlocked("block_suggested", true);
                setBlocked("block_suggested_feed", true);
                setBlocked("block_suggested_stories", true);
                setBlocked("block_ads", true);
                setBlocked("block_ads_feed", true);
                setBlocked("nav_show_home", false);
                setBlocked("nav_show_search", true);
                setBlocked("nav_show_reels", false);
                setBlocked("nav_show_create", false);
                setBlocked("nav_show_direct", true);
                setBlocked("nav_show_profile", true);
                setLandingPage("direct");
                return;
            }
            if ("compact".equals(profile)) {
                setBlocked("block_feed", true);
                setBlocked("block_explore", false);
                setBlocked("block_reels", true);
                setBlocked("block_friends_lane", true);
                setBlocked("block_stories", false);
                setBlocked("block_instants", true);
                setBlocked("block_notes", true);
                setBlocked("block_suggested", true);
                setBlocked("block_suggested_feed", true);
                setBlocked("block_suggested_stories", true);
                setBlocked("block_ads", true);
                setBlocked("block_ads_feed", true);
                setBlocked("nav_show_home", false);
                setBlocked("nav_show_search", false);
                setBlocked("nav_show_reels", false);
                setBlocked("nav_show_create", false);
                setBlocked("nav_show_direct", true);
                setBlocked("nav_show_profile", true);
                setLandingPage("direct");
                return;
            }
            if ("familiar".equals(profile)) {
                setBlocked("block_feed", false);
                setBlocked("block_explore", false);
                setBlocked("block_reels", false);
                setBlocked("block_friends_lane", true);
                setBlocked("block_stories", false);
                setBlocked("block_instants", true);
                setBlocked("block_notes", true);
                setBlocked("block_suggested", true);
                setBlocked("block_suggested_feed", true);
                setBlocked("block_suggested_stories", true);
                setBlocked("block_ads", true);
                setBlocked("block_ads_feed", true);
                setBlocked("nav_show_home", true);
                setBlocked("nav_show_search", true);
                setBlocked("nav_show_reels", false);
                setBlocked("nav_show_create", false);
                setBlocked("nav_show_direct", true);
                setBlocked("nav_show_profile", true);
                setLandingPage("home");
                return;
            }
        } finally {
            sApplyingDefaultMode = false;
        }
    }

    public static void applyDefaultMode(String value) {
        sApplyingDefaultMode = true;
        try {
            if ("mode1".equals(value)) {
                setBlocked("block_feed", true);
                setBlocked("block_explore", true);
                setBlocked("block_reels", true);
                setBlocked("block_friends_lane", true);
                setBlocked("block_suggested", true);
                setBlocked("block_suggested_feed", true);
                setBlocked("block_suggested_stories", true);
                setBlocked("block_ads", true);
                setBlocked("block_ads_feed", true);
                setBlocked("nav_show_home", false);
                setBlocked("nav_show_search", true);
                setBlocked("nav_show_reels", false);
                setBlocked("nav_show_create", false);
                setBlocked("nav_show_direct", true);
                setBlocked("nav_show_profile", true);
                setLandingPage("direct");
                return;
            }
            if ("mode2".equals(value)) {
                setBlocked("block_feed", true);
                setBlocked("block_explore", true);
                setBlocked("block_reels", true);
                setBlocked("block_friends_lane", true);
                setBlocked("block_suggested", true);
                setBlocked("block_suggested_feed", true);
                setBlocked("block_suggested_stories", true);
                setBlocked("block_ads", true);
                setBlocked("block_ads_feed", true);
                setBlocked("nav_show_home", false);
                setBlocked("nav_show_search", false);
                setBlocked("nav_show_reels", false);
                setBlocked("nav_show_create", false);
                setBlocked("nav_show_direct", true);
                setBlocked("nav_show_profile", true);
                setLandingPage("direct");
                return;
            }
            setBlocked("block_feed", false);
            setBlocked("block_explore", true);
            setBlocked("block_reels", true);
            setBlocked("block_friends_lane", true);
            setBlocked("block_suggested", true);
            setBlocked("block_suggested_feed", true);
            setBlocked("block_suggested_stories", true);
            setBlocked("block_ads", true);
            setBlocked("block_ads_feed", true);
            setBlocked("nav_show_home", true);
            setBlocked("nav_show_search", true);
            setBlocked("nav_show_reels", false);
            setBlocked("nav_show_create", false);
            setBlocked("nav_show_direct", true);
            setBlocked("nav_show_profile", true);
            setLandingPage("home");
        } finally {
            sApplyingDefaultMode = false;
        }
    }

    public static void setLandingPage(String value) {
        if (!isLandingAvailable(value)) return;
        SharedPreferences prefs = prefs();
        if (prefs == null) return;
        prefs.edit().putString("landing_page", value).apply();
        if (!sApplyingDefaultMode) {
            syncDefaultModeToCustomIfOutsidePresets();
        }
    }

    private static void syncDefaultModeToCustomIfOutsidePresets() {
        if (sApplyingDefaultMode || "custom".equals(getDefaultMode())) return;
        if (matchesPreset("mode1") || matchesPreset("mode2") || matchesPreset("mode3")) return;
        persistDefaultMode("custom");
    }

    private static boolean matchesPreset(String mode) {
        if ("mode1".equals(mode)) {
            return isFeedBlocked() && isExploreBlocked() && isReelsBlocked() && isFriendsLaneBlocked()
                    && isSuggestedBlocked() && isAdsBlocked() && !isHomeTabShown() && isNavTabShown("nav_show_search")
                    && !isReelsTabShown() && !getBlocked("nav_show_create", true) && isNavTabShown("nav_show_direct")
                    && isNavTabShown("nav_show_profile") && "direct".equals(getLandingPage());
        }
        if ("mode2".equals(mode)) {
            return isFeedBlocked() && isExploreBlocked() && isReelsBlocked() && isFriendsLaneBlocked()
                    && isSuggestedBlocked() && isAdsBlocked() && !isHomeTabShown() && !isNavTabShown("nav_show_search")
                    && !isReelsTabShown() && !getBlocked("nav_show_create", true) && isNavTabShown("nav_show_direct")
                    && isNavTabShown("nav_show_profile") && "direct".equals(getLandingPage());
        }
        if ("mode3".equals(mode)) {
            return !isFeedBlocked() && isExploreBlocked() && isReelsBlocked() && isFriendsLaneBlocked()
                    && isSuggestedBlocked() && isAdsBlocked() && isHomeTabShown() && isNavTabShown("nav_show_search")
                    && !isReelsTabShown() && !getBlocked("nav_show_create", true) && isNavTabShown("nav_show_direct")
                    && isNavTabShown("nav_show_profile") && "home".equals(getLandingPage());
        }
        return false;
    }

    /**
     * The app version whose release notes have already been shown, or null on a
     * fresh install. Compared against the installed version on launch so the
     * "What's new" card appears exactly once after an update.
     */
    public static String getLastSeenVersion() {
        SharedPreferences prefs = prefs();
        return prefs == null ? null : prefs.getString("last_seen_version", null);
    }

    public static void setLastSeenVersion(String value) {
        SharedPreferences prefs = prefs();
        if (prefs == null || value == null) return;
        prefs.edit().putString("last_seen_version", value).apply();
    }

    /**
     * The package {@code lastUpdateTime} the "follow the official account" card was
     * last shown for, or 0 if never. A different value on launch means the app was
     * installed or updated since, so the card is due again.
     */
    public static long getFollowPromptShownFor() {
        SharedPreferences prefs = prefs();
        return prefs == null ? 0L : prefs.getLong("follow_prompt_update_time", 0L);
    }

    public static void setFollowPromptShownFor(long updateTime) {
        SharedPreferences prefs = prefs();
        if (prefs == null) return;
        prefs.edit().putLong("follow_prompt_update_time", updateTime).apply();
    }

    /** The Instagram versionName of the last launch, to notice an Instagram update. */
    static String getLastInstagramVersion() {
        SharedPreferences prefs = prefs();
        return prefs == null ? null : prefs.getString("last_instagram_version", null);
    }

    static void setLastInstagramVersion(String value) {
        SharedPreferences prefs = prefs();
        if (prefs == null || value == null) return;
        prefs.edit().putString("last_instagram_version", value).apply();
    }

    public static void setNeedsRestart() { sNeedsRestart = true; }

    public static boolean isRestartPending() { return sNeedsRestart; }

    public static void resetRestartFlag() { sNeedsRestart = false; }
}
