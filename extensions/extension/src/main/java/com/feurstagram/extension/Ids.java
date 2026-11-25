package com.feurstagram.extension;

/**
 * Every Instagram resource id Feurstagram looks up, in one place, with what
 * stops working when Instagram drops or renames it.
 *
 * Instagram reshuffles its numeric ids every release but mostly keeps the
 * names, which is why everything here is looked up by name. A name that no
 * longer resolves is the clearest sign a new Instagram build changed its
 * structure: {@link Health} resolves this whole table at launch and lists the
 * misses on the Diagnostics page, and {@code scripts/release-check.sh} checks
 * the same names against an APK before it is released.
 */
final class Ids {

    private Ids() {}

    // Navigation
    static final String TAB_BAR = "tab_bar";
    static final String SIDE_RAIL = "ls_nav_bar";
    static final String TAB_HOME = "feed_tab";
    static final String TAB_SEARCH = "search_tab";
    static final String TAB_REELS = "clips_tab";
    static final String TAB_CREATE = "creation_tab";
    static final String TAB_DIRECT = "direct_tab";
    static final String TAB_PROFILE = "profile_tab";
    static final String TAB_PAGER = "swipeable_tab_view_pager";

    // Surfaces hidden by view
    static final String NOTES_TRAY = "cf_hub_recycler_view";
    static final String INSTANTS_ENTRY = "creation_entrypoint";
    static final String INSTANTS_PREVIEW = "direct_quick_snap_consumption_preview";
    static final String FEED_HEADER_BUTTONS = "action_bar_buttons_container_right";
    static final String NOTIFICATION_BUTTON = "notification";
    static final String NOTIFICATIONS_RAIL_TAB = "news_tab";
    static final String REELS_ACTION_BAR = "clips_viewer_action_bar";
    static final String REELS_TABS = "action_bar_tab_layout";
    static final String STORY_COMMENT_BUTTON = "reel_viewer_comments_button";
    static final String COMMENT_COMPOSER = "comment_composer_inner_layout";

    // Own profile header ("barcelona" is Threads' code name)
    static final String PROFILE_THREADS_BUTTON = "profile_header_barcelona_app_switcher_button";
    static final String PROFILE_CREATE_BUTTON = "profile_header_create_button";

    // Stories in Messages
    static final String STORIES_TRAY = "reels_tray_container";
    static final String INBOX_LIST = "inbox_refreshable_thread_list_recyclerview";
    static final String INBOX_ACTION_BAR = "direct_inbox_action_bar";
    static final String INBOX_END_BUTTONS = "action_bar_end_action_buttons";
    static final String INBOX_START_BUTTONS = "action_bar_start_action_buttons";
    static final String FEED_ACTION_BAR = "main_feed_action_bar";

    /** One looked-up name and the feature that depends on it. */
    static final class Entry {
        final String name;
        final String feature;
        /** Without it Feurstagram cannot open its settings or hide tabs at all. */
        final boolean critical;
        /** The setting that stops working without it, or null; its row says so. */
        final String key;

        Entry(String name, String feature, boolean critical, String key) {
            this.name = name;
            this.feature = feature;
            this.critical = critical;
            this.key = key;
        }
    }

    static final Entry[] ALL = {
            new Entry(TAB_BAR, "Settings entry point, navigation bar", true, null),
            new Entry(TAB_HOME, "Settings entry point (long-press Home)", true, "nav_show_home"),
            new Entry(SIDE_RAIL, "Large screens: side navigation rail", false, null),
            new Entry(TAB_SEARCH, "Navigation bar: Search icon", false, "nav_show_search"),
            new Entry(TAB_REELS, "Navigation bar: Reels icon", false, "nav_show_reels"),
            new Entry(TAB_CREATE, "Navigation bar: Create icon", false, "nav_show_create"),
            new Entry(TAB_DIRECT, "Navigation bar: Messages icon", false, "nav_show_direct"),
            new Entry(TAB_PROFILE, "Navigation bar: Profile icon", false, "nav_show_profile"),
            new Entry(TAB_PAGER, "Swipes skip hidden tabs", false, null),
            new Entry(NOTES_TRAY, "Notes tray (view form)", false, "block_notes"),
            new Entry(INSTANTS_ENTRY, "Instants entry point", false, "block_instants"),
            new Entry(INSTANTS_PREVIEW, "Instants preview in Messages", false, "block_instants"),
            new Entry(FEED_HEADER_BUTTONS, "Notifications button", false, "block_notifications"),
            new Entry(NOTIFICATION_BUTTON, "Notifications button", false, "block_notifications"),
            new Entry(NOTIFICATIONS_RAIL_TAB, "Notifications button (large screens)", false, null),
            new Entry(REELS_ACTION_BAR, "Friends in Reels", false, "block_friends_lane"),
            new Entry(REELS_TABS, "Friends in Reels", false, "block_friends_lane"),
            new Entry(STORY_COMMENT_BUTTON, "Comments: story viewer's comment button", false, "block_comments"),
            new Entry(COMMENT_COMPOSER, "Comments: \u201cAdd a comment\u2026\u201d bar under a reel", false,
                    "block_comments"),
            new Entry(PROFILE_THREADS_BUTTON, "Profile header: Threads button, FeurStagram button", false,
                    "block_threads_button"),
            new Entry(PROFILE_CREATE_BUTTON, "Profile header: FeurStagram button (fallback)", false, null),
            new Entry(STORIES_TRAY, "Stories in Messages: the tray", false, "show_stories_in_messages"),
            new Entry(INBOX_LIST, "Stories in Messages: the inbox list", false, "show_stories_in_messages"),
            new Entry(INBOX_ACTION_BAR, "Stories in Messages: notifications button", false, null),
            new Entry(INBOX_END_BUTTONS, "Stories in Messages: notifications button", false, null),
            new Entry(INBOX_START_BUTTONS, "Stories in Messages: header layout", false, null),
            new Entry(FEED_ACTION_BAR, "Stories in Messages: notifications button", false, null),
    };
}
