package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

public class HealthTest {

    @Test
    public void everyHookIsReportedOnce() {
        List<Health.Check> checks = Health.checks(null);
        Set<String> labels = new HashSet<>();
        for (Health.Check check : checks) labels.add(check.label);
        for (Health.Hook hook : Health.Hook.values()) assertTrue(hook.label, labels.contains(hook.label));
    }

    @Test
    public void aSeenHookIsActive() {
        Health.seen(Health.Hook.POPUPS);
        for (Health.Check check : Health.checks(null)) {
            if (check.label.equals(Health.Hook.POPUPS.label)) assertEquals(Health.Level.OK, check.level);
        }
    }

    @Test
    public void anUnpatchedStubIsAProblem() {
        // Off a device the tray getter stub is never rewritten.
        assertTrue(Health.problemCount(Health.checks(null)) >= 1);
    }

    @Test
    public void testedVersionsComeFromTheBuild() {
        String first = BuildConfig.TESTED_INSTAGRAM.split(",")[0];
        assertTrue(Health.isTestedInstagram(first));
        assertFalse(Health.isTestedInstagram("1.0.0"));
        assertFalse(Health.isTestedInstagram(null));
    }

    @Test
    public void everyIdHasAFeature() {
        Set<String> names = new HashSet<>();
        for (Ids.Entry entry : Ids.ALL) {
            assertTrue(entry.name, names.add(entry.name));
            assertFalse(entry.feature.isEmpty());
        }
    }

    @Test
    public void untestedPartialAndTestedAreTold() {
        assertEquals(Health.Status.UNTESTED, Health.status(null));
        assertEquals(Health.Status.UNTESTED, Health.status("1.0.0"));
        String first = BuildConfig.TESTED_INSTAGRAM.split(",")[0];
        boolean partial = ("," + BuildConfig.PARTIAL_INSTAGRAM + ",").contains("," + first + ",");
        assertEquals(partial ? Health.Status.PARTIAL : Health.Status.TESTED, Health.status(first));
    }

    @Test
    public void everyProblemSaysWhatToDo() {
        Health.refused("Test hider (view)", "test");
        for (Health.Check check : Health.checks(null)) {
            if (check.level == Health.Level.ERROR || check.label.equals("Test hider (view)")) {
                assertTrue(check.label, check.fix != null && !check.fix.isEmpty());
            }
        }
    }

    @Test
    public void historyKeepsTheNewestFirstAndIsCapped() {
        FakePrefs.install();
        try {
            for (int i = 0; i < Health.MAX_HISTORY + 5; i++) Health.record("change " + i);
            List<String> history = Health.history();
            assertEquals(Health.MAX_HISTORY, history.size());
            assertTrue(history.get(0).endsWith("change " + (Health.MAX_HISTORY + 4)));
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void doneRecordsWhatWasSavedAndTheReportShowsIt() {
        FakePrefs.install();
        try {
            Config.setPendingBlocked("block_stories", true);
            assertEquals("Stories: Shown → Hidden", Config.describePendingChanges().get(0));
            Config.applyPendingChanges();
            assertTrue(Health.history().get(0).endsWith("Saved: Stories: Shown → Hidden"));
            String report = Health.report(null);
            assertTrue(report.contains("Hidden now: "));
            assertTrue(report.contains("Stories"));
            assertTrue(report.contains("Recent changes"));
            assertTrue(report.contains("Tracking-like requests let through"));
        } finally {
            FakePrefs.uninstall();
        }
    }
}
