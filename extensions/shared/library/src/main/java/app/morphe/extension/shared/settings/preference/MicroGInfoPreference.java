package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.preference.Preference;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.util.Log;

/** Information rows that render live values from embedded MicroG's settings provider. */
public class MicroGInfoPreference extends Preference {
    private static final String TAG = "MicroGInfoPreference";
    private static final long REFRESH_INTERVAL_MS = 2_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            updateSummary();
            handler.postDelayed(this, REFRESH_INTERVAL_MS);
        }
    };
    private boolean refreshing;

    public MicroGInfoPreference(Context context) { super(context); init(); }
    public MicroGInfoPreference(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public MicroGInfoPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }
    public MicroGInfoPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(); }

    private void init() { setPersistent(false); setSelectable(false); }

    @Override protected void onAttachedToActivity() {
        super.onAttachedToActivity();
        if (refreshing) return;
        refreshing = true;
        updateSummary();
        handler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS);
    }

    @Override protected void onPrepareForRemoval() {
        refreshing = false;
        handler.removeCallbacks(refreshRunnable);
        super.onPrepareForRemoval();
    }

    private void updateSummary() {
        String key = getKey();
        if (key == null) return;
        Context context = getContext();
        try {
            if ("pref_device_serial".equals(key)) {
                setSummaryIfChanged(deviceSerial(context));
            } else if ("pref_device_registration_android_id".equals(key)) {
                long androidId = MicroGSettingsBridge.getLongValue(context, "check-in", "androidId", 0L);
                setSummaryIfChanged(androidId == 0L
                        ? resource(context, "checkin_not_registered", "Not registered")
                        : Long.toString(androidId, 16));
            } else if ("pref_device_registration_status".equals(key)) {
                long lastCheckin = MicroGSettingsBridge.getLongValue(context, "check-in", "lastCheckin", 0L);
                if (lastCheckin > 0L) {
                    CharSequence relative = DateUtils.getRelativeTimeSpanString(
                            lastCheckin, System.currentTimeMillis(), 0L);
                    String status = resource(context, "checkin_last_registration",
                            "Last registration • " + relative, relative);
                    status = status.replace(": ", " • ");
                    setSummaryIfChanged(status);
                } else {
                    setSummaryIfChanged(resource(context, "checkin_not_registered", "Not registered"));
                }
            } else if ("pref_push_status".equals(key)) {
                setSummaryIfChanged(pushStatus(context));
            } else if ("pref_device_profile_active".equals(key)) {
                setSummaryIfChanged(activeProfile(context));
            }
        } catch (Exception ex) {
            Log.w(TAG, "Could not update embedded MicroG info preference " + key, ex);
        }
    }

    private void setSummaryIfChanged(CharSequence summary) {
        CharSequence current = getSummary();
        if (current == null || !current.toString().contentEquals(summary)) {
            setSummary(summary);
        }
    }

    private static String deviceSerial(Context context) {
        String serial = MicroGSettingsBridge.getStringValue(context, "profile", "device_profile_serial", "");
        if (serial != null && !serial.isEmpty()) return serial;

        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object instance = profileManager.getField("INSTANCE").get(null);
            String profile = (String) profileManager.getMethod("getProfile", Context.class).invoke(instance, context);
            Object value = profileManager.getMethod("getSerial", Context.class, String.class, boolean.class)
                    .invoke(instance, context, profile, false);
            if (value != null && !value.toString().isEmpty()) return value.toString();
        } catch (Exception ignored) { }

        return resource(context, "checkin_not_registered", "Not registered");
    }

    private static String activeProfile(Context context) {
        String selected = MicroGSettingsBridge.getString(context, "pref_device_profile", "auto");
        String detected = "";
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object instance = profileManager.getField("INSTANCE").get(null);
            String profile = (String) profileManager.getMethod("getProfile", Context.class).invoke(instance, context);
            if (profile != null && !profile.isEmpty()) {
                detected = profile;
                try {
                    java.lang.reflect.Method getXml = profileManager.getMethod("getProfileXml", Context.class, String.class);
                    Object parser = getXml.invoke(instance, context, profile);
                    if (parser instanceof android.content.res.XmlResourceParser) {
                        android.content.res.XmlResourceParser xml = (android.content.res.XmlResourceParser) parser;
                        try {
                            int event = xml.getEventType();
                            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                                if (event == org.xmlpull.v1.XmlPullParser.START_TAG && "profile".equals(xml.getName())) {
                                    String n = xml.getAttributeValue(null, "name");
                                    if (n != null && !n.isEmpty()) { detected = n; break; }
                                }
                                event = xml.next();
                            }
                        } finally {
                            xml.close();
                        }
                    }
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        if (selected == null || selected.isEmpty()) selected = "auto";
        if ("auto".equals(selected)) {
            return detected.isEmpty() ? "Auto" : "Auto • " + detected;
        }
        return selected;
    }

    private static String pushStatus(Context context) {
        // Embedded GmsCore keeps GCM enabled by default.
        boolean enabled = MicroGSettingsBridge.getBoolean(context, "gcm_enable_mcs_service", true);
        if (!enabled) return resource(context, "gcm_network_state_disconnected", "Disconnected");

        // Cross-process persisted status (McsService runs in :persistent).
        try {
            if (MicroGPushStatus.isConnected(context)) {
                long startTimestamp = MicroGPushStatus.getStartTimestamp(context);
                if (startTimestamp > 0L) {
                    CharSequence relative = DateUtils.getRelativeTimeSpanString(
                            startTimestamp, System.currentTimeMillis(), 0L);
                    return resource(context, "gcm_network_state_connected",
                            "Connected since " + relative, relative);
                }
                return resource(context, "gcm_network_state_connected", "Connected");
            }
        } catch (Throwable ignored) {
        }

        try {
            Class<?> mcsService = Class.forName("org.microg.gms.gcm.McsService");
            boolean connected = false;
            try {
                connected = (Boolean) mcsService.getMethod("isConnected", Context.class).invoke(null, context);
            } catch (Throwable ignored) {
            }

            if (!connected) {
                try {
                    java.lang.reflect.Field inField = mcsService.getDeclaredField("inputStream");
                    java.lang.reflect.Field outField = mcsService.getDeclaredField("outputStream");
                    inField.setAccessible(true);
                    outField.setAccessible(true);
                    Object inputStream = inField.get(null);
                    Object outputStream = outField.get(null);
                    connected = inputStream != null && outputStream != null;
                } catch (Throwable ignored) {
                }
            }

            if (!connected) {
                return resource(context, "gcm_network_state_disconnected", "Disconnected");
            }

            long startTimestamp = 0L;
            try {
                startTimestamp = (Long) mcsService.getMethod("getStartTimestamp").invoke(null);
            } catch (Throwable ignored) {
            }
            if (startTimestamp > 0L) {
                CharSequence relative = DateUtils.getRelativeTimeSpanString(
                        startTimestamp, System.currentTimeMillis(), 0L);
                return resource(context, "gcm_network_state_connected",
                        "Connected since " + relative, relative);
            }
            return resource(context, "gcm_network_state_connected", "Connected");
        } catch (Throwable ignored) {
            return resource(context, "gcm_network_state_disconnected", "Disconnected");
        }
    }

    private static String resource(Context context, String name, String fallback, Object... args) {
        int id = context.getResources().getIdentifier(name, "string", context.getPackageName());
        if (id == 0) return fallback;
        try {
            return args.length == 0 ? context.getString(id) : context.getString(id, args);
        } catch (Exception e) {
            return fallback;
        }
    }
}
