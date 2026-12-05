package app.morphe.extension.shared;

import android.content.Context;
import android.preference.PreferenceManager;

/** Reads the two summary flags directly when the embedded settings provider returns a null cursor. */
public final class EmbeddedMicroGSettingsBridge {
    private static final String GCM_ENABLED = "gcm_enable_mcs_service";
    private static final String CHECKIN_ENABLED = "checkin_enable_service";

    private EmbeddedMicroGSettingsBridge() {
    }

    public static boolean getBooleanPreference(Context context, String key, boolean defaultValue) {
        if (context == null) return defaultValue;
        try {
            return PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean(key, defaultValue);
        } catch (Exception ignored) {
            return defaultValue;
        }
    }

    public static boolean isGcmEnabled(Context context) {
        return getBooleanPreference(context, GCM_ENABLED, false);
    }

    public static boolean isCheckinEnabled(Context context) {
        return getBooleanPreference(context, CHECKIN_ENABLED, false);
    }
}
