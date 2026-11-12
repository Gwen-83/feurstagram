package com.feurstagram.extension;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.net.URI;

import org.junit.Test;

/**
 * Runs with no Android context: every toggle is at its default (feed, explore,
 * reels, suggestions and ads blocked; stories allowed; privacy modes off).
 */
public class BlockTest {

    private static boolean blocked(String path) {
        try {
            Block.throwIfBlocked(URI.create("https://i.instagram.com" + path));
            return false;
        } catch (IOException expected) {
            return true;
        }
    }

    @Test
    public void analyticsAreAlwaysBlocked() {
        assertTrue(blocked("/api/v1/logging/client_events/"));
        assertTrue(blocked("/api/v1/stats/foo/"));
        assertTrue(blocked("/api/v1/media/123/seen/"));
    }

    @Test
    public void defaultTogglesBlockTheFeedButNotStoriesOrMessages() {
        assertTrue(blocked("/api/v1/feed/timeline/"));
        assertTrue(blocked("/api/v1/clips/home/"));
        assertTrue(!blocked("/api/v1/feed/reels_tray/"));
        assertTrue(!blocked("/api/v1/direct_v2/inbox/"));
    }

    @Test
    public void privacyNeedlesStayOffWhenTheModesAreOff() {
        // Formerly blocked through the over-broad "/data/" and "/session/" needles.
        assertTrue(!blocked("/api/v1/users/data/"));
        assertTrue(!blocked("/api/v1/accounts/session/"));
        assertTrue(!blocked("/api/v1/telemetry/"));
    }

    @Test
    public void nullAndPathlessUrisPassThrough() throws IOException {
        Block.throwIfBlocked(null);
        Block.throwIfBlocked(URI.create("mailto:nobody@example.com"));
        try {
            Block.throwIfBlocked(URI.create("https://i.instagram.com/api/v1/feed/timeline/"));
            fail("timeline should be blocked by default");
        } catch (IOException expected) {
            // ok
        }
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
            assertTrue(blocked("/api/v1/feed/timeline/"));
            assertTrue(blocked("/api/v1/feed/reels_tray/"));
            assertTrue(blocked("/api/v1/clips/discover/stream/"));
            assertTrue(blocked("/api/v1/discover/topical_explore/"));
            for (String path : new String[]{
                    "/api/v1/direct_v2/inbox/", "/api/v1/direct_v2/threads/123/", "/api/v1/direct_v2/threads/broadcast/text/",
                    "/api/v1/users/123/info/", "/api/v1/feed/user/123/", "/api/v1/users/search/",
                    "/api/v1/fbsearch/topsearch_flat/", "/api/v1/media/configure/", "/api/v1/media/123/info/",
                    "/api/v1/feed/reels_media/", "/api/v1/accounts/current_user/"}) {
                assertTrue(path, !blocked(path));
            }
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void promotionsFollowTheAdsToggle() {
        assertTrue(blocked("/api/v1/qp/batch_fetch/"));
        FakePrefs.install();
        try {
            Config.setBlocked("block_ads", false);
            assertTrue(!blocked("/api/v1/qp/batch_fetch/"));
            Config.setBlocked("block_promotions", true);
            assertTrue(blocked("/api/v1/qp/batch_fetch/"));
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void blockedAndLetThroughRequestsAreCounted() {
        int ads = Block.blockedCount(Block.Reason.ADS);
        int always = Block.blockedCount(Block.Reason.ALWAYS);
        int through = Block.letThroughCount();
        assertTrue(blocked("/api/v1/ads/async_ads/"));
        assertTrue(blocked("/api/v1/logging/client_events/"));
        assertTrue(!blocked("/api/v1/telemetry/12345678/upload/"));
        assertTrue(Block.blockedCount(Block.Reason.ADS) == ads + 1);
        assertTrue(Block.blockedCount(Block.Reason.ALWAYS) == always + 1);
        assertTrue(Block.letThroughCount() == through + 1);
        assertTrue(Block.letThroughPaths().contains("/api/v1/telemetry/<id>/upload/"));
    }
}
