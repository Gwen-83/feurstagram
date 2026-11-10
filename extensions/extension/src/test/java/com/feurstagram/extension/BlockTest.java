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
}
