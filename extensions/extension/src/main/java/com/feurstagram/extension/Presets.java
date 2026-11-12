package com.feurstagram.extension;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Whole sets of settings: ready-made presets, the user's own saved ones, and
 * the export/import format, which are all the same thing: a map of setting
 * keys ({@link Registry}) to values. A preset may hold only some keys (Privacy
 * first only touches the privacy toggles); an export holds all of them.
 *
 * Applying goes through {@link Config#setBlocked}, so the permanent lock keeps
 * every frozen surface hidden whatever the preset says; what it refused is
 * reported back. Every apply is previewed first ({@link #diff}) so the user
 * sees exactly what will change.
 */
final class Presets {

    private Presets() {}

    static final String FORMAT = "feurstagram-settings";
    static final int SCHEMA = 1;
    static final int MAX_USER_PRESETS = 8;
    private static final String KEY_USER_PRESETS = "user_presets";

    /** A named set of settings. */
    static final class Preset {
        final String name;
        final String summary;
        final Map<String, Object> values;

        Preset(String name, String summary, Map<String, Object> values) {
            this.name = name;
            this.summary = summary;
            this.values = values;
        }
    }

    // --- Snapshots ------------------------------------------------------------

    /**
     * Every setting as configured (drafts included, focus overrides not: focus
     * is temporary, a snapshot is what the user chose).
     */
    static Map<String, Object> snapshot() {
        Map<String, Object> values = new LinkedHashMap<>();
        for (Registry.Toggle toggle : Registry.TOGGLES) {
            values.put(toggle.key, Config.getConfigured(toggle.key));
        }
        values.put(Registry.LANDING_PAGE, Config.getStoredLandingPage());
        return values;
    }

    /** One line per setting that applying {@code values} would change. */
    static List<String> diff(Map<String, Object> values) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (Registry.LANDING_PAGE.equals(key)) {
                String current = Config.getStoredLandingPage();
                if (value instanceof String && !value.equals(current)) {
                    out.add("Landing page: " + landingLabel(current) + " → " + landingLabel((String) value));
                }
                continue;
            }
            if (Registry.find(key) == null || !(value instanceof Boolean)) continue;
            boolean current = Config.getConfigured(key);
            boolean target = (Boolean) value;
            if (current != target) {
                out.add(Registry.label(key) + ": " + Registry.describe(key, current)
                        + " → " + Registry.describe(key, target));
            }
        }
        return out;
    }

    /** Result of {@link #apply}. */
    static final class Outcome {
        int written;
        final List<String> refusedByLock = new ArrayList<>();
    }

    /**
     * Write {@code values}. Unknown keys and wrong types are skipped; a value the
     * permanent lock refuses is listed in the outcome.
     */
    static Outcome apply(Map<String, Object> values) {
        Outcome outcome = new Outcome();
        Config.beginBulkWrite();
        try {
            for (Map.Entry<String, Object> entry : values.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (Registry.find(key) == null || !(value instanceof Boolean)) continue;
                boolean target = (Boolean) value;
                boolean changes = Config.getConfigured(key) != target;
                // An unset value is written even when it matches: a finer toggle
                // would otherwise keep following its parent instead of the preset.
                if (!changes && Config.isStored(key)) continue;
                if (Config.setBlocked(key, target)) {
                    if (changes) outcome.written++;
                } else {
                    outcome.refusedByLock.add(Registry.label(key));
                }
            }
            // The landing page last: whether it is available depends on the icons.
            Object landing = values.get(Registry.LANDING_PAGE);
            if (landing instanceof String && !landing.equals(Config.getStoredLandingPage())) {
                if (Config.isLandingAvailable((String) landing)) {
                    Config.setLandingPage((String) landing);
                    outcome.written++;
                }
            }
        } finally {
            Config.endBulkWrite();
        }
        if (outcome.written > 0) Config.setNeedsRestart();
        return outcome;
    }

    private static String landingLabel(String value) {
        if ("search".equals(value)) return "Search";
        if ("direct".equals(value)) return "Messages";
        if ("profile".equals(value)) return "Profile";
        return "Home";
    }

    // --- Ready-made presets ---------------------------------------------------

    static List<Preset> builtIns() {
        List<Preset> out = new ArrayList<>();

        Map<String, Object> dm = new LinkedHashMap<>();
        dm.put("block_feed", true);
        dm.put("block_explore", true);
        dm.put("block_reels", true);
        dm.put("block_friends_lane", true);
        dm.put("block_stories", false);
        dm.put("block_suggested", true);
        dm.put("block_suggested_feed", true);
        dm.put("block_suggested_stories", true);
        dm.put("block_ads", true);
        dm.put("block_ads_feed", true);
        dm.put("show_stories_in_messages", true);
        dm.put("nav_show_home", false);
        dm.put("nav_show_search", false);
        dm.put("nav_show_reels", false);
        dm.put("nav_show_create", false);
        dm.put("nav_show_direct", true);
        dm.put("nav_show_profile", true);
        dm.put(Registry.LANDING_PAGE, "direct");
        out.add(new Preset("Messages and Stories only",
                "For work or study: opens on Messages with your friends' stories on top; nothing else to scroll.",
                dm));

        Map<String, Object> healthy = new LinkedHashMap<>();
        healthy.put("block_feed", true);
        healthy.put("block_explore", true);
        healthy.put("block_reels", true);
        healthy.put("block_friends_lane", true);
        healthy.put("block_stories", false);
        healthy.put("block_suggested", true);
        healthy.put("block_suggested_feed", true);
        healthy.put("block_suggested_stories", true);
        healthy.put("block_ads", true);
        healthy.put("block_ads_feed", true);
        healthy.put("nav_show_home", true);
        healthy.put("nav_show_search", true);
        healthy.put("nav_show_reels", false);
        healthy.put("nav_show_direct", true);
        healthy.put("nav_show_profile", true);
        healthy.put(Registry.LANDING_PAGE, "home");
        out.add(new Preset("Healthy social",
                "For family and friends: no algorithmic feed, Reels or Explore; stories, messages and search stay.",
                healthy));

        Map<String, Object> clean = new LinkedHashMap<>();
        clean.put("block_feed", false);
        clean.put("limit_following_feed", true);
        clean.put("block_explore", true);
        clean.put("block_reels", true);
        clean.put("block_suggested", true);
        clean.put("block_suggested_feed", true);
        clean.put("block_suggested_stories", true);
        clean.put("block_ads", true);
        clean.put("block_ads_feed", true);
        clean.put("nav_show_home", true);
        clean.put("nav_show_reels", false);
        clean.put(Registry.LANDING_PAGE, "home");
        out.add(new Preset("Clean feed only",
                "For a quiet evening: the feed of the people you follow, without ads, suggestions, Reels or Explore.",
                clean));

        Map<String, Object> privacy = new LinkedHashMap<>();
        privacy.put("privacy_mode", true);
        privacy.put("strict_privacy_mode", true);
        privacy.put("block_ads", true);
        privacy.put("block_ads_feed", true);
        privacy.put("block_promotions", true);
        privacy.put("hide_toasts", true);
        out.add(new Preset("Privacy first",
                "Cuts analytics, tracking and ads; leaves what you see otherwise untouched.", privacy));

        // The strictest set short of the permanent lock, and undone like any
        // preset: apply another one.
        Map<String, Object> strict = new LinkedHashMap<>();
        for (String key : new String[]{"block_feed", "block_explore", "block_reels", "block_friends_lane",
                "block_stories", "block_instants", "block_notes", "block_suggested", "block_suggested_feed",
                "block_suggested_stories", "block_ads", "block_ads_feed", "block_promotions",
                "block_notifications"}) {
            strict.put(key, true);
        }
        strict.put("show_stories_in_messages", false);
        strict.put("nav_show_home", false);
        strict.put("nav_show_search", false);
        strict.put("nav_show_reels", false);
        strict.put("nav_show_create", false);
        strict.put("nav_show_direct", true);
        strict.put("nav_show_profile", true);
        strict.put(Registry.LANDING_PAGE, "direct");
        out.add(new Preset("Anti-obsession",
                "Messages and your profile, nothing else: no stories, notes or notifications button. "
                        + "Undo it any time with another preset.", strict));
        return out;
    }

    // --- The user's own presets -----------------------------------------------

    static List<Preset> userPresets() {
        List<Preset> out = new ArrayList<>();
        SharedPreferences prefs = Config.prefs();
        String raw = prefs == null ? null : prefs.getString(KEY_USER_PRESETS, null);
        if (raw == null || raw.isEmpty()) return out;
        try {
            Object parsed = Json.parse(raw);
            if (!(parsed instanceof List)) return out;
            for (Object item : (List<?>) parsed) {
                if (!(item instanceof Map)) continue;
                Map<?, ?> map = (Map<?, ?>) item;
                Object name = map.get("name");
                Object values = map.get("values");
                if (!(name instanceof String) || !(values instanceof Map)) continue;
                out.add(new Preset((String) name, null, sanitize((Map<?, ?>) values)));
            }
        } catch (Json.ParseException ignored) {
            // a damaged list reads as empty rather than breaking the page
        }
        return out;
    }

    private static void writeUserPresets(List<Preset> presets) {
        List<Object> list = new ArrayList<>();
        for (Preset preset : presets) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", preset.name);
            item.put("values", preset.values);
            list.add(item);
        }
        SharedPreferences prefs = Config.prefs();
        if (prefs != null) prefs.edit().putString(KEY_USER_PRESETS, Json.write(list)).apply();
    }

    /**
     * Save the current settings under {@code name}, replacing a preset of the
     * same name. Refused (false) for an empty name or a full list.
     */
    static boolean saveUserPreset(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) return false;
        if (clean.length() > 40) clean = clean.substring(0, 40);
        List<Preset> presets = userPresets();
        for (int i = 0; i < presets.size(); i++) {
            if (presets.get(i).name.equalsIgnoreCase(clean)) {
                presets.set(i, new Preset(clean, null, snapshot()));
                writeUserPresets(presets);
                return true;
            }
        }
        if (presets.size() >= MAX_USER_PRESETS) return false;
        presets.add(new Preset(clean, null, snapshot()));
        writeUserPresets(presets);
        return true;
    }

    static void deleteUserPreset(String name) {
        List<Preset> presets = userPresets();
        for (int i = presets.size() - 1; i >= 0; i--) {
            if (presets.get(i).name.equals(name)) presets.remove(i);
        }
        writeUserPresets(presets);
    }

    // --- Export and import ----------------------------------------------------

    /** The current settings as a JSON document. */
    static String export() {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("format", FORMAT);
        doc.put("schema", (long) SCHEMA);
        doc.put("feurstagram", UpdateChecker.CURRENT_CUSTOM_VERSION_NAME);
        doc.put("values", snapshot());
        Map<String, Object> focus = new LinkedHashMap<>();
        focus.put("profile", new ArrayList<Object>(Focus.profile()));
        List<Object> windows = new ArrayList<>();
        for (Focus.Window window : Focus.windows()) windows.add(window.encode());
        focus.put("windows", windows);
        doc.put("focus", focus);
        doc.put("presets", userPresetsAsJson());
        return Json.write(doc);
    }

    /**
     * One saved preset as an export holding no settings: importing it adds the
     * preset to My presets without applying it.
     */
    static String exportPreset(Preset preset) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("format", FORMAT);
        doc.put("schema", (long) SCHEMA);
        doc.put("feurstagram", UpdateChecker.CURRENT_CUSTOM_VERSION_NAME);
        doc.put("values", new LinkedHashMap<String, Object>());
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", preset.name);
        item.put("values", preset.values);
        List<Object> presets = new ArrayList<>();
        presets.add(item);
        doc.put("presets", presets);
        return Json.write(doc);
    }

    private static List<Object> userPresetsAsJson() {
        List<Object> list = new ArrayList<>();
        for (Preset preset : userPresets()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", preset.name);
            item.put("values", preset.values);
            list.add(item);
        }
        return list;
    }

    /** A parsed export, ready to be previewed then applied. */
    static final class Import {
        final Map<String, Object> values;
        final List<String> focusProfile;
        final List<String> focusWindows;
        final List<Preset> presets;

        Import(Map<String, Object> values, List<String> focusProfile, List<String> focusWindows,
               List<Preset> presets) {
            this.values = values;
            this.focusProfile = focusProfile;
            this.focusWindows = focusWindows;
            this.presets = presets;
        }
    }

    /** Thrown with a message the settings page can show as is. */
    static final class ImportException extends Exception {
        ImportException(String message) {
            super(message);
        }
    }

    static Import parseImport(String text) throws ImportException {
        Object parsed;
        try {
            parsed = Json.parse(text == null ? "" : text.trim());
        } catch (Json.ParseException e) {
            throw new ImportException("This text isn't a Feurstagram export. On the other phone, use "
                    + "Backup › Copy settings, then paste all of it here.");
        }
        if (!(parsed instanceof Map) || !FORMAT.equals(((Map<?, ?>) parsed).get("format"))) {
            throw new ImportException("This is valid text, but not a Feurstagram export. Copy it again "
                    + "from Backup › Copy settings.");
        }
        Map<?, ?> doc = (Map<?, ?>) parsed;
        Object schema = doc.get("schema");
        if (!(schema instanceof Long) || (Long) schema > SCHEMA) {
            throw new ImportException("This export comes from a newer Feurstagram. Update this one "
                    + "(Updates › Check for updates), then import again.");
        }
        Object values = doc.get("values");
        if (!(values instanceof Map)) {
            throw new ImportException("The export is cut short: its settings are missing. Copy all of it again.");
        }

        List<String> profile = new ArrayList<>();
        List<String> windows = new ArrayList<>();
        Object focus = doc.get("focus");
        if (focus instanceof Map) {
            Object rawProfile = ((Map<?, ?>) focus).get("profile");
            if (rawProfile instanceof List) {
                for (Object key : (List<?>) rawProfile) if (key instanceof String) profile.add((String) key);
            }
            Object rawWindows = ((Map<?, ?>) focus).get("windows");
            if (rawWindows instanceof List) {
                for (Object window : (List<?>) rawWindows) {
                    if (window instanceof String && Focus.Window.decode((String) window) != null) {
                        windows.add((String) window);
                    }
                }
            }
        }
        List<Preset> presets = new ArrayList<>();
        Object rawPresets = doc.get("presets");
        if (rawPresets instanceof List) {
            for (Object item : (List<?>) rawPresets) {
                if (!(item instanceof Map)) continue;
                Object name = ((Map<?, ?>) item).get("name");
                Object presetValues = ((Map<?, ?>) item).get("values");
                if (name instanceof String && presetValues instanceof Map) {
                    presets.add(new Preset((String) name, null, sanitize((Map<?, ?>) presetValues)));
                }
            }
        }
        return new Import(sanitize((Map<?, ?>) values), profile, windows, presets);
    }

    /** Known keys with the right type only: an export never writes anything else. */
    static Map<String, Object> sanitize(Map<?, ?> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            if (!(entry.getKey() instanceof String)) continue;
            String key = (String) entry.getKey();
            Object value = entry.getValue();
            if (Registry.find(key) != null && value instanceof Boolean) {
                out.put(key, value);
            } else if (Registry.LANDING_PAGE.equals(key) && value instanceof String
                    && Config.navKeyForLanding((String) value) != null) {
                out.put(key, value);
            }
        }
        return out;
    }

    /**
     * Apply an import: settings, then the focus profile and windows (skipped
     * while focus is on, since those cannot change then), then the saved
     * presets, merged by name.
     *
     * @return the settings outcome, with skipped focus parts listed as refused
     */
    static Outcome applyImport(Import data) {
        Outcome outcome = apply(data.values);
        if (!data.focusProfile.isEmpty() || !data.focusWindows.isEmpty()) {
            if (Focus.isActive()) {
                outcome.refusedByLock.add("Focus profile and schedule (focus is on)");
            } else {
                if (!data.focusProfile.isEmpty()) {
                    Focus.setProfile(new java.util.LinkedHashSet<>(data.focusProfile));
                }
                if (!data.focusWindows.isEmpty()) Focus.replaceWindows(data.focusWindows);
            }
        }
        if (!data.presets.isEmpty()) {
            List<Preset> merged = userPresets();
            for (Preset incoming : data.presets) {
                boolean replaced = false;
                for (int i = 0; i < merged.size(); i++) {
                    if (merged.get(i).name.equalsIgnoreCase(incoming.name)) {
                        merged.set(i, incoming);
                        replaced = true;
                    }
                }
                if (!replaced && merged.size() < MAX_USER_PRESETS) merged.add(incoming);
            }
            writeUserPresets(merged);
        }
        return outcome;
    }
}
