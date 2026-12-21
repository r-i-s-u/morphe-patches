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

/** Bridge Morphe preference widgets to embedded MicroG's SettingsContract. */
public final class MicroGSettingsBridge {
    private static final String TAG = "MicroGSettingsBridge";
    private static final String CHECK_IN = "check-in";
    private static final String GCM = "gcm";
    private static final String AUTH = "auth";
    private static final String PROFILE = "profile";
    private static final String PROVIDER_META_SOURCE = "org.microg.gms.settings:source-package";

    private MicroGSettingsBridge() {}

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
            String[] types = {"app.music", "app.ytube"};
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

    public static void populateDeviceProfile(android.preference.ListPreference preference) {
        Context context = preference.getContext();
        java.util.ArrayList<String> values = new java.util.ArrayList<>();
        java.util.ArrayList<String> entries = new java.util.ArrayList<>();

        String autoName = "";
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object instance = profileManager.getField("INSTANCE").get(null);
            String profile = (String) profileManager.getMethod("getProfile", Context.class).invoke(instance, context);
            if (profile != null && !profile.isEmpty()) {
                autoName = profile;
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
                                    if (n != null && !n.isEmpty()) { autoName = n; break; }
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
        if (autoName.isEmpty()) {
            autoName = getString(context, "device_profile", "");
        }

        values.add("auto");
        entries.add(autoName.isEmpty() ? "Auto" : "Auto \u2022 " + autoName);

        // Common built-ins / useful options.
        addProfileOption(context, values, entries, "native", "Native");
        addProfileOption(context, values, entries, "real", "Real");
        addProfileOption(context, values, entries, "system", "System");

        // Include current/custom selection if missing.
        String current = getString(context, "pref_device_profile", "auto");
        if (current == null || current.isEmpty()) current = "auto";
        if (!values.contains(current)) {
            values.add(current);
            String label = current;
            try {
                Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
                Object instance = profileManager.getField("INSTANCE").get(null);
                java.lang.reflect.Method getXml = profileManager.getMethod("getProfileXml", Context.class, String.class);
                Object parser = getXml.invoke(instance, context, current);
                if (parser instanceof android.content.res.XmlResourceParser) {
                    android.content.res.XmlResourceParser xml = (android.content.res.XmlResourceParser) parser;
                    try {
                        int event = xml.getEventType();
                        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                            if (event == org.xmlpull.v1.XmlPullParser.START_TAG && "profile".equals(xml.getName())) {
                                String n = xml.getAttributeValue(null, "name");
                                if (n != null && !n.isEmpty()) { label = n; break; }
                            }
                            event = xml.next();
                        }
                    } finally {
                        xml.close();
                    }
                }
            } catch (Throwable ignored) { }
            entries.add(label);
        }

        preference.setEntryValues(values.toArray(new String[0]));
        preference.setEntries(entries.toArray(new CharSequence[0]));
        preference.setValue(current);
        preference.setSummary(entries.get(values.indexOf(current)));
    }

    private static void addProfileOption(Context context, java.util.List<String> values, java.util.List<String> entries, String value, String fallback) {
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object instance = profileManager.getField("INSTANCE").get(null);
            java.lang.reflect.Method getResId = profileManager.getMethod("getProfileResId", Context.class, String.class);
            Object resId = getResId.invoke(instance, context, value);
            if (resId instanceof Integer && ((Integer) resId) == 0 && !"native".equals(value) && !"real".equals(value)) return;
        } catch (Throwable ignored) {
            // keep option
        }
        values.add(value);
        entries.add(fallback);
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

    /** Opens embedded MicroG's Google Help URL immediately in an in-app browser (Custom Tab). */
    public static void handleGoogleHelpRedirect(Object activityObj, Object googleHelpObj, Object inProductHelpWrapperObj) {
        try {
            if (!(activityObj instanceof android.app.Activity)) return;
            android.app.Activity activity = (android.app.Activity) activityObj;
            String url = findHelpUrl(googleHelpObj);
            if (url == null && inProductHelpWrapperObj != null) {
                Object inProductHelp = readField(inProductHelpWrapperObj, "a");
                if (inProductHelp == null) inProductHelp = inProductHelpWrapperObj;
                url = findHelpUrl(findFieldOfType(inProductHelp, "com.google.android.gms.googlehelp.GoogleHelp"));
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

    private static String findHelpUrl(Object googleHelp) {
        if (googleHelp == null) return null;
        Class<?> type = googleHelp.getClass();
        while (type != null) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (!Uri.class.isAssignableFrom(field.getType())) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(googleHelp);
                    if (value instanceof Uri) {
                        String url = value.toString();
                        if (url != null && !url.isEmpty()) return url;
                    }
                } catch (Throwable ignored) { }
            }
            type = type.getSuperclass();
        }
        return null;
    }

    private static Object findFieldOfType(Object target, String typeName) {
        if (target == null) return null;
        Class<?> type = target.getClass();
        while (type != null) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (!typeName.equals(field.getType().getName())) continue;
                try {
                    field.setAccessible(true);
                    return field.get(target);
                } catch (Throwable ignored) { }
            }
            type = type.getSuperclass();
        }
        return null;
    }

    private static Object readField(Object target, String name) {
        if (target == null) return null;
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                java.lang.reflect.Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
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
            android.view.Window w = activity.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
                android.view.View decor = w.getDecorView();
                if (decor != null) decor.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            }
            android.view.View root = activity.findViewById(android.R.id.content);
            if (root instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) root).setBackgroundColor(android.graphics.Color.TRANSPARENT);
                simplifyLoginLoading((android.view.ViewGroup) root);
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

    private static boolean simplifyLoginLoading(android.view.ViewGroup group) {
        boolean keep = false;
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View child = group.getChildAt(i);
            if (child instanceof android.webkit.WebView) {
                child.setVisibility(android.view.View.VISIBLE);
                keep = true;
            } else if (child instanceof android.widget.ProgressBar) {
                child.setVisibility(android.view.View.VISIBLE);
                keep = true;
            } else if (child instanceof android.view.ViewGroup) {
                boolean childKeep = simplifyLoginLoading((android.view.ViewGroup) child);
                if (childKeep) {
                    child.setVisibility(android.view.View.VISIBLE);
                    child.setBackgroundColor(android.graphics.Color.TRANSPARENT);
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
                if (decor != null) decor.setFitsSystemWindows(true);
            }
            final android.view.View content = activity.findViewById(android.R.id.content);
            if (content instanceof android.view.ViewGroup) {
                hideToolbars((android.view.ViewGroup) content);
            }
            android.view.View target = content;
            if (content instanceof android.view.ViewGroup && ((android.view.ViewGroup) content).getChildCount() > 0) {
                target = ((android.view.ViewGroup) content).getChildAt(0);
            }
            android.view.View web = findWebView(content);
            if (web != null) target = web;
            if (target != null) {
                target.setFitsSystemWindows(true);
                // Ensure WebView fills the screen properly
                if (target instanceof android.webkit.WebView) {
                    android.webkit.WebView webView = (android.webkit.WebView) target;
                    webView.setScrollBarStyle(android.view.View.SCROLLBARS_INSIDE_OVERLAY);
                    webView.setVerticalScrollBarEnabled(false);
                    webView.setHorizontalScrollBarEnabled(false);
                }
                final android.view.View finalTarget = target;
                final int pl = finalTarget.getPaddingLeft();
                final int pt = finalTarget.getPaddingTop();
                final int pr = finalTarget.getPaddingRight();
                final int pb = finalTarget.getPaddingBottom();
                finalTarget.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
                    @Override
                    public android.view.WindowInsets onApplyWindowInsets(android.view.View v, android.view.WindowInsets insets) {
                        int top = insets.getSystemWindowInsetTop();
                        int bottom = insets.getSystemWindowInsetBottom();
                        int left = insets.getSystemWindowInsetLeft();
                        int right = insets.getSystemWindowInsetRight();
                        if (top == 0) {
                            int resId = v.getResources().getIdentifier("status_bar_height", "dimen", "android");
                            if (resId > 0) top = v.getResources().getDimensionPixelSize(resId);
                        }
                        v.setPadding(pl + left, top, pr + right, pb + bottom);
                        return insets.consumeSystemWindowInsets();
                    }
                });
                finalTarget.post(new Runnable() {
                    @Override
                    public void run() {
                        finalTarget.requestApplyInsets();
                    }
                });
            }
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
