package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The permanent lock's rules, on an in-memory store. */
public class HardcoreTest {

    @Before
    public void setUp() {
        FakePrefs.install();
    }

    @After
    public void tearDown() {
        FakePrefs.uninstall();
    }

    private static void lockWithSession() {
        Config.enableHardcoreMode();
        Config.captureBaseline();
    }

    @Test
    public void aSurfaceHiddenAtSessionStartCannotBeRevealed() {
        Config.setBlocked("block_reels", true);
        lockWithSession();
        assertFalse(Config.setBlocked("block_reels", false));
        assertTrue(Config.isReelsBlocked());
        assertTrue(Config.lockReason("block_reels").startsWith("Frozen by the permanent lock"));
    }

    @Test
    public void hidingMoreIsAlwaysAllowedAndAMistakeCanBeUndoneInTheSameSession() {
        Config.setBlocked("block_stories", false);
        lockWithSession();
        assertTrue(Config.setBlocked("block_stories", true));
        assertTrue("not hidden at session start", Config.setBlocked("block_stories", false));
        assertNull(Config.lockReason("block_stories"));
    }

    @Test
    public void navigationIconsUseTheOppositePolarity() {
        Config.setBlocked("nav_show_reels", false); // hidden
        lockWithSession();
        assertFalse(Config.setBlocked("nav_show_reels", true));
        assertTrue(Config.setBlocked("nav_show_profile", false));
    }

    @Test
    public void finerTogglesInheritTheirParentsFreeze() {
        Config.setBlocked("block_ads", true); // block_ads_feed unset: follows it
        lockWithSession();
        assertFalse(Config.setBlocked("block_ads_feed", false));
        assertTrue(Config.isAdsInFeedBlocked());
    }

    @Test
    public void draftsGoThroughTheLockWhenApplied() {
        Config.setBlocked("block_feed", true);
        lockWithSession();
        Config.setPendingBlocked("block_feed", false);
        Config.setPendingBlocked("block_notifications", true);
        assertTrue(Config.applyPendingChanges());
        assertTrue(Config.isFeedBlocked());
        assertTrue(Config.isNotificationsButtonBlocked());
        assertTrue(Config.isRestartPending());
    }

    @Test
    public void withoutTheLockEverythingIsWritable() {
        Config.setBlocked("block_feed", true);
        Config.captureBaseline();
        assertTrue(Config.setBlocked("block_feed", false));
        assertNull(Config.lockReason("block_feed"));
        assertEquals(false, Config.isFeedBlocked());
    }
}
