package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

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
}
