package dev.phantom.app.util;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class LocalStorageManager {
    public static final String PREF_IS_SETTING_UP = "is_setting_up";
    public static final String PREF_HAS_SETUP = "has_setup";
    public static final String PREF_AUTO_FREEZE_LIST_WORK_PROFILE = "auto_freeze_list_work_profile";
    public static final String PREF_DECOY_VISIBLE_LIST = "decoy_visible_list_work_profile";
    public static final String PREF_CROSS_PROFILE_FILE_CHOOSER = "cross_profile_file_chooser";
    public static final String PREF_AUTO_FREEZE_SERVICE = "auto_freeze_service";
    public static final String PREF_ALLOW_EXTERNAL_SHORTCUTS = "allow_external_shortcuts";
    public static final String PREF_PENDING_FREEZE_QUEUE = "pending_freeze_queue";
    public static final String PREF_DONT_FREEZE_FOREGROUND = "dont_freeze_foreground";
    public static final String PREF_AUTO_FREEZE_DELAY = "auto_freeze_delay";
    public static final String PREF_BLOCK_CONTACTS_SEARCHING = "block_contacts_searching";
    public static final String PREF_PAYMENT_STUB = "payment_stub";
    public static final String PREF_AUTO_LOCK_TIMEOUT = "auto_lock_timeout_seconds";
    public static final String PREF_SYNCED_PROFILE_USER = "synced_profile_user";
    public static final String PREF_SYNCED_PROFILE_REVISION = "synced_profile_revision";
    // A policy toggle was saved while the work profile was paused; the full
    // posture must be pushed once the profile can run again.
    public static final String PREF_POLICY_SYNC_PENDING = "policy_sync_pending";
    // Specific to the work-profile screen-capture switch, so its Quick
    // Settings tile does not report a pending change caused by an unrelated
    // policy preference.
    public static final String PREF_CAPTURE_SYNC_PENDING = "capture_sync_pending";
    // Value the work profile had before the first queued capture change, so
    // toggling back to it clears the pending marker.
    public static final String PREF_CAPTURE_PENDING_BASE = "capture_pending_base";
    // Personal-profile capture guard (accessibility overlay). Defaults to on
    // once the accessibility service is enabled.
    public static final String PREF_PERSONAL_CAPTURE_GUARD = "personal_capture_guard";
    // Bump when the policy-sync mechanism or semantics change so every install
    // re-pushes the full posture to the work profile once.
    public static final int SYNC_REVISION = 4;
    public static final int DEFAULT_AUTO_LOCK_TIMEOUT_SECONDS = 30;

    private static final String LIST_DIVIDER = ",";

    private static LocalStorageManager sInstance = null;
    private SharedPreferences mPrefs = null;

    private LocalStorageManager(Context context) {
        mPrefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE);
    }

    // Should be called in Application class
    public static void initialize(Context context) {
        sInstance = new LocalStorageManager(context);
    }

    public static LocalStorageManager getInstance() {
        if (sInstance == null) {
            throw new IllegalStateException("LocalStorageManager must be initialized at start-up");
        }
        return sInstance;
    }

    // === Wrapper methods from SharedPreferences ===
    public void remove(String pref) {
        mPrefs.edit().remove(pref).apply();
    }

    public boolean getBoolean(String pref) {
        return mPrefs.getBoolean(pref, false);
    }

    public boolean getBoolean(String pref, boolean defaultValue) {
        return mPrefs.getBoolean(pref, defaultValue);
    }

    public void setBoolean(String pref, boolean value) {
        mPrefs.edit().putBoolean(pref, value).apply();
    }

    // Queues a capture-change while the work profile is paused. The first change
    // records the previous value as the base; returning to that value cancels
    // the pending marker instead of leaving a false "pending" state.
    public void updateCapturePending(boolean previous, boolean target) {
        if (!getBoolean(PREF_CAPTURE_SYNC_PENDING, false)) {
            setBoolean(PREF_CAPTURE_PENDING_BASE, previous);
            setBoolean(PREF_CAPTURE_SYNC_PENDING, true);
            return;
        }
        if (!contains(PREF_CAPTURE_PENDING_BASE)) {
            // Upgrade path from the old coarse pending marker: adopt the value
            // before this toggle as the baseline.
            setBoolean(PREF_CAPTURE_PENDING_BASE, previous);
        }
        boolean base = getBoolean(PREF_CAPTURE_PENDING_BASE, previous);
        if (target == base) {
            clearCapturePending();
        }
    }

    public boolean contains(String pref) {
        return mPrefs.contains(pref);
    }

    public void clearCapturePending() {
        setBoolean(PREF_CAPTURE_SYNC_PENDING, false);
        remove(PREF_CAPTURE_PENDING_BASE);
    }

    public void registerOnSharedPreferenceChangeListener(
            SharedPreferences.OnSharedPreferenceChangeListener listener) {
        mPrefs.registerOnSharedPreferenceChangeListener(listener);
    }

    public void unregisterOnSharedPreferenceChangeListener(
            SharedPreferences.OnSharedPreferenceChangeListener listener) {
        mPrefs.unregisterOnSharedPreferenceChangeListener(listener);
    }

    public int getInt(String pref) {
        return mPrefs.getInt(pref, Integer.MIN_VALUE);
    }

    public int getInt(String pref, int defaultValue) {
        return mPrefs.getInt(pref, defaultValue);
    }

    public void setInt(String pref, int value) {
        mPrefs.edit().putInt(pref, value).apply();
    }

    public String getString(String pref) {
        return mPrefs.getString(pref, null);
    }

    public void setString(String pref, String value) {
        mPrefs.edit().putString(pref, value).apply();
    }

    public String[] getStringList(String pref) {
        return mPrefs.getString(pref, "").split(LIST_DIVIDER);
    }

    public void setStringList(String pref, String[] list) {
        mPrefs.edit().putString(pref, Utility.stringJoin(LIST_DIVIDER, list)).apply();
    }

    public boolean stringListContains(String pref, String item) {
        return Arrays.asList(getStringList(pref)).indexOf(item) >= 0;
    }

    public void appendStringList(String pref, String newItem) {
        String str = mPrefs.getString(pref, null);
        if (str == null) {
            str = newItem;
        } else {
            str += LIST_DIVIDER + newItem;
        }
        mPrefs.edit().putString(pref, str).apply();
    }

    public void removeFromStringList(String pref, String item) {
        List<String> list = new ArrayList<>(Arrays.asList(getStringList(pref)));
        list.removeIf(item::equals);
        setStringList(pref, list.toArray(new String[]{}));
    }
}
