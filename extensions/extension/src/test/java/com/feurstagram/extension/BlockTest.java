package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.URI;

import org.junit.Test;

/**
 * Runs with no Android context: every toggle is at its default (feed, explore,
 * reels and suggestions hidden; stories shown; ads, promotions and both privacy
 * levels blocked).
 */
public class BlockTest {

    private static final String HOST = "https://i.instagram.com";

    /** Both privacy levels turned off, as a user lowering them to level 1 would. */
    private static void privacyOff() {
        Config.setBlocked("privacy_mode", false);
        Config.setBlocked("strict_privacy_mode", false);
    }

    /** Whether the request itself is cancelled. */
    private static boolean blocked(String path) {
        try {
            Block.throwIfBlocked(URI.create(HOST + path));
            return false;
        } catch (IOException expected) {
            return true;
        }
    }

    /** Whether a successful response to it is emptied on arrival. */
    private static boolean hidden(String path) {
        return Block.hiddenReason(URI.create(HOST + path)) != null;
    }

    /** Telemetry, trackers, ads and promotions: cancelled before they leave the phone. */
    private static final String[] BLOCKED_BY_DEFAULT = {
            "/api/v1/logging/client_events/", "/api/v1/stats/foo/", "/api/v1/media/123/seen/",
            "/api/v1/fbupload/", "/api/v1/commerce/foo/", "/api/v1/telemetry/", "/api/v1/performance/",
            "/logging_client_events", "/api/v1/ads/async_ads/", "/api/v1/profile_ads/get_profile_ads/",
            "/api/v1/stories/stories_intent_aware_ads/", "/api/v1/qp/batch_fetch/",
    };

    /** Content surfaces are requested natively and filtered on arrival; security notices always pass. */
    private static final String[] SENT_BY_DEFAULT = {
            "/api/v1/feed/timeline/", "/api/v1/clips/home/", "/api/v1/discover/ayml/",
            "/api/v1/async_critical_notices/", "/api/v1/direct_v2/inbox/",
    };

    @Test
    public void byDefaultTelemetryTrackersAdsAndPromotionsAreCancelled() {
        for (String path : BLOCKED_BY_DEFAULT) assertTrue(path, blocked(path));
        for (String path : SENT_BY_DEFAULT) assertTrue(path, !blocked(path));
    }

    @Test
    public void defaultTogglesHideTheFeedButNotStoriesOrMessages() {
        assertEquals(Block.Reason.CONTENT, Block.hiddenReason(URI.create(HOST + "/api/v1/feed/timeline/")));
        assertTrue(hidden("/api/v1/clips/home/"));
        assertTrue(hidden("/api/v1/feed/injected_reels_media_www/"));
        assertEquals(Block.Reason.ADS, Block.hiddenReason(URI.create(HOST + "/api/v1/ads/graphql/")));
        assertEquals(Block.Reason.SUGGESTED, Block.hiddenReason(URI.create(HOST + "/api/v1/discover/ayml/")));
        assertTrue(!hidden("/api/v1/feed/reels_tray/"));
        assertTrue(!hidden("/api/v1/direct_v2/inbox/"));
    }

    @Test
    public void telemetryAndSecurityResponsesAreNeverHidden() {
        for (String path : new String[]{"/api/v1/logging/client_events/", "/api/v1/media/123/seen/",
                "/api/v1/fbupload/", "/api/v1/async_critical_notices/", "/api/v1/commerce/foo/",
                "/api/v1/challenge/", "/api/v1/accounts/current_user/"}) {
            assertTrue(path, !hidden(path));
        }
    }

    @Test
    public void onlyInstagramHostsAreFiltered() {
        assertNull(Block.hiddenReason(URI.create("https://example.com/api/v1/feed/timeline/")));
        assertNull(Block.hiddenReason(URI.create("https://instagram.com.evil.test/api/v1/feed/timeline/")));
        assertNull(Block.hiddenReason(URI.create("mailto:nobody@example.com")));
        assertNull(Block.hiddenReason(null));
        assertTrue(Block.hiddenReason(URI.create("https://I.Instagram.com/api/v1/feed/timeline/")) != null);
    }

    @Test
    public void privacyNeedlesNeverCatchContentEndpoints() {
        // Formerly blocked through the over-broad "/data/" and "/session/" needles.
        assertTrue(!blocked("/api/v1/users/data/"));
        assertTrue(!blocked("/api/v1/accounts/session/"));
    }

    @Test
    public void privacyLevelsCanBeLoweredToLetTelemetryThrough() {
        FakePrefs.install();
        try {
            privacyOff();
            assertTrue(!blocked("/api/v1/telemetry/"));
            assertTrue(!blocked("/api/v1/logging/client_events/"));
            assertTrue(!blocked("/api/v1/media/123/seen/"));
            // Ads stay cancelled: they have their own toggle.
            assertTrue(blocked("/api/v1/ads/async_ads/"));
            Config.setBlocked("block_ads", false);
            assertTrue(!blocked("/api/v1/ads/async_ads/"));
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void privacyLevelsCancelTheirRequestsButNeverSecurityNotices() {
        FakePrefs.install();
        try {
            privacyOff();
            Config.setBlocked("privacy_mode", true);
            assertTrue(blocked("/api/v1/logging/client_events/"));
            assertTrue(blocked("/api/v1/stats/foo/"));
            assertTrue(blocked("/api/v1/commerce/foo/"));
            assertTrue(!blocked("/api/v1/media/123/seen/"));
            assertTrue(!blocked("/api/v1/fbupload/"));
            assertTrue(!blocked("/api/v1/async_critical_notices/"));
            Config.setBlocked("strict_privacy_mode", true);
            assertTrue(blocked("/api/v1/media/123/seen/"));
            assertTrue(blocked("/api/v1/fbupload/"));
            assertTrue(blocked("/api/v1/logging/client_events/"));
            assertTrue(!blocked("/api/v1/async_critical_notices/"));
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void nullAndPathlessUrisPassThrough() throws IOException {
        Block.throwIfBlocked(null);
        Block.throwIfBlocked(URI.create("mailto:nobody@example.com"));
    }

    /**
     * The screens people keep Feurstagram for: whatever is blocked, Messages and
     * its threads, profiles, search and posting must keep loading.
     */
    @Test
    public void sensitiveScreensStayReachableWithEverythingBlocked() {
        FakePrefs.install();
        try {
            for (Registry.Toggle toggle : Registry.TOGGLES) {
                if (toggle.key.startsWith("block_")) Config.setBlocked(toggle.key, true);
            }
            Config.setBlocked("strict_privacy_mode", true);
            assertTrue(hidden("/api/v1/feed/timeline/"));
            assertTrue(hidden("/api/v1/feed/reels_tray/"));
            assertTrue(hidden("/api/v1/clips/discover/stream/"));
            assertTrue(hidden("/api/v1/discover/topical_explore/"));
            for (String path : new String[]{
                    "/api/v1/direct_v2/inbox/", "/api/v1/direct_v2/threads/123/", "/api/v1/direct_v2/threads/broadcast/text/",
                    "/api/v1/users/123/info/", "/api/v1/feed/user/123/", "/api/v1/users/search/",
                    "/api/v1/fbsearch/topsearch_flat/", "/api/v1/media/configure/", "/api/v1/media/123/info/",
                    "/api/v1/feed/reels_media/", "/api/v1/accounts/current_user/"}) {
                assertTrue(path, !blocked(path));
                assertTrue(path, !hidden(path));
            }
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void promotionsAreBlockedByDefaultAndCanBeLetThrough() {
        assertTrue(blocked("/api/v1/qp/batch_fetch/"));
        FakePrefs.install();
        try {
            Config.setBlocked("block_promotions", false);
            assertTrue(!blocked("/api/v1/qp/batch_fetch/"));
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void blockedHiddenAndLetThroughRequestsAreCounted() {
        int ads = Block.blockedCount(Block.Reason.ADS);
        assertTrue(blocked("/api/v1/ads/async_ads/"));
        assertEquals(ads + 1, Block.blockedCount(Block.Reason.ADS));

        FakePrefs.install();
        try {
            privacyOff();
            int through = Block.letThroughCount();
            assertTrue(!blocked("/api/v1/telemetry/12345678/upload/"));
            assertEquals(through + 1, Block.letThroughCount());
            assertTrue(Block.letThroughPaths().contains("/api/v1/telemetry/<id>/upload/"));
            Config.setBlocked("privacy_mode", true);
            int privacy = Block.blockedCount(Block.Reason.PRIVACY);
            assertTrue(blocked("/api/v1/logging/client_events/"));
            assertEquals(privacy + 1, Block.blockedCount(Block.Reason.PRIVACY));
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void aHiddenFeedDropsEveryUnitAtParse() {
        assertEquals("feurstagram_blocked", Block.replaceFeedItemType("media_or_ad"));
        FakePrefs.install();
        try {
            Config.setBlocked("block_feed", false);
            assertEquals("media_or_ad", Block.replaceFeedItemType("media_or_ad"));
            assertEquals("feurstagram_blocked", Block.replaceFeedItemType("ad4ad"));
        } finally {
            FakePrefs.uninstall();
        }
    }
}
