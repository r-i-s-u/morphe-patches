package app.morphe.extension.shared.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;
import android.util.AttributeSet;

import java.util.ArrayList;
import java.util.List;

public class MicroGPushAppsCategory extends TitledPreferenceCategory {
    public MicroGPushAppsCategory(Context context) { super(context); }
    public MicroGPushAppsCategory(Context context, AttributeSet attrs) { super(context, attrs); }
    public MicroGPushAppsCategory(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }
    public MicroGPushAppsCategory(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); }

    @Override protected void onAttachedToActivity() { super.onAttachedToActivity(); refresh(); }

    public void refresh() { populate(); }

    private void populate() {
        Context context = getContext();
        removeAll();
        List<Object> apps = readApps(context);
        PackageManager packageManager = context.getPackageManager();
        if (apps.isEmpty()) {
            Preference none = new Preference(context);
            none.setPersistent(false);
            none.setKey("pref_push_apps_none");
            none.setTitle(resource(context, "list_no_item_none", "None"));
            none.setSelectable(false);
            addPreference(none);
            return;
        }
        for (Object app : apps) {
            String packageName = readString(app, "packageName");
            if (isHiddenPackage(context, packageName)) continue;
            ApplicationInfo applicationInfo;
            try { applicationInfo = packageManager.getApplicationInfo(packageName, 0); }
            catch (Exception e) { continue; }
            CharSequence label = applicationInfo.loadLabel(packageManager);
            String displayName = label == null || label.toString().isEmpty() ? packageName : label.toString();

            PreferenceScreen appScreen = getPreferenceManager().createPreferenceScreen(context);
            appScreen.setPersistent(false);
            appScreen.setKey("pref_push_app_" + packageName);
            appScreen.setTitle(displayName);
            appScreen.setSummary(packageName);
            if ("com.google.android.gms".equals(packageName) || "Google Play services".equals(String.valueOf(displayName))) {
                appScreen.setSelectable(false);
            }

            Preference heading = new Preference(context);
            heading.setPersistent(false);
            heading.setKey("pref_push_app_heading");
            heading.setTitle(displayName);
            heading.setSummary(packageName);
            heading.setSelectable(false);
            appScreen.addPreference(heading);

            PreferenceCategory settingsCategory = new PreferenceCategory(context);
            settingsCategory.setKey("prefcat_push_app_settings");
            settingsCategory.setTitle(resource(context, "prefcat_push_app_settings", "Push settings"));
            settingsCategory.setPersistent(false);
            appScreen.addPreference(settingsCategory);

            SwitchPreference allowRegister = new SwitchPreference(context);
            allowRegister.setPersistent(false);
            allowRegister.setKey("pref_push_app_allow_register");
            allowRegister.setTitle(resource(context, "pref_push_app_allow_register_title", "Allow registration"));
            allowRegister.setSummary(resource(context, "pref_push_app_allow_register_summary", ""));
            allowRegister.setChecked(readBoolean(app, "allowRegister", true));
            allowRegister.setOnPreferenceChangeListener((preference, newValue) -> {
                updateApp(context, packageName, "setAppAllowRegister", newValue instanceof Boolean && (Boolean) newValue);
                return true;
            });
            settingsCategory.addPreference(allowRegister);

            SwitchPreference wakeForDelivery = new SwitchPreference(context);
            wakeForDelivery.setPersistent(false);
            wakeForDelivery.setKey("pref_push_app_wake_for_delivery");
            wakeForDelivery.setTitle(resource(context, "pref_push_app_wake_for_delivery_title", "Wake for delivery"));
            wakeForDelivery.setSummary(resource(context, "pref_push_app_wake_for_delivery_summary", ""));
            wakeForDelivery.setChecked(readBoolean(app, "wakeForDelivery", true));
            wakeForDelivery.setOnPreferenceChangeListener((preference, newValue) -> {
                updateApp(context, packageName, "setAppWakeForDelivery", newValue instanceof Boolean && (Boolean) newValue);
                return true;
            });
            settingsCategory.addPreference(wakeForDelivery);

            boolean hasRegistrations = hasRegistrations(context, packageName);
            Preference unregister = new Preference(context);
            unregister.setPersistent(false);
            unregister.setKey("pref_push_app_unregister");
            unregister.setTitle(resource(context, "gcm_unregister_app", "Unregister app"));
            unregister.setSelectable(hasRegistrations);
            unregister.setOnPreferenceClickListener(preference -> { confirmUnregister(context, packageName, displayName); return true; });
            PreferenceCategory unregisterCategory = new PreferenceCategory(context);
            unregisterCategory.setKey("prefcat_push_app_unregister");
            unregisterCategory.setPersistent(false);
            appScreen.addPreference(unregisterCategory);
            unregisterCategory.addPreference(unregister);

            Preference status = new Preference(context);
            status.setPersistent(false);
            status.setKey("pref_push_app_status");
            status.setTitle(resource(context, "pref_info_status", "Status"));
            status.setSelectable(false);
            PreferenceCategory statusCategory = new PreferenceCategory(context);
            statusCategory.setKey("prefcat_push_app_status");
            statusCategory.setPersistent(false);
            appScreen.addPreference(statusCategory);
            statusCategory.addPreference(status);

            addPreference(appScreen);
        }
    }

    private static List<Object> readApps(Context context) {
        List<Object> result = new ArrayList<>();
        Object database = null;
        try {
            Class<?> databaseClass = Class.forName("org.microg.gms.gcm.GcmDatabase");
            database = databaseClass.getConstructor(Context.class).newInstance(context);
            Object list = databaseClass.getMethod("getAppList").invoke(database);
            if (list instanceof List<?>) result.addAll((List<?>) list);
        } catch (Exception ignored) { } finally { close(database); }
        return result;
    }

    private static boolean hasRegistrations(Context context, String packageName) {
        Object database = null;
        try {
            Class<?> databaseClass = Class.forName("org.microg.gms.gcm.GcmDatabase");
            database = databaseClass.getConstructor(Context.class).newInstance(context);
            Object list = databaseClass.getMethod("getRegistrationsByApp", String.class).invoke(database, packageName);
            return list instanceof List<?> && !((List<?>) list).isEmpty();
        } catch (Exception e) { return false; } finally { close(database); }
    }

    private static void updateApp(Context context, String packageName, String methodName, boolean value) {
        Object database = null;
        try {
            Class<?> databaseClass = Class.forName("org.microg.gms.gcm.GcmDatabase");
            database = databaseClass.getConstructor(Context.class).newInstance(context);
            databaseClass.getMethod(methodName, String.class, boolean.class).invoke(database, packageName, value);
        } catch (Exception ignored) { } finally { close(database); }
    }

    private static void confirmUnregister(Context context, String packageName, String displayName) {
        new AlertDialog.Builder(context)
                .setTitle(displayName)
                .setMessage(resource(context, "gcm_unregister_confirm_message", "Remove all registrations for this app?"))
                .setPositiveButton(android.R.string.ok, (dialog, which) -> unregister(context, packageName))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void unregister(Context context, String packageName) {
        try {
            Class<?> pushRegisterManager = Class.forName("org.microg.gms.gcm.PushRegisterManager");
            Class<?> databaseClass = Class.forName("org.microg.gms.gcm.GcmDatabase");
            Object database = databaseClass.getConstructor(Context.class).newInstance(context);
            try {
                Object list = databaseClass.getMethod("getRegistrationsByApp", String.class).invoke(database, packageName);
                if (list instanceof List<?>) {
                    for (Object registration : (List<?>) list) {
                        String registrationPackage = readString(registration, "packageName");
                        String signature = readString(registration, "signature");
                        pushRegisterManager.getMethod("unregister", Context.class, String.class, String.class, String.class, String.class)
                                .invoke(null, context, registrationPackage == null ? packageName : registrationPackage, signature, null, null);
                    }
                }
            } finally { close(database); }
        } catch (Exception ignored) { }
    }

    private static void close(Object database) { if (database != null) try { database.getClass().getMethod("close").invoke(database); } catch (Exception ignored) { } }
    private static boolean isHiddenPackage(Context context, String packageName) {
        if (packageName == null || packageName.isEmpty()) return true;
        // Mirrors PushNotificationFragment: never list the GMS package that owns the push service.
        return packageName.equals("app.rixhu.android.gms")
                || packageName.equals("app.revanced.android.gms")
                || packageName.equals("com.google.android.gms");
    }
    private static String resource(Context context, String name, String fallback) { int id = context.getResources().getIdentifier(name, "string", context.getPackageName()); if (id == 0) return fallback; try { return context.getString(id); } catch (Exception e) { return fallback; } }
    private static String readString(Object target, String fieldName) { try { Object value = target.getClass().getField(fieldName).get(target); return value == null ? "" : value.toString(); } catch (Exception e) { return ""; } }
    private static boolean readBoolean(Object target, String fieldName, boolean defaultValue) { try { return target.getClass().getField(fieldName).getBoolean(target); } catch (Exception e) { return defaultValue; } }
}
