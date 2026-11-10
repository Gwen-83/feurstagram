package com.feurstagram.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.List;

import org.junit.Test;

public class SettingsQuizTest {
    @Test
    public void quickQuizPrefersMinimalWhenUsersChooseTheStrictestAnswers() throws Exception {
        Class<?> settingsClass = Settings.class;
        Method buildQuestions = settingsClass.getDeclaredMethod("buildQuizQuestions", int.class);
        buildQuestions.setAccessible(true);

        Object[] questions = (Object[]) buildQuestions.invoke(null, 5);
        Method deriveProfile = settingsClass.getDeclaredMethod("deriveQuizProfile",
                questions.getClass(), int[].class);
        deriveProfile.setAccessible(true);

        int[] picks = new int[] {0, 0, 0, 0, 0};
        assertEquals("minimal", deriveProfile.invoke(null, questions, picks));
    }

    @Test
    public void profileChangesListsTheExpectedSettingsForMinimalMode() throws Exception {
        Method profileChanges = Settings.class.getDeclaredMethod("profileChanges", String.class);
        profileChanges.setAccessible(true);

        @SuppressWarnings("unchecked")
        List<String> changes = (List<String>) profileChanges.invoke(null, "minimal");
        assertNotNull(changes);
        assertTrue(changes.size() >= 4);
    }

    @Test
    public void pendingChangesDoNotPersistUntilApplied() {
        Config.clearPendingChanges();
        Config.setPendingBlocked("show_stories_in_messages", false);

        assertFalse(Config.getBlocked("show_stories_in_messages", true));

        Config.clearPendingChanges();
        assertTrue(Config.getBlocked("show_stories_in_messages", true));
    }
}
