package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

/** No Android context here: the store is absent, so only the drafts and defaults are observable. */
public class ConfigTest {

    @After
    public void reset() {
        Config.clearPendingChanges();
        Config.resetRestartFlag();
    }

    @Test
    public void draftsOverrideDefaultsUntilCleared() {
        assertFalse(Config.isStoriesInMessagesShown());
        Config.setPendingBlocked("show_stories_in_messages", true);
        assertTrue(Config.hasPendingChanges());
        assertTrue(Config.isStoriesInMessagesShown());
        Config.clearPendingChange("show_stories_in_messages");
        assertFalse(Config.hasPendingChanges());
        assertFalse(Config.isStoriesInMessagesShown());
    }

    @Test
    public void applyingDraftsWithoutAStoreWritesNothingAndKeepsNoRestart() {
        Config.setPendingBlocked("block_feed", false);
        assertFalse(Config.applyPendingChanges());
        assertFalse(Config.hasPendingChanges());
        assertFalse(Config.isRestartPending());
    }

    @Test
    public void draftsDriveTheDerivedNavigationState() {
        assertTrue(Config.isHomeTabShown());
        Config.setPendingBlocked("nav_show_home", false);
        assertFalse(Config.isHomeTabShown());
        assertFalse(Config.isLandingAvailable("home"));
        assertEquals("home", Config.getLandingPage());
    }

    @Test
    public void detectedInterfaceProfileFollowsTheDrafts() {
        // Defaults: home landing, Home and Search shown, feed blocked -> no profile.
        assertEquals("custom", Settings.detectInterfaceProfile());
        Config.setPendingBlocked("block_feed", false);
        assertEquals("familiar", Settings.detectInterfaceProfile());
    }
}
