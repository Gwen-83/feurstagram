package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.TimeZone;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class FocusTest {

    static final class FakeClock implements Focus.Clock {
        long wall;
        long elapsed = 1_000_000L;
        int boot = 7;

        @Override public long wallMillis() { return wall; }
        @Override public long elapsedMillis() { return elapsed; }
        @Override public int bootCount() { return boot; }

        void advance(long millis) {
            wall += millis;
            elapsed += millis;
            Focus.invalidate();
        }
    }

    private FakeClock clock;
    private TimeZone savedZone;

    /** 2026-11-11 is a Wednesday. */
    private static long at(int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        calendar.clear();
        calendar.set(2026, Calendar.NOVEMBER, day, hour, minute, 0);
        return calendar.getTimeInMillis();
    }

    @Before
    public void setUp() {
        savedZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        FakePrefs.install();
        clock = new FakeClock();
        clock.wall = at(11, 10, 0);
        Focus.sClock = clock;
        Focus.invalidate();
    }

    @After
    public void tearDown() {
        FakePrefs.uninstall();
        TimeZone.setDefault(savedZone);
    }

    @Test
    public void aSessionHidesItsProfileOverTheUsersOwnSettings() {
        Config.setBlocked("block_feed", false);
        Config.setBlocked("block_stories", false);
        assertFalse(Config.isFeedBlocked());

        Focus.startSession(30);
        assertTrue(Focus.isActive());
        assertTrue(Config.isFeedBlocked());
        assertTrue("finer toggles follow their parent", Config.isAdsInFeedBlocked());
        assertFalse("not in the default profile", Config.isStoriesBlocked());
        assertFalse("configured value untouched", Config.getConfigured("block_feed"));

        clock.advance(31 * 60_000L);
        assertFalse(Focus.isActive());
        assertFalse(Config.isFeedBlocked());
    }

    @Test
    public void aSessionCanBeExtendedButNeverShortened() {
        Focus.startSession(60);
        long end = Focus.activeUntil();
        Focus.startSession(15);
        assertEquals(end, Focus.activeUntil());
        Focus.startSession(120);
        assertTrue(Focus.activeUntil() > end);
    }

    @Test
    public void movingTheWallClockForwardDoesNotEndASessionInTheSameBoot() {
        Focus.startSession(30);
        clock.wall += 24 * 60 * 60_000L; // the user moves the date forward
        Focus.invalidate();
        assertTrue(Focus.isActive());
    }

    @Test
    public void afterARebootTheWallClockDecides() {
        Focus.startSession(30);
        clock.boot = 8;
        clock.elapsed = 5_000L;
        Focus.invalidate();
        assertTrue(Focus.isActive());
        clock.wall += 31 * 60_000L;
        Focus.invalidate();
        assertFalse(Focus.isActive());
    }

    @Test
    public void profileAndScheduleAreFrozenWhileFocusRuns() {
        assertTrue(Focus.addWindow(new Focus.Window(Focus.WEEKEND, 9 * 60, 12 * 60)));
        Focus.startSession(30);
        assertFalse(Focus.setProfile(new HashSet<>(Arrays.asList("block_feed"))));
        assertFalse(Focus.addWindow(new Focus.Window(Focus.WEEKDAYS, 9 * 60, 18 * 60)));
        assertFalse(Focus.removeWindow(0));
        assertEquals(1, Focus.windows().size());
    }

    @Test
    public void aProfileMustHideSomething() {
        assertFalse(Focus.setProfile(new HashSet<String>()));
        assertTrue(Focus.setProfile(new HashSet<>(Arrays.asList("block_stories", "not_a_key"))));
        assertEquals(new HashSet<>(Arrays.asList("block_stories")), Focus.profile());
    }

    @Test
    public void weekdayWindowsFollowTheDayAndTime() {
        Focus.addWindow(new Focus.Window(Focus.WEEKDAYS, 9 * 60, 18 * 60));
        assertTrue("Wednesday 10:00", Focus.isActive());
        assertEquals(at(11, 18, 0), Focus.activeUntil());

        clock.wall = at(11, 18, 0);
        Focus.invalidate();
        assertFalse("ends at 18:00", Focus.isActive());

        clock.wall = at(14, 10, 0);
        Focus.invalidate();
        assertFalse("Saturday", Focus.isActive());
    }

    @Test
    public void overnightWindowsRunPastMidnight() {
        // Tuesday only, 22:00 to 06:00.
        Focus.addWindow(new Focus.Window(1 << 1, 22 * 60, 6 * 60));
        clock.wall = at(10, 23, 0); // Tuesday 23:00
        Focus.invalidate();
        assertTrue(Focus.isActive());
        clock.wall = at(11, 5, 30); // Wednesday 05:30, still Tuesday's window
        Focus.invalidate();
        assertTrue(Focus.isActive());
        assertEquals(at(11, 6, 0), Focus.activeUntil());
        clock.wall = at(11, 23, 0); // Wednesday 23:00: not a Tuesday
        Focus.invalidate();
        assertFalse(Focus.isActive());
    }

    @Test
    public void windowsSurviveTheirTextForm() {
        Focus.Window window = new Focus.Window(Focus.WEEKDAYS, 9 * 60 + 30, 17 * 60);
        Focus.Window back = Focus.Window.decode(window.encode());
        assertEquals(window.days, back.days);
        assertEquals(window.start, back.start);
        assertEquals(window.end, back.end);
        assertEquals("Weekdays, 09:30–17:00", back.describe());
        assertEquals(null, Focus.Window.decode("garbage"));
        assertEquals(null, Focus.Window.decode("0|60|120"));
    }

    @Test
    public void lockReasonNamesFocusWhileItRuns() {
        assertEquals(null, Config.lockReason("block_feed"));
        Focus.startSession(30);
        assertTrue(Config.lockReason("block_feed").startsWith("Hidden by focus"));
        assertEquals(null, Config.lockReason("block_stories"));
    }

    @Test
    public void aPauseShowsTheUsersBlocksUntilItEnds() {
        assertTrue(Config.isReelsBlocked());
        assertTrue(Focus.startPause(15));
        assertFalse(Config.isReelsBlocked());
        assertFalse(Config.isAdsBlocked());
        // Only content blocks: the icons and the app settings stay as set.
        assertFalse(Config.isReelsTabShown());
        assertTrue(Config.arePopupsHidden());
        // The settings themselves are untouched.
        assertTrue(Config.getConfigured("block_reels"));
        clock.advance(16 * 60_000L);
        assertTrue(Config.isReelsBlocked());
    }

    @Test
    public void focusWinsOverAPauseAndAPauseCanStopEarly() {
        Focus.startSession(30);
        Focus.startPause(15);
        assertTrue(Config.isFeedBlocked());   // in the focus profile
        assertFalse(Config.isNotesBlocked()); // not in it: the pause shows it
        Focus.stopPause();
        assertTrue(Config.isNotesBlocked());
    }

    @Test
    public void thePermanentLockRefusesAPause() {
        Config.enableHardcoreMode();
        assertFalse(Focus.startPause(15));
        assertTrue(Config.isReelsBlocked());
    }

    @Test
    public void aClearLaunchHabitSuggestsAWindowOnce() {
        assertEquals(null, Focus.suggestedWindow());
        clock.wall = at(11, 21, 10);
        for (int i = 0; i < 10; i++) Focus.noteLaunch();
        clock.wall = at(11, 8, 0);
        for (int i = 0; i < 4; i++) Focus.noteLaunch();
        Focus.Window suggested = Focus.suggestedWindow();
        assertEquals(21 * 60, suggested.start);
        assertEquals(23 * 60, suggested.end);
        assertEquals(Focus.EVERY_DAY, suggested.days);
        assertTrue(Focus.addWindow(suggested));
        assertEquals(null, Focus.suggestedWindow());
    }
}
