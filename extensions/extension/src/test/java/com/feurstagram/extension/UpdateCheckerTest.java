package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class UpdateCheckerTest {
    private static final long DAY = UpdateChecker.PROMPT_INTERVAL_MS;

    @Test
    public void automaticPageComesAtMostOnceADayPerVersion() {
        long shown = 1_000_000_000L;
        assertTrue("never shown", UpdateChecker.promptDue(shown, 0L, 0, 30));
        assertFalse("same version, an hour later", UpdateChecker.promptDue(shown + 3_600_000L, shown, 30, 30));
        assertFalse("same version, just under a day", UpdateChecker.promptDue(shown + DAY - 1, shown, 30, 30));
        assertTrue("same version, a day later", UpdateChecker.promptDue(shown + DAY, shown, 30, 30));
        assertTrue("a newer version is news at once", UpdateChecker.promptDue(shown + 1, shown, 30, 31));
        assertTrue("a clock set back does not hold it forever", UpdateChecker.promptDue(shown - 1, shown, 30, 30));
    }

    private static UpdateChecker.Release release(int code, boolean betaAllowed) {
        return new UpdateChecker.Release(code, "v9.9.9", null, null, 0L, null, false, betaAllowed);
    }

    @Test
    public void pendingUpdateLastsUntilInstalledOrWithdrawn() {
        FakePrefs.install();
        try {
            assertFalse(UpdateChecker.hasPendingUpdate());
            UpdateChecker.rememberPending(release(UpdateChecker.CURRENT_CUSTOM_VERSION_CODE + 1, false));
            assertTrue(UpdateChecker.hasPendingUpdate());
            assertEquals("v9.9.9", UpdateChecker.pendingUpdateName());
            // What the running build already is (or older) is never pending.
            UpdateChecker.rememberPending(release(UpdateChecker.CURRENT_CUSTOM_VERSION_CODE, false));
            assertFalse(UpdateChecker.hasPendingUpdate());
            UpdateChecker.rememberPending(release(UpdateChecker.CURRENT_CUSTOM_VERSION_CODE + 1, false));
            UpdateChecker.clearPending();
            assertFalse(UpdateChecker.hasPendingUpdate());
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void pendingUpdateBelongsToTheChannelItWasFoundOn() {
        FakePrefs.install();
        try {
            Config.setBlocked("beta_updates", true);
            UpdateChecker.rememberPending(release(UpdateChecker.CURRENT_CUSTOM_VERSION_CODE + 1, true));
            assertTrue(UpdateChecker.hasPendingUpdate());
            // Beta builds turned off: a beta found earlier is no longer on offer.
            Config.setBlocked("beta_updates", false);
            assertFalse(UpdateChecker.hasPendingUpdate());
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void whatsNewPrimaryActionUsesUpdateWhenApkIsAvailable() {
        assertEquals("Update", UpdateChecker.whatsNewPrimaryActionLabel("https://example.com/feurstagram.apk"));
    }

    @Test
    public void whatsNewPrimaryActionFallsBackToReleasePageWithoutApk() {
        assertEquals("Release page", UpdateChecker.whatsNewPrimaryActionLabel(null));
    }

    @Test
    public void splitReleaseSectionsKeepsMultiSectionMarkdown() {
        String notes = "# A\n- one\n\n# B\n- two";
        List<String> sections = UpdateChecker.splitReleaseSections(notes);
        assertNotNull(sections);
        assertEquals(2, sections.size());
    }

    @Test
    public void parseReleaseHistoryReturnsReleaseList() {
        String json = "[{\"tag_name\":\"v1.0.9\",\"body\":\"# 1.0.9\n- fix\"},{\"tag_name\":\"v1.0.8\",\"body\":\"# 1.0.8\n- new\"}]";
        List<UpdateChecker.ReleaseHistoryEntry> releases = UpdateChecker.parseReleaseHistory(json);
        assertNotNull(releases);
        assertEquals(2, releases.size());
        assertEquals("v1.0.9", releases.get(0).tag);
    }

    @Test
    public void onlyHttpsApkUrlsAreTrusted() {
        assertTrue(UpdateChecker.isTrustedApkUrl("https://example.com/feurstagram.apk"));
        assertFalse(UpdateChecker.isTrustedApkUrl("http://example.com/feurstagram.apk"));
        assertFalse(UpdateChecker.isTrustedApkUrl("https://user:pw@example.com/feurstagram.apk"));
        assertFalse(UpdateChecker.isTrustedApkUrl("ftp://example.com/feurstagram.apk"));
        assertFalse(UpdateChecker.isTrustedApkUrl(null));
    }

    @Test
    public void cloneBuildsOnlyGetTheirOwnAsset() {
        String json = "{\"apkUrl\":\"https://x/feurstagram.apk\",\"apkUrlClone\":\"https://x/feurstagram-clone.apk\"}";
        assertEquals("https://x/feurstagram.apk", UpdateChecker.apkUrlFor(json, false));
        assertEquals("https://x/feurstagram-clone.apk", UpdateChecker.apkUrlFor(json, true));
        assertNull(UpdateChecker.apkUrlFor("{\"apkUrl\":\"https://x/feurstagram.apk\"}", true));
        assertNull(UpdateChecker.apkUrlFor("{\"apkUrl\":\"http://x/feurstagram.apk\"}", false));
    }

    @Test
    public void sha256FieldIsOnlyAcceptedAsHex() {
        String hex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        assertEquals(hex, UpdateChecker.extractCustomSha256("{\"sha256\":\"" + hex.toUpperCase() + "\"}"));
        assertNull(UpdateChecker.extractCustomSha256("{\"sha256\":\"not-a-hash\"}"));
        assertNull(UpdateChecker.extractCustomSha256("{}"));
    }

    private static String manifest(int code, String name, String apk) {
        return "{\"versionCode\": " + code + ", \"versionName\": \"" + name + "\", \"apkUrl\": \"" + apk + "\"}";
    }

    private static final String STABLE = manifest(15, "1.2.0", "https://x/feurstagram.apk");
    private static final String OLD_BETA = manifest(14, "1.2.0-beta.1", "https://x/feurstagram-beta.apk");
    private static final String NEW_BETA = manifest(16, "1.3.0-beta.1", "https://x/feurstagram-beta.apk");

    @Test
    public void aStableNewerThanTheBetaIsOfferedToBetaUsers() {
        UpdateChecker.Release release = UpdateChecker.chooseRelease(STABLE, OLD_BETA, true, false);
        assertEquals(15, release.versionCode);
        assertFalse(release.beta);
        assertEquals("https://x/feurstagram.apk", release.apkUrl);
    }

    @Test
    public void aNewerBetaWinsOnlyWhenBetaIsAllowed() {
        UpdateChecker.Release beta = UpdateChecker.chooseRelease(STABLE, NEW_BETA, true, false);
        assertEquals(16, beta.versionCode);
        assertTrue(beta.beta);
        assertEquals("https://x/feurstagram-beta.apk", beta.apkUrl);

        UpdateChecker.Release stable = UpdateChecker.chooseRelease(STABLE, NEW_BETA, false, false);
        assertEquals(15, stable.versionCode);
        assertFalse(stable.beta);
    }

    @Test
    public void aTieGoesToStable() {
        String sameCodeBeta = manifest(15, "1.2.0-rc", "https://x/feurstagram-beta.apk");
        assertFalse(UpdateChecker.chooseRelease(STABLE, sameCodeBeta, true, false).beta);
    }

    @Test
    public void oneMissingManifestFallsBackToTheOther() {
        assertEquals(15, UpdateChecker.chooseRelease(STABLE, null, true, false).versionCode);
        assertEquals(15, UpdateChecker.chooseRelease(STABLE, "not json", true, false).versionCode);
        assertEquals(16, UpdateChecker.chooseRelease(null, NEW_BETA, true, false).versionCode);
        assertNull(UpdateChecker.chooseRelease(null, NEW_BETA, false, false));
        assertNull(UpdateChecker.chooseRelease(null, null, true, false));
    }

    @Test
    public void aReleaseKnowsWhichChannelSettingChoseIt() {
        UpdateChecker.Release beta = UpdateChecker.chooseRelease(STABLE, NEW_BETA, true, false);
        // Beta turned off afterwards: the beta build is neither current nor allowed.
        assertFalse(beta.matchesChannel(false));
        assertFalse(beta.isAllowed(false));
        assertTrue(beta.isAllowed(true));

        UpdateChecker.Release stable = UpdateChecker.chooseRelease(STABLE, NEW_BETA, false, false);
        // Beta turned on afterwards: stable stays installable but must be re-resolved.
        assertTrue(stable.isAllowed(true));
        assertFalse(stable.matchesChannel(true));
        assertTrue(stable.matchesChannel(false));
    }

    @Test
    public void onlyAHigherVersionCodeThanTheInstalledBuildIsNewer() {
        int installed = UpdateChecker.CURRENT_CUSTOM_VERSION_CODE;
        assertFalse(UpdateChecker.chooseRelease(manifest(installed, "same", "https://x/a.apk"), null, false, false)
                .isNewerThanInstalled());
        assertTrue(UpdateChecker.chooseRelease(manifest(installed + 1, "next", "https://x/a.apk"), null, false, false)
                .isNewerThanInstalled());
    }

    @Test
    public void aMinimumSupportedVersionAboveTheInstalledOneMakesTheUpdateRequired() {
        int installed = UpdateChecker.CURRENT_CUSTOM_VERSION_CODE;
        String required = "{\"versionCode\": " + (installed + 1) + ", \"versionName\": \"next\", "
                + "\"apkUrl\": \"https://x/a.apk\", \"minSupportedVersionCode\": " + (installed + 1) + "}";
        assertTrue(UpdateChecker.chooseRelease(required, null, false, false).installedIsUnsupported());
        String optional = required.replace("\"minSupportedVersionCode\": " + (installed + 1),
                "\"minSupportedVersionCode\": " + installed);
        assertFalse(UpdateChecker.chooseRelease(optional, null, false, false).installedIsUnsupported());
        assertFalse(UpdateChecker.chooseRelease(manifest(installed + 1, "next", "https://x/a.apk"), null, false, false)
                .installedIsUnsupported());
    }

    @Test
    public void committedBetaChannelIgnoresDrafts() {
        FakePrefs prefs = FakePrefs.install();
        try {
            Config.setPendingBlocked("beta_updates", true);
            assertTrue(Config.isBetaUpdatesEnabled());
            assertFalse(Config.isBetaUpdatesCommitted());
            Config.applyPendingChanges();
            assertTrue(Config.isBetaUpdatesCommitted());
        } finally {
            FakePrefs.uninstall();
        }
    }

    @Test
    public void embeddedReleaseNotesDescribeTheRunningVersionInSections() {
        String notes = UpdateChecker.CURRENT_CUSTOM_RELEASE_NOTES;
        // The title may carry a suffix ("(early access)") but names this exact version.
        assertTrue(notes.startsWith("# Feurstagram " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME));
        String title = notes.substring(0, notes.indexOf('\n'));
        assertTrue(title, title.equals("# Feurstagram " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME)
                || title.startsWith("# Feurstagram " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME + " "));
        // A literal backslash-n would mean the constant was generated as escaped text.
        assertFalse(notes.contains("\\n"));
        assertTrue(UpdateChecker.splitReleaseSections(notes).size() >= 3);
    }
}
