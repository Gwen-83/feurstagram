package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/**
 * The release metadata agrees with the code: version.json, the embedded notes,
 * the changelog and compatibility.json. These drifted apart by hand before.
 */
public class ReleaseConsistencyTest {

    /** Unit tests run from the module directory; the repository root is two up. */
    private static File root() {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 4 && dir != null; i++, dir = dir.getParentFile()) {
            if (new File(dir, "version.json").isFile()) return dir;
        }
        throw new AssertionError("version.json not found above " + System.getProperty("user.dir"));
    }

    private static String read(String name) throws Exception {
        return new String(Files.readAllBytes(new File(root(), name).toPath()), StandardCharsets.UTF_8);
    }

    /** A pre-release (a "-beta" name) ships on the beta manifest, anything else on the stable one. */
    private static boolean isBeta() {
        return UpdateChecker.CURRENT_CUSTOM_VERSION_NAME.contains("-");
    }

    @Test
    public void theManifestOfThisChannelMatchesTheBuildConstants() throws Exception {
        String file = isBeta() ? "version-beta.json" : "version.json";
        Map<?, ?> manifest = (Map<?, ?>) Json.parse(read(file));
        assertEquals(file, (long) UpdateChecker.CURRENT_CUSTOM_VERSION_CODE, manifest.get("versionCode"));
        assertEquals(file, UpdateChecker.CURRENT_CUSTOM_VERSION_NAME, manifest.get("versionName"));
        assertEquals("embedded notes and " + file + " notes differ",
                UpdateChecker.CURRENT_CUSTOM_RELEASE_NOTES, manifest.get("releaseNotes"));
        assertTrue(UpdateChecker.isTrustedApkUrl((String) manifest.get("apkUrl")));
        assertTrue(UpdateChecker.CURRENT_CUSTOM_RELEASE_NOTES.startsWith(
                "# Feurstagram " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME));
    }

    @Test
    public void aBetaNeverReplacesTheStableApk() throws Exception {
        if (!isBeta()) return;
        Map<?, ?> stable = (Map<?, ?>) Json.parse(read("version.json"));
        Map<?, ?> beta = (Map<?, ?>) Json.parse(read("version-beta.json"));
        assertTrue("a beta must be newer than the stable release",
                (Long) beta.get("versionCode") > (Long) stable.get("versionCode"));
        assertFalse("the beta APK must not overwrite the stable one",
                beta.get("apkUrl").equals(stable.get("apkUrl")));
    }

    @Test
    public void theChangelogOpensOnThisVersion() throws Exception {
        String changelog = read("CHANGELOG.md");
        int first = changelog.indexOf("## [");
        // Work in progress sits under an Unreleased heading, above the release.
        if (changelog.startsWith("## [Unreleased]", first)) first = changelog.indexOf("## [", first + 1);
        assertTrue(first >= 0);
        assertTrue("CHANGELOG.md does not start with " + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME,
                changelog.startsWith("## [" + UpdateChecker.CURRENT_CUSTOM_VERSION_NAME + "]", first));
    }

    @Test
    public void compatibilityJsonListsTestedInstagramBuilds() throws Exception {
        Map<?, ?> compat = (Map<?, ?>) Json.parse(read("compatibility.json"));
        List<?> tested = (List<?>) compat.get("tested");
        assertFalse(tested.isEmpty());
        for (Object entry : tested) {
            Map<?, ?> map = (Map<?, ?>) entry;
            assertTrue(map.get("instagram") instanceof String);
            assertTrue(map.get("status") instanceof String);
        }
        assertFalse("BuildConfig carries the tested list", BuildConfig.TESTED_INSTAGRAM.isEmpty());
    }
}
