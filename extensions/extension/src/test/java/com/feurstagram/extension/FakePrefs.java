package com.feurstagram.extension;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** An in-memory SharedPreferences, so Config can be tested off a device. */
final class FakePrefs implements SharedPreferences {

    final Map<String, Object> values = new HashMap<>();

    /** Install a fresh store for Config and reset every cache that reads it. */
    static FakePrefs install() {
        FakePrefs prefs = new FakePrefs();
        Config.sPrefsOverride = prefs;
        Config.clearPendingChanges();
        Config.resetRestartFlag();
        Focus.invalidate();
        return prefs;
    }

    static void uninstall() {
        Config.sPrefsOverride = null;
        Config.clearPendingChanges();
        Config.resetRestartFlag();
        Focus.sClock = Focus.SYSTEM_CLOCK;
        Focus.invalidate();
    }

    @Override public Map<String, ?> getAll() { return new HashMap<>(values); }
    @Override public String getString(String key, String def) { Object v = values.get(key); return v instanceof String ? (String) v : def; }
    @SuppressWarnings("unchecked")
    @Override public Set<String> getStringSet(String key, Set<String> def) { Object v = values.get(key); return v instanceof Set ? (Set<String>) v : def; }
    @Override public int getInt(String key, int def) { Object v = values.get(key); return v instanceof Integer ? (Integer) v : def; }
    @Override public long getLong(String key, long def) { Object v = values.get(key); return v instanceof Long ? (Long) v : def; }
    @Override public float getFloat(String key, float def) { Object v = values.get(key); return v instanceof Float ? (Float) v : def; }
    @Override public boolean getBoolean(String key, boolean def) { Object v = values.get(key); return v instanceof Boolean ? (Boolean) v : def; }
    @Override public boolean contains(String key) { return values.containsKey(key); }
    @Override public Editor edit() { return new FakeEditor(); }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

    private final class FakeEditor implements Editor {
        private final Map<String, Object> pending = new HashMap<>();
        private final Set<String> removed = new HashSet<>();
        private boolean clear;

        @Override public Editor putString(String k, String v) { pending.put(k, v); return this; }
        @Override public Editor putStringSet(String k, Set<String> v) { pending.put(k, v); return this; }
        @Override public Editor putInt(String k, int v) { pending.put(k, v); return this; }
        @Override public Editor putLong(String k, long v) { pending.put(k, v); return this; }
        @Override public Editor putFloat(String k, float v) { pending.put(k, v); return this; }
        @Override public Editor putBoolean(String k, boolean v) { pending.put(k, v); return this; }
        @Override public Editor remove(String k) { removed.add(k); return this; }
        @Override public Editor clear() { clear = true; return this; }
        @Override public boolean commit() { apply(); return true; }
        @Override public void apply() {
            if (clear) values.clear();
            for (String k : removed) values.remove(k);
            values.putAll(pending);
        }
    }
}
