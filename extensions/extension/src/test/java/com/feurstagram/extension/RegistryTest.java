package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class RegistryTest {

    @Before
    public void setUp() {
        FakePrefs.install();
    }

    @After
    public void tearDown() {
        FakePrefs.uninstall();
    }

    /** The getters the app uses, by key: their defaults must be the registry's. */
    private static Map<String, Boolean> getters() {
        Map<String, Boolean> out = new LinkedHashMap<>();
        out.put("block_feed", Config.isFeedBlocked());
        out.put("block_explore", Config.isExploreBlocked());
        out.put("block_reels", Config.isReelsBlocked());
        out.put("block_friends_lane", Config.isFriendsLaneBlocked());
        out.put("block_stories", Config.isStoriesBlocked());
        out.put("block_instants", Config.isInstantsBlocked());
        out.put("block_notes", Config.isNotesBlocked());
        out.put("block_suggested", Config.isSuggestedBlocked());
        out.put("block_suggested_feed", Config.isSuggestedInFeedBlocked());
        out.put("block_suggested_stories", Config.isSuggestedStoriesBlocked());
        out.put("block_ads", Config.isAdsBlocked());
        out.put("block_ads_feed", Config.isAdsInFeedBlocked());
        out.put("block_promotions", Config.isPromotionsBlocked());
        out.put("block_notifications", Config.isNotificationsButtonBlocked());
        out.put("block_threads_button", Config.isThreadsButtonBlocked());
        out.put("block_comments", Config.isCommentsBlocked());
        out.put("limit_following_feed", Config.isFollowingFeedOnly());
        out.put("show_stories_in_messages", Config.isStoriesInMessagesShown());
        out.put("nav_show_home", Config.isNavTabShown("nav_show_home"));
        out.put("nav_show_search", Config.isNavTabShown("nav_show_search"));
        out.put("nav_show_reels", Config.isReelsTabShown());
        out.put("nav_show_create", Config.isNavTabShown("nav_show_create"));
        out.put("nav_show_direct", Config.isNavTabShown("nav_show_direct"));
        out.put("nav_show_profile", Config.isNavTabShown("nav_show_profile"));
        out.put("privacy_mode", Config.isPrivacyModeEnabled());
        out.put("strict_privacy_mode", Config.isStrictPrivacyModeEnabled());
        out.put("ghost_dm_seen", Config.isGhostDmSeen());
        out.put("ghost_typing", Config.isGhostTyping());
        out.put("ghost_story_views", Config.isGhostStoryViews());
        out.put("force_sdr", Config.isForceSdr());
        out.put("grayscale", Config.isGrayscale());
        out.put("hide_toasts", Config.arePopupsHidden());
        out.put("auto_update", Config.isAutoUpdateEnabled());
        out.put("beta_updates", Config.isBetaUpdatesEnabled());
        return out;
    }

    @Test
    public void registryDefaultsMatchTheGetters() {
        Map<String, Boolean> getters = getters();
        assertEquals("every registry key has a getter", Registry.TOGGLES.length, getters.size());
        for (Registry.Toggle toggle : Registry.TOGGLES) {
            assertEquals(toggle.key, getters.get(toggle.key), (Boolean) Config.getConfigured(toggle.key));
            assertEquals(toggle.key, toggle.defaultValue, Config.getConfigured(toggle.key));
        }
    }

    @Test
    public void keysAreUniqueAndParentsExist() {
        Set<String> seen = new HashSet<>();
        for (Registry.Toggle toggle : Registry.TOGGLES) {
            assertTrue(toggle.key, seen.add(toggle.key));
            if (toggle.parent != null) assertNotNull(toggle.key, Registry.find(toggle.parent));
        }
    }

    @Test
    public void finerTogglesFollowTheirParentUntilSet() {
        Config.setBlocked("block_ads", false);
        assertEquals(false, Config.isAdsInFeedBlocked());
        Config.setBlocked("block_ads_feed", true);
        assertEquals(true, Config.isAdsInFeedBlocked());
        assertEquals(false, Config.isAdsBlocked());
    }

    @Test
    public void experimentalSettingsAreRegistered() {
        for (String key : Registry.EXPERIMENTAL) assertNotNull(key, Registry.find(key));
        assertTrue(Registry.isExperimental("show_stories_in_messages"));
        assertEquals(false, Registry.isExperimental("block_feed"));
    }

    @Test
    public void trackersAndPromotionsAreBlockedUntilSetOtherwise() {
        assertEquals(true, Config.isPromotionsBlocked());
        assertEquals(true, Config.isPrivacyModeEnabled());
        assertEquals(true, Config.isStrictPrivacyModeEnabled());
        // Promotions have their own toggle: turning Ads off leaves them blocked.
        Config.setBlocked("block_ads", false);
        assertEquals(true, Config.isPromotionsBlocked());
        Config.setBlocked("block_promotions", false);
        assertEquals(false, Config.isPromotionsBlocked());
    }

    @Test
    public void everyFocusSurfaceIsARegisteredBlock() {
        for (String key : Focus.SURFACES) assertNotNull(key, Registry.find(key));
        for (String key : Focus.DEFAULT_PROFILE.split(",")) assertTrue(key, Focus.profile().contains(key));
    }
}
