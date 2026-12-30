package app.morphe.extension.shared.settings.preference;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.WebView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.theme.ThemeUtils;

/** Bridge Morphe preference widgets to embedded MicroG's SettingsContract. */
public final class MicroGSettingsBridge {
    private static final Object WEBVIEW_CREATION_LOCK = new Object();
    private static final String LOGIN_LOADING_OVERLAY_TAG =
            "app.morphe.extension.shared.settings.preference.LOGIN_LOADING_OVERLAY";
    private static final String TAG = "MicroGSettingsBridge";
    private static final String CHECK_IN = "check-in";
    private static final String GCM = "gcm";
    private static final String AUTH = "auth";
    private static final String PROFILE = "profile";
    private static final String PROVIDER_META_SOURCE = "org.microg.gms.settings:source-package";

    private MicroGSettingsBridge() {}

    /**
     * Create the embedded account WebView with the host application's base context. The activity
     * may use a configuration-wrapped context for Morphe theme variants; passing that redirected
     * Resources context into Android 17's WebView provider can cause provider initialization to
     * register its process actions more than once.
     */
    public static WebView createEmbeddedMicroGWebView(Context activityContext) {
        Context applicationContext = activityContext == null ? null : activityContext.getApplicationContext();
        Context base = applicationContext != null ? applicationContext : activityContext;
        Context webViewContext = base;
        try {
            // Keep this shared bridge independent of the YouTube theme extension at compile time.
            // When present, it removes host theme resource loaders during Chromium provider init.
            Class<?> theme = Class.forName(
                    "app.morphe.extension.shared.theme.EmbeddedMicroGTheme");
            Object created = theme.getMethod("createWebView", Context.class).invoke(null, base);
            if (created instanceof WebView) return (WebView) created;
        } catch (ClassNotFoundException | NoSuchMethodException ignored) {
            // Music or an app without the embedded theme helper can use the clean base context.
        } catch (java.lang.reflect.InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new RuntimeException(cause == null ? exception : cause);
        } catch (ReflectiveOperationException exception) {
            throw new RuntimeException(exception);
        }
        synchronized (WEBVIEW_CREATION_LOCK) {
            return new WebView(webViewContext != null ? webViewContext : base);
        }
    }

    /**
     * Ensures the WebView provider is initialized through the sanitized embedded theme context
     * before account changes trigger background CookieManager use.
     */
    public static void prewarmEmbeddedMicroGWebViewProvider(Context context) {
        if (context == null) return;
        try {
            Class<?> theme = Class.forName(
                    "app.morphe.extension.shared.theme.EmbeddedMicroGTheme");
            theme.getMethod("prewarmWebViewProvider", Context.class).invoke(null, context);
        } catch (Throwable ignored) {
            // Best effort warming only; sign-in still has its own WebView creation path.
        }
    }

    private static String[] target(String key) {
        if ("pref_checkin_enabled".equals(key)) return new String[]{CHECK_IN, "checkin_enable_service"};
        if ("brandSpoof".equals(key)) return new String[]{CHECK_IN, "brandSpoof"};
        if (key != null && key.startsWith("gcm_network_")) return new String[]{GCM, key};
        if ("gcm_enable_mcs_service".equals(key)) return new String[]{GCM, key};
        if (key != null && (key.startsWith("auth_manager_") || key.startsWith("auth_include_") || key.startsWith("auth_strip_"))) {
            return new String[]{AUTH, key};
        }
        if ("pref_device_profile".equals(key)) return new String[]{PROFILE, "device_profile"};
        return new String[]{AUTH, key == null ? "" : key};
    }

    private static Uri uri(Context context, String section) {
        String sourcePackage = context.getPackageName();
        try {
            ApplicationInfo info = context.getPackageManager().getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA);
            Bundle metaData = info.metaData;
            if (metaData != null) sourcePackage = metaData.getString(PROVIDER_META_SOURCE, sourcePackage);
        } catch (Exception ignored) { }
        return Uri.withAppendedPath(Uri.parse("content://" + sourcePackage + ".microg.settings"), section);
    }

    public static boolean getBoolean(Context context, String key, boolean defaultValue) {
        String[] target = target(key);
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(uri(context, target[0]), new String[]{target[1]}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(target[1]);
                if (column >= 0) return cursor.getInt(column) != 0;
            }
        } catch (Exception ignored) { } finally { if (cursor != null) cursor.close(); }
        return defaultValue;
    }

    public static String getString(Context context, String key, String defaultValue) {
        String[] target = target(key);
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(uri(context, target[0]), new String[]{target[1]}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(target[1]);
                if (column >= 0) {
                    String value = cursor.getString(column);
                    return value == null ? defaultValue : value;
                }
            }
        } catch (Exception ignored) { } finally { if (cursor != null) cursor.close(); }
        return defaultValue;
    }

    /** Reads a raw column from a SettingsContract section such as "check-in" or "gcm". */
    public static long getLongValue(Context context, String section, String column, long defaultValue) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(uri(context, section), new String[]{column}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(column);
                if (index >= 0) return cursor.getLong(index);
            }
        } catch (Exception ignored) { } finally { if (cursor != null) cursor.close(); }
        return defaultValue;
    }

    /** Reads a raw column from a SettingsContract section such as "profile". */
    public static String getStringValue(Context context, String section, String column, String defaultValue) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(uri(context, section), new String[]{column}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(column);
                if (index >= 0) {
                    String value = cursor.getString(index);
                    return value == null ? defaultValue : value;
                }
            }
        } catch (Exception ignored) { } finally { if (cursor != null) cursor.close(); }
        return defaultValue;
    }

    public static void setBoolean(Context context, String key, boolean value) {
        if ("pref_checkin_enabled".equals(key)) {
            setCheckinEnabled(context, value);
            return;
        }
        String[] target = target(key);
        ContentValues values = new ContentValues();
        values.put(target[1], value);
        try { context.getContentResolver().update(uri(context, target[0]), values, null, null); } catch (Exception ignored) { }
        if ("auth_manager_visible".equals(key)) updateAccountVisibility(context, value);
    }

    private static void setCheckinEnabled(Context context, boolean value) {
        boolean calledMicroG = false;
        try {
            Class<?> checkin = Class.forName("org.microg.gms.checkin.CheckinPreferences");
            Object instance = checkin.getField("INSTANCE").get(null);
            checkin.getMethod("setEnabled", Context.class, boolean.class).invoke(instance, context, value);
            calledMicroG = true;
        } catch (Exception ignored) { }
        if (!calledMicroG) {
            ContentValues values = new ContentValues();
            values.put("checkin_enable_service", value);
            try { context.getContentResolver().update(uri(context, CHECK_IN), values, null, null); } catch (Exception ignored) { }
            if (value) {
                try {
                    Intent intent = new Intent();
                    intent.setComponent(new ComponentName(context.getPackageName(), "org.microg.gms.checkin.TriggerReceiver"));
                    intent.setAction("android.server.checkin.CHECKIN");
                    context.sendBroadcast(intent);
                } catch (Exception ignored) { }
            }
        }
    }

    private static void updateAccountVisibility(Context context, boolean value) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        try {
            AccountManager accountManager = AccountManager.get(context);
            String[] types = {"app.music", "app.play"};
            for (String type : types) {
                for (Account account : accountManager.getAccountsByType(type)) {
                    accountManager.setAccountVisibility(
                            account,
                            AccountManager.PACKAGE_NAME_KEY_LEGACY_NOT_VISIBLE,
                            value ? AccountManager.VISIBILITY_VISIBLE : AccountManager.VISIBILITY_NOT_VISIBLE
                    );
                }
            }
        } catch (Exception ignored) { }
    }

    public static void setString(Context context, String key, String value) {
        if (value == null) value = "";
        if ("pref_device_profile".equals(key)) {
            setDeviceProfile(context, value);
            return;
        }
        String[] target = target(key);
        ContentValues values = new ContentValues();
        boolean integer = key != null && key.startsWith("gcm_network_");
        if (integer) {
            int parsed;
            try { parsed = Integer.parseInt(value); } catch (NumberFormatException e) { return; }
            values.put(target[1], parsed);
        } else {
            values.put(target[1], value);
        }
        try { context.getContentResolver().update(uri(context, target[0]), values, null, null); } catch (Exception ignored) { }
        if (key != null && key.startsWith("gcm_network_")) reconnectGcm(context);
    }

    private static void setDeviceProfile(Context context, String value) {
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object instance = profileManager.getField("INSTANCE").get(null);
            profileManager.getMethod("setProfile", Context.class, String.class).invoke(instance, context, value);
            return;
        } catch (Exception ignored) { }
        ContentValues values = new ContentValues();
        values.put("device_profile", value);
        try { context.getContentResolver().update(uri(context, PROFILE), values, null, null); } catch (Exception ignored) { }
    }

    private static void reconnectGcm(Context context) {
        try {
            Intent intent = new Intent("org.microg.gms.gcm.FORCE_TRY_RECONNECT");
            intent.setComponent(new ComponentName(context.getPackageName(), "org.microg.gms.gcm.TriggerReceiver"));
            context.sendBroadcast(intent);
        } catch (Exception ignored) { }
    }

    private static Object profileManagerInstance() throws Exception {
        Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
        return profileManager.getField("INSTANCE").get(null);
    }

    private static String getConfiguredProfile(Context context) {
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object value = profileManager.getMethod("getConfiguredProfile", Context.class)
                    .invoke(profileManagerInstance(), context);
            if (value instanceof String && !((String) value).isEmpty()) return (String) value;
        } catch (Throwable ignored) { }
        String value = getString(context, "pref_device_profile", "auto");
        return value == null || value.isEmpty() ? "auto" : value;
    }

    private static String getAutoProfile(Context context) {
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object value = profileManager.getMethod("getAutoProfile", Context.class)
                    .invoke(profileManagerInstance(), context);
            if (value instanceof String) return (String) value;
        } catch (Throwable ignored) { }
        return "native";
    }

    private static boolean hasProfile(Context context, String profile) {
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object result = profileManager.getMethod("hasProfile", Context.class, String.class)
                    .invoke(profileManagerInstance(), context, profile);
            return result instanceof Boolean && (Boolean) result;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String getProfileName(Context context, String profile) {
        if (profile == null || profile.isEmpty()) return null;
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object value = profileManager.getMethod("getProfileName", Context.class, String.class)
                    .invoke(profileManagerInstance(), context, profile);
            if (value instanceof String && !((String) value).isEmpty()) return (String) value;
        } catch (Throwable ignored) { }
        // Embedded MicroG keeps its profile XMLs in resource package 0x80, while
        // ProfileManager resolves them through the host package name. Read the XML by its
        // resource ID directly so built-in profiles still get their official names.
        return readProfileXmlName(context, profile);
    }

    private static String readProfileXmlName(Context context, String profile) {
        int id = microGFieldId("com.google.android.gms.R$xml", "profile_" + profile.toLowerCase(Locale.US));
        if (id == 0) return null;
        android.content.res.XmlResourceParser xml = null;
        try {
            xml = context.getResources().getXml(id);
            int event = xml.getEventType();
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG && "profile".equals(xml.getName())) {
                    String name = xml.getAttributeValue(null, "name");
                    if (name != null && !name.isEmpty()) return name;
                }
                event = xml.next();
            }
        } catch (Throwable ignored) {
        } finally {
            if (xml != null) {
                try { xml.close(); } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    private static List<String> profileNamesFromXml() {
        LinkedHashSet<String> profiles = new LinkedHashSet<>();
        try {
            Class<?> xmlClass = Class.forName("com.google.android.gms.R$xml");
            for (Field field : xmlClass.getDeclaredFields()) {
                String name = field.getName();
                if (name.startsWith("profile_") && name.length() > 8) {
                    profiles.add(name.substring(8));
                }
            }
        } catch (Throwable ignored) { }
        return new ArrayList<>(profiles);
    }

    public static void populateDeviceProfile(android.preference.ListPreference preference) {
        Context context = preference.getContext();
        List<String> values = new ArrayList<>();
        List<String> entries = new ArrayList<>();

        String configuredProfile = getConfiguredProfile(context);
        String autoProfile = getAutoProfile(context);
        String autoName;
        if ("native".equals(autoProfile)) {
            autoName = getMicroGString(context, "profile_name_native", "Native");
        } else if ("real".equals(autoProfile)) {
            autoName = getMicroGString(context, "profile_name_real", "Real");
        } else {
            autoName = getProfileName(context, autoProfile);
            if (autoName == null || autoName.isEmpty()) autoName = autoProfile == null ? "" : autoProfile;
        }

        values.add("auto");
        entries.add(getMicroGString(context, "profile_name_auto", "Automatic: %s", autoName));
        values.add("native");
        entries.add(getMicroGString(context, "profile_name_native", "Native"));
        values.add("real");
        entries.add(getMicroGString(context, "profile_name_real", "Real"));

        if (hasProfile(context, "system")) {
            values.add("system");
            String name = getProfileName(context, "system");
            entries.add(getMicroGString(context, "profile_name_system", "System: %s",
                    name == null ? "system" : name));
        }
        if (hasProfile(context, "user")) {
            values.add("user");
            String name = getProfileName(context, "user");
            entries.add(getMicroGString(context, "profile_name_user", "Custom: %s",
                    name == null ? "user" : name));
        }

        for (String profile : profileNamesFromXml()) {
            String name = getProfileName(context, profile);
            if (name != null) {
                values.add(profile);
                entries.add(name);
            }
        }

        preference.setEntryValues(values.toArray(new String[0]));
        preference.setEntries(entries.toArray(new CharSequence[0]));
        preference.setValue(configuredProfile);
        int selected = values.indexOf(configuredProfile);
        preference.setSummary(selected >= 0 ? entries.get(selected) : "Unknown");
    }

    public static String formatGcmNetworkSummary(Context context, String key, String value) {
        if (key == null || value == null) return null;
        int stored;
        try {
            stored = Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
        if (stored == -1) {
            return getMicroGString(context, "push_notifications_summary_off", "OFF");
        }
        if (stored == 0) {
            String heartbeat = formatGcmHeartbeat(context, getGcmHeartbeatMs(context, key));
            String summary = getMicroGString(context, "push_notifications_summary_automatic",
                    "ON / Automatic • %s", heartbeat);
            return summary.replace(": ", " • ");
        }
        String heartbeat = formatGcmHeartbeat(context, stored * 60000);
        return getMicroGString(context, "push_notifications_summary_manual",
                "ON / Manual: %s", heartbeat);
    }

    private static String formatGcmHeartbeat(Context context, int heartbeatMs) {
        if (heartbeatMs < 120000) {
            return getMicroGString(context, "push_notifications_summary_values_seconds",
                    "%s seconds", String.valueOf(heartbeatMs / 1000));
        }
        return getMicroGString(context, "push_notifications_summary_values_minutes",
                "%s minutes", String.valueOf(heartbeatMs / 60000));
    }

    private static int getGcmHeartbeatMs(Context context, String key) {
        try {
            Class<?> prefsClass = Class.forName("org.microg.gms.gcm.GcmPrefs");
            Method get = prefsClass.getMethod("get", Context.class);
            Object prefs = null;
            try {
                prefs = get.invoke(null, context);
            } catch (Throwable ignored) { }
            if (prefs == null) {
                try {
                    Object companion = prefsClass.getField("Companion").get(null);
                    prefs = get.invoke(companion, context);
                } catch (Throwable ignored) { }
            }
            if (prefs != null) {
                Object value = prefsClass.getMethod("getHeartbeatMsFor", String.class)
                        .invoke(prefs, key);
                if (value instanceof Integer) return (Integer) value;
            }
        } catch (Throwable ignored) { }
        int configured = 0;
        try {
            configured = Integer.parseInt(getString(context, key, "0").trim());
        } catch (Throwable ignored) { }
        if (configured > 0) return configured * 60000;
        final String learntColumn;
        if ("gcm_network_wifi".equals(key)) {
            learntColumn = "gcm_learnt_wifi";
        } else if ("gcm_network_other".equals(key)) {
            learntColumn = "gcm_learnt_other";
        } else {
            learntColumn = "gcm_learnt_mobile";
        }
        long learnt = getLongValue(context, "gcm", learntColumn, 0L);
        return learnt > 0 ? (int) learnt : 0;
    }

    private static int microGFieldId(String className, String fieldName) {
        if (fieldName == null || fieldName.isEmpty()) return 0;
        try {
            Class<?> rClass = Class.forName(className);
            Field field = rClass.getDeclaredField(fieldName);
            field.setAccessible(true);
            Object value = field.get(null);
            if (value instanceof Integer) return (Integer) value;
        } catch (Throwable ignored) { }
        return 0;
    }

    public static String getMicroGString(Context context, String name, String fallback, Object... args) {
        int id = microGFieldId("com.google.android.gms.R$string", name);
        if (id == 0) {
            try {
                id = context.getResources().getIdentifier(name, "string", context.getPackageName());
            } catch (Throwable ignored) { }
        }
        if (id != 0) {
            try {
                return args.length == 0 ? context.getString(id) : context.getString(id, args);
            } catch (Throwable ignored) { }
        }
        if (args.length == 0) return fallback;
        try {
            return String.format(Locale.US, fallback, args);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    public static void performClick(Context context, String key) {
        if (key == null) return;
        try {
            if ("pref_accounts_add".equals(key)) {
                Intent intent = new Intent(context.getPackageName() + ".android.gms.auth.login.LOGIN");
                intent.setComponent(new ComponentName(context.getPackageName(), "org.microg.gms.auth.login.LoginActivity"));
                startActivityInCurrentTask(context, intent);
            } else if ("pref_manage_accounts".equals(key)) {
                Intent intent = new Intent(Settings.ACTION_SYNC_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } else if ("pref_manage_history".equals(key)) openAccountSettings(context, 563);
            else if ("pref_your_data".equals(key)) openAccountSettings(context, 562);
        } catch (Exception ignored) { }
    }

    private static android.app.Activity findActivity(Context context) {
        while (context instanceof android.content.ContextWrapper) {
            if (context instanceof android.app.Activity) return (android.app.Activity) context;
            context = ((android.content.ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    private static void startActivityInCurrentTask(Context context, Intent intent) {
        if (findActivity(context) == null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        context.startActivity(intent);
    }

    /** Opens the resolved help URL in an in-app browser (Custom Tab) and closes the redirect activity. */
    public static void openHelpIntent(Object activityObj, Object intentObj) {
        try {
            if (!(activityObj instanceof android.app.Activity)) return;
            android.app.Activity activity = (android.app.Activity) activityObj;
            String url = null;
            if (intentObj instanceof Intent) {
                Uri data = ((Intent) intentObj).getData();
                if (data != null) url = data.toString();
            }
            if (url != null && !url.isEmpty()) {
                openInAppBrowser(activity, url);
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                if (activityObj instanceof android.app.Activity) {
                    ((android.app.Activity) activityObj).finish();
                }
            } catch (Throwable ignored) { }
        }
    }

    private static void openInAppBrowser(android.app.Activity activity, String url) {
        Uri uri = Uri.parse(url);
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            android.content.pm.PackageManager pm = activity.getPackageManager();
            String browserPackage = findCustomTabsBrowser(pm);
            if (browserPackage != null && !browserPackage.equals(activity.getPackageName())) {
                intent.setPackage(browserPackage);
                android.os.Bundle customTabsExtras = new android.os.Bundle();
                customTabsExtras.putBinder("android.support.customtabs.extra.SESSION", null);
                customTabsExtras.putBoolean("android.support.customtabs.extra.EXTRA_ENABLE_INSTANT_APPS", true);
                intent.putExtras(customTabsExtras);
            }
        } catch (Throwable ignored) { }
        try {
            activity.startActivity(intent);
        } catch (Throwable first) {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, uri));
            } catch (Throwable ignored) { }
        }
    }

    private static String findCustomTabsBrowser(android.content.pm.PackageManager pm) {
        try {
            Intent serviceIntent = new Intent("android.support.customtabs.action.CustomTabsService");
            java.util.List<android.content.pm.ResolveInfo> services = pm.queryIntentServices(serviceIntent, 0);
            if (services == null || services.isEmpty()) return null;
            String defaultBrowser = null;
            try {
                Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"));
                android.content.pm.ResolveInfo resolved = pm.resolveActivity(
                        view, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
                if (resolved != null && resolved.activityInfo != null) {
                    defaultBrowser = resolved.activityInfo.packageName;
                }
            } catch (Throwable ignored) { }
            if (defaultBrowser != null) {
                for (android.content.pm.ResolveInfo info : services) {
                    if (info.serviceInfo != null && defaultBrowser.equals(info.serviceInfo.packageName)) {
                        return defaultBrowser;
                    }
                }
            }
            for (String preferred : new String[]{
                    "com.android.chrome", "com.chrome.beta", "com.chrome.dev",
                    "com.chrome.canary", "com.sec.android.app.sbrowser"}) {
                for (android.content.pm.ResolveInfo info : services) {
                    if (info.serviceInfo != null && preferred.equals(info.serviceInfo.packageName)) {
                        return preferred;
                    }
                }
            }
            for (android.content.pm.ResolveInfo info : services) {
                if (info.serviceInfo != null && info.serviceInfo.packageName != null) {
                    return info.serviceInfo.packageName;
                }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    public static void showLoginWebView(Object activity) {
        try {
            prepareLoginLoadingUi(activity);
            if (activity instanceof android.app.Activity) {
                android.view.View root = ((android.app.Activity) activity)
                        .findViewById(android.R.id.content);
                removeLoginLoadingOverlay(root);
                hideLoginProgressBars(root);
            }
            java.lang.reflect.Method m = activity.getClass().getDeclaredMethod("setWebViewVisible", boolean.class);
            m.setAccessible(true);
            m.invoke(activity, true);
        } catch (Throwable ignored) {
        }
    }

    public static void prepareLoginLoadingUi(Object activityObj) {
        try {
            if (!(activityObj instanceof android.app.Activity)) return;
            android.app.Activity activity = (android.app.Activity) activityObj;
            final int backgroundColor = loginThemeBackgroundColor(activity);
            final boolean darkIcons = !isDarkColor(backgroundColor);
            android.view.Window window = activity.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(backgroundColor));
                window.setStatusBarColor(backgroundColor);
                window.setNavigationBarColor(backgroundColor);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.setStatusBarContrastEnforced(false);
                    window.setNavigationBarContrastEnforced(false);
                }
                final android.view.View decor = window.getDecorView();
                if (decor != null) {
                    decor.setBackgroundColor(backgroundColor);
                    applyLoginSystemBarIcons(window, decor, darkIcons);
                    decor.post(new Runnable() {
                        @Override
                        public void run() {
                            applyLoginSystemBarIcons(window, decor, darkIcons);
                        }
                    });
                }
            }
            final android.view.View root = activity.findViewById(android.R.id.content);
            if (root != null) {
                root.setBackgroundColor(backgroundColor);
                if (root instanceof android.view.ViewGroup) {
                    simplifyLoginLoading((android.view.ViewGroup) root, backgroundColor);
                }
            }
            showLoginLoadingOverlay(activity, root, backgroundColor);
            applyLoginWebViewTheme(root, backgroundColor);
        } catch (Throwable ignored) { }
    }

    private static void showLoginLoadingOverlay(android.app.Activity activity,
                                                android.view.View root,
                                                int backgroundColor) {
        if (!(root instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup content = (android.view.ViewGroup) root;
        for (int i = 0; i < content.getChildCount(); i++) {
            android.view.View child = content.getChildAt(i);
            if (LOGIN_LOADING_OVERLAY_TAG.equals(child.getTag())) {
                child.setVisibility(android.view.View.VISIBLE);
                return;
            }
        }

        android.widget.FrameLayout overlay = new android.widget.FrameLayout(activity);
        overlay.setTag(LOGIN_LOADING_OVERLAY_TAG);
        overlay.setBackgroundColor(backgroundColor);
        overlay.setClickable(true);
        overlay.setFocusable(true);
        overlay.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        android.widget.ProgressBar spinner = createAppCompatLoginProgressBar(activity);
        overlay.addView(spinner, new android.widget.FrameLayout.LayoutParams(
                spinner.getLayoutParams().width,
                spinner.getLayoutParams().height,
                android.view.Gravity.CENTER));
        content.addView(overlay, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        overlay.bringToFront();
    }

    /** Creates AppCompat's indeterminate progress bar and applies its active-control accent. */
    private static android.widget.ProgressBar createAppCompatLoginProgressBar(
            android.app.Activity activity) {
        android.widget.ProgressBar spinner = new android.widget.ProgressBar(
                activity, null, android.R.attr.progressBarStyle);
        spinner.setIndeterminate(true);
        try {
            int ytBlue = resolveYouTubeChipBlue(activity);
            spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(ytBlue));
        } catch (Throwable ignored) { }
        int size = (int) (40 * activity.getResources().getDisplayMetrics().density + 0.5f);
        spinner.setLayoutParams(new android.view.ViewGroup.LayoutParams(size, size));
        return spinner;
    }

    /**
     * AppCompat's indeterminate progress tint follows colorControlActivated (the theme's accent),
     * not the foreground/text color. Resolve that support attribute, then fall back to the
     * platform colorAccent for builds where the support attribute isn't exposed.
     */
    private static int resolveAppCompatProgressColor(Context context) {
        try {
            Class<?> attrs = Class.forName("androidx.appcompat.R$attr");
            int controlActivated = attrs.getField("colorControlActivated").getInt(null);
            android.util.TypedValue value = new android.util.TypedValue();
            if (context.getTheme().resolveAttribute(controlActivated, value, true)) {
                return resolvedColor(context, value);
            }
        } catch (Throwable ignored) { }

        android.util.TypedValue accent = new android.util.TypedValue();
        if (context.getTheme().resolveAttribute(android.R.attr.colorAccent, accent, true)) {
            return resolvedColor(context, accent);
        }
        return ThemeUtils.getAppForegroundColor();
    }

    /**
     * Resolves YouTube's ytColorChipBlueBackground theme attribute. MicroG's settings activity
     * uses MicroG's own theme and does not define YouTube's attribute, so resolve it through the
     * matching YouTube light/dark app theme (and finally the direct royal-blue resource).
     */
    private static int resolveYouTubeChipBlue(android.app.Activity activity) {
        android.content.res.Resources resources = activity.getResources();
        String packageName = activity.getPackageName();
        int ytBlueAttribute = resources.getIdentifier(
                "ytColorChipBlueBackground", "attr", packageName);
        android.util.TypedValue ytBlue = new android.util.TypedValue();
        if (ytBlueAttribute != 0
                && activity.getTheme().resolveAttribute(ytBlueAttribute, ytBlue, true)) {
            return resolvedColor(activity, ytBlue);
        }

        boolean dark = (resources.getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int youtubeTheme = resources.getIdentifier(
                dark ? "Themed.YouTube.Dark.AppCompat" : "Themed.YouTube.Light.AppCompat",
                "style", packageName);
        if (ytBlueAttribute != 0 && youtubeTheme != 0) {
            Context themed = new android.view.ContextThemeWrapper(activity, youtubeTheme);
            if (themed.getTheme().resolveAttribute(ytBlueAttribute, ytBlue, true)) {
                return resolvedColor(themed, ytBlue);
            }
        }

        int blueColor = resources.getIdentifier(
                dark ? "yt_royal_blue40" : "yt_royal_blue60", "color", packageName);
        if (blueColor != 0) {
            return resources.getColorStateList(blueColor, activity.getTheme()).getDefaultColor();
        }
        return resolveAppCompatProgressColor(activity);
    }

    private static int resolvedColor(Context context, android.util.TypedValue value) {
        if (value.resourceId != 0) {
            return context.getResources().getColorStateList(
                    value.resourceId, context.getTheme()).getDefaultColor();
        }
        return value.data;
    }

    private static void removeLoginLoadingOverlay(android.view.View root) {
        if (!(root instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup group = (android.view.ViewGroup) root;
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            android.view.View child = group.getChildAt(i);
            if (LOGIN_LOADING_OVERLAY_TAG.equals(child.getTag())) {
                group.removeViewAt(i);
            } else if (child instanceof android.view.ViewGroup) {
                removeLoginLoadingOverlay(child);
            }
        }
    }

    private static void hideLoginProgressBars(android.view.View root) {
        if (!(root instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup group = (android.view.ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View child = group.getChildAt(i);
            if (child instanceof android.widget.ProgressBar) {
                child.setVisibility(android.view.View.GONE);
            } else if (child instanceof android.view.ViewGroup) {
                hideLoginProgressBars(child);
            }
        }
    }

    /** Uses the active Morphe theme colors instead of the device light/dark setting. */
    private static int loginThemeBackgroundColor(android.app.Activity activity) {
        try {
            if (Utils.isContextSet()) return ThemeUtils.getAppBackgroundColor();
        } catch (Throwable ignored) { }
        int mode = activity.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES
                ? android.graphics.Color.BLACK : android.graphics.Color.WHITE;
    }

    private static boolean isDarkColor(int color) {
        int luma = (299 * android.graphics.Color.red(color)
                + 587 * android.graphics.Color.green(color)
                + 114 * android.graphics.Color.blue(color)) / 1000;
        return luma < 128;
    }

    @SuppressWarnings("deprecation")
    private static void applyLoginSystemBarIcons(android.view.Window window,
                                                 android.view.View decor,
                                                 boolean darkIcons) {
        try {
            int mask = 0;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                mask |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mask |= android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            int flags = decor.getSystemUiVisibility();
            flags = darkIcons ? (flags | mask) : (flags & ~mask);
            decor.setSystemUiVisibility(flags);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.view.WindowInsetsController controller = window.getInsetsController();
                if (controller != null) {
                    int appearanceMask =
                            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    controller.setSystemBarsAppearance(darkIcons ? appearanceMask : 0, appearanceMask);
                }
            }
        } catch (Throwable ignored) { }
    }

    @SuppressWarnings("deprecation")
    private static void applyLoginWebViewTheme(android.view.View root, int backgroundColor) {
        android.view.View web = findWebView(root);
        if (!(web instanceof android.webkit.WebView)) return;
        android.webkit.WebView webView = (android.webkit.WebView) web;
        webView.setBackgroundColor(backgroundColor);
        final boolean dark = isDarkColor(backgroundColor);
        try {
            android.webkit.WebSettings settings = webView.getSettings();
            if (Build.VERSION.SDK_INT >= 33) {
                settings.setAlgorithmicDarkeningAllowed(dark);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                settings.setForceDark(dark
                        ? android.webkit.WebSettings.FORCE_DARK_ON
                        : android.webkit.WebSettings.FORCE_DARK_OFF);
            }
        } catch (Throwable ignored) { }
    }

    public static void prepareLoginLoadingUiAndCheckNetwork(Object activityObj) {
        prepareLoginLoadingUi(activityObj);
        try {
            if (!(activityObj instanceof android.app.Activity)) return;
            android.app.Activity activity = (android.app.Activity) activityObj;
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
            boolean connected = false;
            if (cm != null) {
                android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
                connected = ni != null && ni.isConnected();
            }
            if (!connected) {
                android.widget.Toast.makeText(activity, "No internet connection", android.widget.Toast.LENGTH_SHORT).show();
                activity.finish();
            }
        } catch (Throwable ignored) { }
    }

    private static boolean simplifyLoginLoading(android.view.ViewGroup group, int backgroundColor) {
        boolean keep = false;
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View child = group.getChildAt(i);
            if (child instanceof android.webkit.WebView) {
                // Preserve the WebView's current visibility. LoginActivity creates it hidden
                // while its token/account work is in progress; showing it here covers the
                // loading indicator with an uninitialized black WebView.
                child.setBackgroundColor(backgroundColor);
                keep = true;
            } else if (child instanceof android.widget.ProgressBar) {
                child.setVisibility(android.view.View.VISIBLE);
                keep = true;
            } else if (child instanceof android.view.ViewGroup) {
                boolean childKeep = simplifyLoginLoading((android.view.ViewGroup) child, backgroundColor);
                if (childKeep) {
                    child.setVisibility(android.view.View.VISIBLE);
                    child.setBackgroundColor(backgroundColor);
                    keep = true;
                } else {
                    child.setVisibility(android.view.View.GONE);
                }
            } else {
                // hide texts/buttons/images
                child.setVisibility(android.view.View.GONE);
            }
        }
        return keep;
    }

    public static void fixAccountSettingsActivity(Object activityObj) {
        try {
            if (!(activityObj instanceof android.app.Activity)) return;
            android.app.Activity activity = (android.app.Activity) activityObj;
            android.view.Window window = activity.getWindow();
            if (window != null) {
                android.view.View decor = window.getDecorView();
                if (decor != null) decor.setFitsSystemWindows(false);
            }
            final android.view.View content = activity.findViewById(android.R.id.content);
            if (content instanceof android.view.ViewGroup) {
                hideToolbars((android.view.ViewGroup) content);
            }
            if (content != null) content.setFitsSystemWindows(false);
            android.view.View root = content;
            if (content instanceof android.view.ViewGroup && ((android.view.ViewGroup) content).getChildCount() > 0) {
                root = ((android.view.ViewGroup) content).getChildAt(0);
            }
            android.view.View web = findWebView(content);
            if (web instanceof android.webkit.WebView) {
                android.webkit.WebView webView = (android.webkit.WebView) web;
                webView.setFitsSystemWindows(false);
                webView.setScrollBarStyle(android.view.View.SCROLLBARS_INSIDE_OVERLAY);
                webView.setVerticalScrollBarEnabled(false);
                webView.setHorizontalScrollBarEnabled(false);
            }
            if (root == null) return;
            root.setFitsSystemWindows(false);
            final android.view.View rootView = root;
            final int pl = rootView.getPaddingLeft();
            final int pt = rootView.getPaddingTop();
            final int pr = rootView.getPaddingRight();
            final int pb = rootView.getPaddingBottom();
            rootView.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
                @Override
                public android.view.WindowInsets onApplyWindowInsets(android.view.View v, android.view.WindowInsets insets) {
                    int top = insets.getSystemWindowInsetTop();
                    int bottom = insets.getSystemWindowInsetBottom();
                    int left = insets.getSystemWindowInsetLeft();
                    int right = insets.getSystemWindowInsetRight();
                    v.setPadding(pl + left, pt + top, pr + right, pb + bottom);
                    return insets.consumeSystemWindowInsets();
                }
            });
            rootView.post(new Runnable() {
                @Override
                public void run() {
                    rootView.requestApplyInsets();
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static android.view.View findWebView(android.view.View view) {
        if (view instanceof android.webkit.WebView) return view;
        if (!(view instanceof android.view.ViewGroup)) return null;
        android.view.ViewGroup group = (android.view.ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View found = findWebView(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    public static void hideView(Object viewObj) {
        try {
            if (viewObj instanceof android.view.View) {
                ((android.view.View) viewObj).setVisibility(android.view.View.GONE);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void hideToolbars(android.view.ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View child = group.getChildAt(i);
            if (child instanceof android.widget.Toolbar
                    || child.getClass().getName().endsWith(".Toolbar")) {
                child.setVisibility(android.view.View.GONE);
            } else if (child instanceof android.view.ViewGroup) {
                hideToolbars((android.view.ViewGroup) child);
            }
        }
    }

    private static void openAccountSettings(Context context, int screenId) {
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(context.getPackageName(), "org.microg.gms.accountsettings.ui.LoaderActivity"));
        // LoaderActivity checks this action literally.
        intent.setAction("app.music.android.gms.accountsettings.action.BROWSE_SETTINGS");
        intent.putExtra("extra.screenId", screenId);
        startActivityInCurrentTask(context, intent);
    }
}
