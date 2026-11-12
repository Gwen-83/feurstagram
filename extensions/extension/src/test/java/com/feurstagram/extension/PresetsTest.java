package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class PresetsTest {

    @Before
    public void setUp() {
        FakePrefs.install();
    }

    @After
    public void tearDown() {
        FakePrefs.uninstall();
    }

    @Test
    public void exportThenImportRestoresEverySetting() throws Exception {
        Config.setBlocked("block_feed", false);
        Config.setBlocked("block_stories", true);
        Config.setBlocked("nav_show_search", false);
        Config.setLandingPage("profile");
        Presets.saveUserPreset("Work");
        String exported = Presets.export();

        FakePrefs.install(); // a fresh phone
        Presets.Import data = Presets.parseImport(exported);
        Presets.Outcome outcome = Presets.applyImport(data);
        assertTrue(outcome.refusedByLock.isEmpty());
        assertFalse(Config.isFeedBlocked());
        assertTrue(Config.isStoriesBlocked());
        assertFalse(Config.isNavTabShown("nav_show_search"));
        assertEquals("profile", Config.getStoredLandingPage());
        assertEquals(1, Presets.userPresets().size());
        assertTrue(Config.isRestartPending());
    }

    @Test
    public void importRejectsAnythingElse() {
        for (String text : new String[]{"", "hello", "[]", "{\"format\":\"other\"}",
                "{\"format\":\"feurstagram-settings\",\"schema\":99,\"values\":{}}",
                "{\"format\":\"feurstagram-settings\",\"schema\":1}"}) {
            try {
                Presets.parseImport(text);
                fail("accepted: " + text);
            } catch (Presets.ImportException expected) {
                assertNotNull(expected.getMessage());
            }
        }
    }

    @Test
    public void importKeepsOnlyKnownKeysOfTheRightType() throws Exception {
        Presets.Import data = Presets.parseImport("{\"format\":\"feurstagram-settings\",\"schema\":1,"
                + "\"values\":{\"block_feed\":false,\"hardcore_mode\":false,\"block_reels\":\"yes\","
                + "\"landing_page\":\"nowhere\",\"auto_update\":false}}");
        assertEquals(2, data.values.size());
        assertTrue(data.values.containsKey("block_feed"));
        assertTrue(data.values.containsKey("auto_update"));
    }

    @Test
    public void thePermanentLockStillAppliesToPresets() {
        Config.setBlocked("block_feed", true);
        Config.enableHardcoreMode();
        Config.captureBaseline();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("block_feed", false);
        values.put("block_stories", true);
        Presets.Outcome outcome = Presets.apply(values);
        assertEquals(1, outcome.refusedByLock.size());
        assertTrue(Config.isFeedBlocked());
        assertTrue(Config.isStoriesBlocked());
    }

    @Test
    public void diffListsOnlyRealChanges() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("block_feed", true); // default already
        values.put("block_stories", true);
        values.put("landing_page", "direct");
        List<String> changes = Presets.diff(values);
        assertEquals(2, changes.size());
        assertEquals("Stories: Shown → Hidden", changes.get(0));
        assertEquals("Landing page: Home → Messages", changes.get(1));
    }

    @Test
    public void userPresetsAreNamedReplacedAndCapped() {
        assertFalse(Presets.saveUserPreset("   "));
        assertTrue(Presets.saveUserPreset("Work"));
        Config.setBlocked("block_stories", true);
        assertTrue(Presets.saveUserPreset("work"));
        assertEquals(1, Presets.userPresets().size());
        assertEquals(true, Presets.userPresets().get(0).values.get("block_stories"));
        for (int i = 1; i < Presets.MAX_USER_PRESETS; i++) assertTrue(Presets.saveUserPreset("p" + i));
        assertFalse(Presets.saveUserPreset("one too many"));
        Presets.deleteUserPreset("work");
        assertEquals(Presets.MAX_USER_PRESETS - 1, Presets.userPresets().size());
    }

    @Test
    public void readyMadePresetsOnlyUseKnownSettings() {
        for (Presets.Preset preset : Presets.builtIns()) {
            assertEquals(preset.name, preset.values.size(), Presets.sanitize(preset.values).size());
        }
    }

    @Test
    public void applyingAPresetSetsTheMatchingDefaultMode() {
        Config.applyDefaultMode("mode1");
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("block_stories", true); // outside every mode's keys
        Presets.apply(values);
        assertEquals("mode1", Config.getDefaultMode());
        values.put("nav_show_home", true); // leaves mode1
        Presets.apply(values);
        assertEquals("custom", Config.getDefaultMode());
    }

    @Test
    public void aSharedPresetIsAddedWithoutBeingApplied() throws Exception {
        Config.setBlocked("block_stories", true);
        Presets.saveUserPreset("Evening");
        String shared = Presets.exportPreset(Presets.userPresets().get(0));

        FakePrefs.install(); // another phone
        Presets.Import data = Presets.parseImport(shared);
        assertTrue(data.values.isEmpty());
        Presets.applyImport(data);
        assertFalse(Config.isStoriesBlocked());
        assertEquals("Evening", Presets.userPresets().get(0).name);
        assertEquals(true, Presets.userPresets().get(0).values.get("block_stories"));
    }
}
