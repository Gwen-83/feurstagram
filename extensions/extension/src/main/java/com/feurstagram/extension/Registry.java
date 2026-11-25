package com.feurstagram.extension;

/**
 * Every user setting, in one table: its preference key, how the settings page
 * names it, its default, and for a finer toggle the broader one it inherits
 * from until it is set on its own.
 *
 * {@link Config}'s getters read the same keys with the same defaults (a unit
 * test holds them together); this table is what everything that works on "all
 * settings" goes through: export and import, presets, the permanent lock's
 * snapshot, the change summaries shown before a preset is applied.
 */
final class Registry {

    private Registry() {}

    /** A boolean setting. */
    static final class Toggle {
        final String key;
        final String label;
        final boolean defaultValue;
        /** The broader toggle this one follows while unset, or null. */
        final String parent;

        Toggle(String key, String label, boolean defaultValue, String parent) {
            this.key = key;
            this.label = label;
            this.defaultValue = defaultValue;
            this.parent = parent;
        }

        /** Whether true means "hidden" (block_*) rather than "shown" (nav_show_*). */
        boolean isSurface() {
            return key.startsWith("block_") || key.startsWith("nav_show_") || "limit_following_feed".equals(key);
        }
    }

    static final Toggle[] TOGGLES = {
            // Content surfaces
            new Toggle("block_feed", "Home feed", true, null),
            new Toggle("block_explore", "Explore", true, null),
            new Toggle("block_reels", "Reels", true, null),
            new Toggle("block_friends_lane", "Friends in Reels", true, null),
            new Toggle("block_stories", "Stories", false, null),
            new Toggle("block_instants", "Instants", true, null),
            new Toggle("block_notes", "Notes", true, null),
            new Toggle("block_suggested", "Suggested accounts", true, null),
            new Toggle("block_suggested_feed", "Suggested posts in the feed", true, "block_suggested"),
            new Toggle("block_suggested_stories", "Suggested accounts in the story tray", true, "block_suggested"),
            new Toggle("block_ads", "Ads in stories, Reels, profiles and DMs", true, null),
            new Toggle("block_ads_feed", "Sponsored posts in the feed", true, "block_ads"),
            new Toggle("block_promotions", "Instagram promotions", true, null),
            new Toggle("block_notifications", "Notifications button", false, null),
            new Toggle("block_threads_button", "Threads button", true, null),
            new Toggle("block_comments", "Comments", false, null),
            new Toggle("limit_following_feed", "Following feed only", false, null),
            new Toggle("show_stories_in_messages", "Stories in Messages", false, null),
            // Navigation bar
            new Toggle("nav_show_home", "Home icon", true, null),
            new Toggle("nav_show_search", "Search icon", true, null),
            new Toggle("nav_show_reels", "Reels icon", false, null),
            new Toggle("nav_show_create", "Create icon", true, null),
            new Toggle("nav_show_direct", "Messages icon", true, null),
            new Toggle("nav_show_profile", "Profile icon", true, null),
            // App
            new Toggle("privacy_mode", "Privacy mode", true, null),
            new Toggle("strict_privacy_mode", "Very strict privacy", true, null),
            new Toggle("ghost_dm_seen", "Hide DM read receipts", false, null),
            new Toggle("ghost_typing", "Hide typing indicator", false, null),
            new Toggle("ghost_story_views", "Hide story views", false, null),
            new Toggle("force_sdr", "Force dark (disable HDR)", true, null),
            new Toggle("grayscale", "Grayscale", false, null),
            new Toggle("hide_toasts", "Hide Instagram popups", true, null),
            new Toggle("auto_update", "Automatic update check", true, null),
            new Toggle("beta_updates", "Early-access beta builds", false, null),
    };

    /** The string settings carried by exports and presets. */
    static final String LANDING_PAGE = "landing_page";

    /**
     * Settings that work but are not proven on every account and Instagram
     * build: the settings page labels them, so a stable feature and a gamble
     * never look the same. Moving one out of here is a release-note line.
     */
    static final String[] EXPERIMENTAL = {
            "show_stories_in_messages", // forces a navigation layout, three inbox variants
            "strict_privacy_mode",      // cuts performance data Instagram may miss
            "block_promotions",         // cancels the request; promotions may also arrive over GraphQL
            "block_comments",           // four UI hooks found by shape (posts, Reels, stories)
            "ghost_dm_seen",            // the chat also stays unread on this phone
            "ghost_typing",             // composer text watcher found by its input flags
    };

    static boolean isExperimental(String key) {
        for (String experimental : EXPERIMENTAL) {
            if (experimental.equals(key)) return true;
        }
        return false;
    }

    static Toggle find(String key) {
        if (key == null) return null;
        for (Toggle toggle : TOGGLES) {
            if (toggle.key.equals(key)) return toggle;
        }
        return null;
    }

    /** The key a finer toggle inherits from, or null. */
    static String parentOf(String key) {
        Toggle toggle = find(key);
        return toggle == null ? null : toggle.parent;
    }

    /** How the settings page names a key, or the key itself. */
    static String label(String key) {
        if (LANDING_PAGE.equals(key)) return "Landing page";
        Toggle toggle = find(key);
        return toggle == null ? key : toggle.label;
    }

    /** "Hidden"/"Shown" for surfaces, "On"/"Off" for the rest. */
    static String describe(String key, boolean value) {
        Toggle toggle = find(key);
        if (toggle == null || !toggle.isSurface()) return value ? "On" : "Off";
        if (key.startsWith("nav_show_")) return value ? "Shown" : "Hidden";
        if ("limit_following_feed".equals(key)) return value ? "On" : "Off";
        return value ? "Hidden" : "Shown";
    }
}
