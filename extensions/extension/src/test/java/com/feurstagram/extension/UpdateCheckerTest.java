package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class UpdateCheckerTest {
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
