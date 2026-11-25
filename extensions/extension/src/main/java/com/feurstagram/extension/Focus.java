package com.feurstagram.extension;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Focus: a stricter set of blocks that applies for a while, on top of the
 * user's own settings, and that cannot be called off once it runs.
 *
 * Two ways in: a session started by hand (15 minutes to a few hours), and
 * weekly windows ("weekdays 09:00 to 18:00"). While either is on, every surface
 * of the focus profile reads as hidden whatever its own toggle says
 * ({@link Config#getBlocked} asks {@link #forces}); the settings show those rows
 * locked, with the end time. Focus only ever hides: it never reveals anything.
 *
 * Not cancellable: a running session cannot be stopped or shortened, only
 * extended; the profile and the windows cannot be edited while focus is on.
 * The end of a session is measured on the clock since boot, so moving the
 * phone's clock forward does not end it; only after a reboot does it fall back
 * to the wall clock. Clearing the app's data or reinstalling still ends
 * everything, as it does the permanent lock.
 */
public final class Focus {

    private Focus() {}

    static final String KEY_UNTIL = "focus_until";
    static final String KEY_UNTIL_ELAPSED = "focus_until_elapsed";
    static final String KEY_BOOT = "focus_boot";
    static final String KEY_PROFILE = "focus_profile";
    static final String KEY_WINDOWS = "focus_windows";

    /** Surfaces focus can hide. */
    static final String[] SURFACES = {
            "block_feed", "block_explore", "block_reels", "block_friends_lane", "block_stories",
            "block_suggested", "block_ads", "block_notifications", "block_notes", "block_instants",
            "block_comments",
    };

    static final String DEFAULT_PROFILE =
            "block_feed,block_explore,block_reels,block_friends_lane,block_suggested,block_ads,block_notifications";

    static final int MAX_WINDOWS = 3;
    static final int[] SESSION_MINUTES = {15, 30, 60, 120};

    // --- Time, replaceable in tests -------------------------------------------

    interface Clock {
        long wallMillis();

        long elapsedMillis();

        /** Device boot count, or -1 when unknown. */
        int bootCount();
    }

    static final Clock SYSTEM_CLOCK = new Clock() {
        @Override public long wallMillis() { return System.currentTimeMillis(); }

        @Override public long elapsedMillis() { return SystemClock.elapsedRealtime(); }

        @Override public int bootCount() {
            try {
                Context context = Config.getAppContext();
                if (context == null) return -1;
                return android.provider.Settings.Global.getInt(context.getContentResolver(),
                        android.provider.Settings.Global.BOOT_COUNT, -1);
            } catch (Throwable t) {
                return -1;
            }
        }
    };

    static Clock sClock = SYSTEM_CLOCK;

    // --- Weekly windows ---------------------------------------------------------

    /** A weekly window: on {@link #days} from {@link #start} to {@link #end}, minutes of the day. */
    static final class Window {
        /** Bit 0 = Monday ... bit 6 = Sunday. */
        final int days;
        final int start;
        final int end;

        Window(int days, int start, int end) {
            this.days = days & 0x7F;
            this.start = clampMinute(start);
            this.end = clampMinute(end);
        }

        boolean on(int dayIndex) {
            return (days & (1 << ((dayIndex % 7 + 7) % 7))) != 0;
        }

        String encode() {
            return days + "|" + start + "|" + end;
        }

        static Window decode(String text) {
            try {
                String[] parts = text.split("\\|");
                if (parts.length != 3) return null;
                Window window = new Window(Integer.parseInt(parts[0].trim()),
                        Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[2].trim()));
                return window.days == 0 ? null : window;
            } catch (Throwable t) {
                return null;
            }
        }

        /** "Weekdays, 09:00–18:00". */
        String describe() {
            return daysLabel(days) + ", " + clock(start) + "–" + clock(end);
        }

        /** Whether the window runs at this minute of the day, on at least one of its days. */
        boolean covers(int minute) {
            if (start < end) return minute >= start && minute < end;
            if (start > end) return minute >= start || minute < end;
            return true;
        }
    }

    static final int WEEKDAYS = 0x1F;
    static final int WEEKEND = 0x60;
    static final int EVERY_DAY = 0x7F;

    static String daysLabel(int days) {
        if (days == EVERY_DAY) return "Every day";
        if (days == WEEKDAYS) return "Weekdays";
        if (days == WEEKEND) return "Weekend";
        String[] names = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((days & (1 << i)) == 0) continue;
            if (out.length() > 0) out.append(' ');
            out.append(names[i]);
        }
        return out.toString();
    }

    static String clock(int minute) {
        return String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60);
    }

    private static int clampMinute(int minute) {
        return Math.max(0, Math.min(24 * 60 - 1, minute));
    }

    static List<Window> windows() {
        List<Window> out = new ArrayList<>();
        SharedPreferences prefs = Config.prefs();
        String raw = prefs == null ? null : prefs.getString(KEY_WINDOWS, null);
        if (raw == null || raw.isEmpty()) return out;
        for (String part : raw.split(";")) {
            Window window = Window.decode(part);
            if (window != null) out.add(window);
        }
        return out;
    }

    private static void writeWindows(List<Window> windows) {
        StringBuilder out = new StringBuilder();
        for (Window window : windows) {
            if (out.length() > 0) out.append(';');
            out.append(window.encode());
        }
        SharedPreferences prefs = Config.prefs();
        if (prefs != null) prefs.edit().putString(KEY_WINDOWS, out.toString()).apply();
        invalidate();
    }

    /** Add a weekly window. Refused while focus is on, or past {@link #MAX_WINDOWS}. */
    static boolean addWindow(Window window) {
        if (window == null || window.days == 0 || isActive()) return false;
        List<Window> windows = windows();
        if (windows.size() >= MAX_WINDOWS) return false;
        windows.add(window);
        writeWindows(windows);
        return true;
    }

    /** Replace every window (an import). Refused while focus is on. */
    static boolean replaceWindows(List<String> encoded) {
        if (isActive() || encoded == null) return false;
        List<Window> windows = new ArrayList<>();
        for (String text : encoded) {
            Window window = Window.decode(text);
            if (window != null && windows.size() < MAX_WINDOWS) windows.add(window);
        }
        writeWindows(windows);
        return true;
    }

    /** Remove a weekly window. Refused while focus is on. */
    static boolean removeWindow(int index) {
        if (isActive()) return false;
        List<Window> windows = windows();
        if (index < 0 || index >= windows.size()) return false;
        windows.remove(index);
        writeWindows(windows);
        return true;
    }

    /** Local day (0 = Monday) and minute of the day of a wall time. */
    private static int[] dayAndMinute(long wall) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(wall);
        int day = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Sunday=1 -> 6, Monday=2 -> 0
        int minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
        return new int[]{day, minute};
    }

    /** The wall time the window running at {@code wall} ends, or 0 if none runs. */
    static long windowEnd(List<Window> windows, long wall) {
        int[] now = dayAndMinute(wall);
        int day = now[0];
        int minute = now[1];
        long dayStart = wall - (minute * 60_000L) - (wall % 60_000L);
        long best = 0;
        for (Window window : windows) {
            long end = 0;
            if (window.start < window.end) {
                if (window.on(day) && minute >= window.start && minute < window.end) {
                    end = dayStart + window.end * 60_000L;
                }
            } else if (window.start > window.end) {
                // Overnight: from start today to end tomorrow.
                if (window.on(day) && minute >= window.start) {
                    end = dayStart + (24 * 60 + window.end) * 60_000L;
                } else if (window.on(day - 1) && minute < window.end) {
                    end = dayStart + window.end * 60_000L;
                }
            } else if (window.on(day)) {
                // Same start and end: the whole day.
                end = dayStart + 24 * 60 * 60_000L;
            }
            best = Math.max(best, end);
        }
        return best;
    }

    // --- Sessions -------------------------------------------------------------

    /** Wall time the running session ends, or 0. */
    static long sessionEnd() {
        SharedPreferences prefs = Config.prefs();
        if (prefs == null) return 0;
        long until = prefs.getLong(KEY_UNTIL, 0);
        if (until <= 0) return 0;
        long wall = sClock.wallMillis();
        int boot = prefs.getInt(KEY_BOOT, -1);
        if (boot != -1 && boot == sClock.bootCount()) {
            // Same boot: the clock since boot cannot be moved by the user.
            long remaining = prefs.getLong(KEY_UNTIL_ELAPSED, 0) - sClock.elapsedMillis();
            return remaining > 0 ? wall + remaining : 0;
        }
        return until > wall ? until : 0;
    }

    /**
     * Start a session, or extend the running one. Never shortens: the end is the
     * later of the current one and now plus {@code minutes}.
     */
    static void startSession(int minutes) {
        if (minutes <= 0) return;
        SharedPreferences prefs = Config.prefs();
        if (prefs == null) return;
        long wall = sClock.wallMillis();
        long elapsed = sClock.elapsedMillis();
        long current = sessionEnd();
        long end = Math.max(current, wall + minutes * 60_000L);
        prefs.edit()
                .putLong(KEY_UNTIL, end)
                .putLong(KEY_UNTIL_ELAPSED, elapsed + (end - wall))
                .putInt(KEY_BOOT, sClock.bootCount())
                .apply();
        invalidate();
    }

    // --- Pause -----------------------------------------------------------------

    /*
     * The opposite of a session: the user's own blocks step aside for a while
     * (a Reel someone sent, an event on the feed) and come back on their own,
     * without touching the settings. It can be stopped any time, since stopping
     * only tightens. Focus still hides its surfaces during a pause, and the
     * permanent lock refuses it outright: a pause is loosening.
     */

    static final String KEY_PAUSE_UNTIL = "pause_until";
    static final int[] PAUSE_MINUTES = {15, 30, 60};

    /** Wall time the pause ends, or 0. */
    static long pauseEnd() {
        SharedPreferences prefs = Config.prefs();
        long until = prefs == null ? 0 : prefs.getLong(KEY_PAUSE_UNTIL, 0);
        return until > sClock.wallMillis() ? until : 0;
    }

    /** Pause the user's blocks for {@code minutes}. Refused under the permanent lock. */
    static boolean startPause(int minutes) {
        SharedPreferences prefs = Config.prefs();
        if (minutes <= 0 || prefs == null || Config.isHardcoreMode()) return false;
        prefs.edit().putLong(KEY_PAUSE_UNTIL, sClock.wallMillis() + minutes * 60_000L).apply();
        invalidate();
        return true;
    }

    static void stopPause() {
        SharedPreferences prefs = Config.prefs();
        if (prefs != null) prefs.edit().remove(KEY_PAUSE_UNTIL).apply();
        invalidate();
    }

    /** A pause runs, and the permanent lock (enabled since, maybe) does not void it. */
    static boolean isPaused() {
        refresh();
        return sPausedUntil > 0 && !Config.isHardcoreMode();
    }

    /** Whether a pause shows this key's surface right now (focus is checked first). */
    static boolean pauseReveals(String key) {
        return key != null && key.startsWith("block_") && isPaused();
    }

    // --- When Instagram is opened, for the schedule suggestion -------------------

    /*
     * Launches per hour of the day, kept on the phone only. With a clear habit
     * (an hour Instagram keeps being opened at) the Focus page offers a window
     * around it; nothing else reads these counts.
     */

    static final String KEY_LAUNCH_HOURS = "launch_hours";
    private static final int MIN_LAUNCHES = 14;
    private static final int MIN_PEAK = 4;

    static int[] launchHours() {
        int[] hours = new int[24];
        SharedPreferences prefs = Config.prefs();
        String raw = prefs == null ? null : prefs.getString(KEY_LAUNCH_HOURS, null);
        if (raw == null) return hours;
        String[] parts = raw.split(",");
        for (int i = 0; i < 24 && i < parts.length; i++) {
            try {
                hours[i] = Math.max(0, Integer.parseInt(parts[i].trim()));
            } catch (NumberFormatException ignored) {
                // a damaged count reads as zero
            }
        }
        return hours;
    }

    /** Count one launch at the current hour. */
    static void noteLaunch() {
        SharedPreferences prefs = Config.prefs();
        if (prefs == null) return;
        int[] hours = launchHours();
        hours[dayAndMinute(sClock.wallMillis())[1] / 60]++;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 24; i++) {
            if (i > 0) out.append(',');
            out.append(hours[i]);
        }
        prefs.edit().putString(KEY_LAUNCH_HOURS, out.toString()).apply();
    }

    /**
     * A daily two-hour window starting at the hour Instagram is opened most, or
     * null: too few launches yet, no clear peak, or a window already covers it.
     */
    static Window suggestedWindow() {
        int[] hours = launchHours();
        int total = 0;
        int peak = 0;
        for (int i = 0; i < 24; i++) {
            total += hours[i];
            if (hours[i] > hours[peak]) peak = i;
        }
        if (total < MIN_LAUNCHES || hours[peak] < MIN_PEAK) return null;
        for (Window window : windows()) {
            if (window.covers(peak * 60 + 30)) return null;
        }
        return new Window(EVERY_DAY, peak * 60, ((peak + 2) % 24) * 60);
    }

    // --- Profile --------------------------------------------------------------

    static Set<String> profile() {
        SharedPreferences prefs = Config.prefs();
        String raw = prefs == null ? DEFAULT_PROFILE : prefs.getString(KEY_PROFILE, DEFAULT_PROFILE);
        Set<String> out = new LinkedHashSet<>();
        for (String key : raw.split(",")) {
            String trimmed = key.trim();
            for (String surface : SURFACES) {
                if (surface.equals(trimmed)) out.add(trimmed);
            }
        }
        return out;
    }

    /** Set the profile. Refused while focus is on, or when it would hide nothing. */
    static boolean setProfile(Set<String> keys) {
        if (isActive() || keys == null) return false;
        StringBuilder out = new StringBuilder();
        for (String surface : SURFACES) {
            if (!keys.contains(surface)) continue;
            if (out.length() > 0) out.append(',');
            out.append(surface);
        }
        if (out.length() == 0) return false;
        SharedPreferences prefs = Config.prefs();
        if (prefs == null) return false;
        prefs.edit().putString(KEY_PROFILE, out.toString()).apply();
        invalidate();
        return true;
    }

    // --- State, cached: asked on every request and layout pass ------------------

    private static final long CACHE_MS = 1000L;
    private static volatile long sCheckedAt = Long.MIN_VALUE;
    private static volatile long sActiveUntil;
    private static volatile Set<String> sForced = Collections.emptySet();
    private static volatile long sPausedUntil;

    static void invalidate() {
        sCheckedAt = Long.MIN_VALUE;
    }

    private static void refresh() {
        // Read on the network thread and on every layout pass: never let it throw.
        long now;
        try {
            now = sClock.elapsedMillis();
        } catch (Throwable t) {
            sActiveUntil = 0;
            sForced = Collections.emptySet();
            sPausedUntil = 0;
            return;
        }
        if (sCheckedAt != Long.MIN_VALUE && now - sCheckedAt < CACHE_MS && now >= sCheckedAt) return;
        long until = 0;
        long paused = 0;
        Set<String> forced = Collections.emptySet();
        try {
            until = Math.max(sessionEnd(), windowEnd(windows(), sClock.wallMillis()));
            if (until > 0) forced = Collections.unmodifiableSet(profile());
            paused = pauseEnd();
        } catch (Throwable ignored) {
            // no store (outside the app): focus and pause are off
        }
        sActiveUntil = until;
        sForced = forced;
        sPausedUntil = paused;
        sCheckedAt = now;
    }

    static boolean isActive() {
        refresh();
        return sActiveUntil > 0;
    }

    /** Wall time focus ends (the later of the session and the running window), or 0. */
    static long activeUntil() {
        refresh();
        return sActiveUntil;
    }

    /** Whether focus hides this key's surface right now (a finer toggle follows its parent). */
    static boolean forces(String key) {
        if (key == null || !key.startsWith("block_")) return false;
        refresh();
        if (sActiveUntil <= 0) return false;
        Set<String> forced = sForced;
        if (forced.contains(key)) return true;
        String parent = Registry.parentOf(key);
        return parent != null && forced.contains(parent);
    }

    /** "Until 14:30" or "Until Mon 09:00". */
    static String untilLabel() {
        return untilLabel(activeUntil());
    }

    /** "until 14:30" for the running pause. */
    static String pauseLabel() {
        refresh();
        return untilLabel(sPausedUntil);
    }

    private static String untilLabel(long until) {
        if (until <= 0) return "Off";
        Calendar end = Calendar.getInstance();
        end.setTimeInMillis(until);
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(sClock.wallMillis());
        String time = String.format(Locale.US, "%02d:%02d",
                end.get(Calendar.HOUR_OF_DAY), end.get(Calendar.MINUTE));
        boolean sameDay = end.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                && end.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR);
        if (sameDay) return "until " + time;
        String[] names = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
        return "until " + names[end.get(Calendar.DAY_OF_WEEK) - 1] + " " + time;
    }

    /** One line for the settings overview. */
    static String summary() {
        if (isActive()) return "On, " + untilLabel();
        if (isPaused()) return "Filters paused " + pauseLabel();
        List<Window> windows = windows();
        if (windows.isEmpty()) return "Off";
        return windows.size() == 1 ? "Scheduled: " + windows.get(0).describe()
                : "Scheduled: " + windows.size() + " windows";
    }
}
