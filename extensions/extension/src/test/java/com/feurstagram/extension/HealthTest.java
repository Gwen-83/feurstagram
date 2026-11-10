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
}
