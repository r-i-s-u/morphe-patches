package app.morphe.extension.shared.settings.preference;

import android.content.Context;

import java.io.File;

public final class MicroGPushStatus {
    private static final String PREF = "microg_push_status";
    private static final String KEY_CONNECTED = "connected";
    private static final String KEY_START = "start_timestamp";
    private static final String KEY_HEARTBEAT = "last_heartbeat";

    private MicroGPushStatus() {}

    public static void markConnected(Context context) {
        try {
            long startTimestamp = 0L;
            try {
                Class<?> mcs = Class.forName("org.microg.gms.gcm.McsService");
                java.lang.reflect.Field f = mcs.getDeclaredField("startTimestamp");
                f.setAccessible(true);
                startTimestamp = f.getLong(null);
            } catch (Throwable ignored) { }
            android.content.SharedPreferences sp = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            android.content.SharedPreferences.Editor ed = sp.edit()
                    .putBoolean(KEY_CONNECTED, true)
                    .putLong(KEY_HEARTBEAT, System.currentTimeMillis());
            if (startTimestamp > 0L) ed.putLong(KEY_START, startTimestamp);
            ed.commit();
        } catch (Throwable ignored) { }
    }

    public static void markHeartbeat(Context context) {
        try {
            android.content.SharedPreferences sp = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            sp.edit()
                    .putBoolean(KEY_CONNECTED, true)
                    .putLong(KEY_HEARTBEAT, System.currentTimeMillis())
                    .commit();
        } catch (Throwable ignored) { }
    }

    public static void markDisconnected(Context context) {
        try {
            android.content.SharedPreferences sp = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            sp.edit().putBoolean(KEY_CONNECTED, false).commit();
        } catch (Throwable ignored) { }
    }

    public static boolean isConnected(Context context) {
        try {
            android.content.SharedPreferences sp = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (!sp.getBoolean(KEY_CONNECTED, false)) return false;
            long hb = sp.getLong(KEY_HEARTBEAT, 0L);
            // If we haven't seen a heartbeat marker for a long time, don't lie forever.
            if (hb > 0L && System.currentTimeMillis() - hb > 5 * 60 * 1000L) return false;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static long getStartTimestamp(Context context) {
        try {
            android.content.SharedPreferences sp = context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            return sp.getLong(KEY_START, 0L);
        } catch (Throwable ignored) {
            return 0L;
        }
    }
}
