package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.net.URI;

import org.junit.Test;

/**
 * Runs with no Android context: every toggle is at its default (feed, explore,
 * reels, suggestions and ads hidden; stories shown; promotions and privacy modes off).
 */
public class BlockTest {

    private static final String HOST = "https://i.instagram.com";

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

    private static final String[] NATIVE_TRAFFIC = {
            "/api/v1/logging/client_events/", "/api/v1/stats/foo/", "/api/v1/media/123/seen/",
            "/api/v1/fbupload/", "/api/v1/async_critical_notices/", "/api/v1/commerce/foo/",
            "/api/v1/feed/timeline/", "/api/v1/clips/home/", "/api/v1/ads/async_ads/",
            "/api/v1/discover/ayml/", "/api/v1/qp/batch_fetch/",
    };

    @Test
    public void byDefaultNoRequestIsCancelled() {
        for (String path : NATIVE_TRAFFIC) assertTrue(path, !blocked(path));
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
    public void privacyNeedlesStayOffWhenTheModesAreOff() {
        // Formerly blocked through the over-broad "/data/" and "/session/" needles.
        assertTrue(!blocked("/api/v1/users/data/"));
        assertTrue(!blocked("/api/v1/accounts/session/"));
        assertTrue(!blocked("/api/v1/telemetry/"));
    }

    @Test
    public void privacyLevelsCancelTheirRequestsButNeverSecurityNotices() {
        FakePrefs.install();
        try {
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
    public void promotionsAreOptIn() {
        assertTrue(!blocked("/api/v1/qp/batch_fetch/"));
        FakePrefs.install();
        try {
            Config.setBlocked("block_ads", true);
            assertTrue(!blocked("/api/v1/qp/batch_fetch/"));
            Config.setBlocked("block_promotions", true);
            assertTrue(blocked("/api/v1/qp/batch_fetch/"));
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void blockedHiddenAndLetThroughRequestsAreCounted() {
        int ads = Block.blockedCount(Block.Reason.ADS);
        int through = Block.letThroughCount();
        ResponseFilter.start(new Object(), URI.create(HOST + "/api/v1/ads/async_ads/"), 200);
        assertTrue(!blocked("/api/v1/telemetry/12345678/upload/"));
        assertEquals(ads + 1, Block.blockedCount(Block.Reason.ADS));
        assertEquals(through + 1, Block.letThroughCount());
        assertTrue(Block.letThroughPaths().contains("/api/v1/telemetry/<id>/upload/"));

        FakePrefs.install();
        try {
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
