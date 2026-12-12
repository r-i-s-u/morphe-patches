package app.morphe.extension.shared.settings.preference;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

final class MicroGAccountsBackupSupport {
    private MicroGAccountsBackupSupport() {}

    static void exportAccountsTo(Context context, Uri uri) {
        if (uri == null || context == null) return;
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                AccountManager am = AccountManager.get(appContext);
                JSONArray arr = new JSONArray();
                for (String type : new String[]{"app.rixhu", "app.revanced", appContext.getPackageName()}) {
                    Account[] accounts;
                    try { accounts = am.getAccountsByType(type); } catch (Throwable t) { continue; }
                    if (accounts == null) continue;
                    for (Account account : accounts) {
                        JSONObject obj = new JSONObject();
                        obj.put("name", account.name);
                        obj.put("type", account.type);
                        String password = null;
                        try { password = am.getPassword(account); } catch (Throwable ignored) {}
                        obj.put("password", password);
                        JSONObject userData = new JSONObject();
                        // Common keys used by MicroG backup
                        for (String key : new String[]{"is_visible", "authVisible"}) {
                            try {
                                String v = am.getUserData(account, key);
                                if (v != null) userData.put(key, v);
                            } catch (Throwable ignored) {}
                        }
                        obj.put("userData", userData);
                        obj.put("authTokens", new JSONObject());
                        arr.put(obj);
                    }
                    if (arr.length() > 0) break;
                }
                String json = arr.toString();
                ContentResolver resolver = appContext.getContentResolver();
                try (OutputStream output = resolver.openOutputStream(uri)) {
                    if (output == null) throw new IllegalStateException("Cannot open output");
                    output.write(json.getBytes(StandardCharsets.UTF_8));
                    output.flush();
                }
                showToast(appContext, "Accounts backup saved");
            } catch (Throwable t) {
                android.util.Log.w("MicroGAccountsBackup", "Backup failed", t);
                showToast(appContext, "Backup failed: " + err(t));
            }
        }, "microg-accounts-export").start();
    }

    static void restoreAccounts(Context context, Uri uri) {
        if (uri == null || context == null) return;
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                byte[] bytes;
                try (InputStream input = appContext.getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new IllegalStateException("Cannot open input");
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                    bytes = output.toByteArray();
                }
                String json = new String(bytes, StandardCharsets.UTF_8).trim();
                JSONArray arr;
                if (json.startsWith("[")) arr = new JSONArray(json);
                else {
                    JSONObject root = new JSONObject(json);
                    arr = root.optJSONArray("accounts");
                    if (arr == null) arr = new JSONArray();
                }
                AccountManager am = AccountManager.get(appContext);
                int restored = 0;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj == null) continue;
                    String name = obj.optString("name", null);
                    String type = obj.optString("type", null);
                    if (name == null || name.isEmpty() || type == null || type.isEmpty()) continue;
                    Account account = new Account(name, type);
                    boolean exists = false;
                    try {
                        for (Account a : am.getAccountsByType(type)) {
                            if (name.equals(a.name)) { exists = true; break; }
                        }
                    } catch (Throwable ignored) {}
                    if (exists) continue;
                    String password = obj.isNull("password") ? null : obj.optString("password", null);
                    Bundle userdata = null;
                    JSONObject ud = obj.optJSONObject("userData");
                    if (ud != null && ud.length() > 0) {
                        userdata = new Bundle();
                        Iterator<String> keys = ud.keys();
                        while (keys.hasNext()) {
                            String k = keys.next();
                            String v = ud.optString(k, null);
                            if (v != null) userdata.putString(k, v);
                        }
                    }
                    boolean added;
                    try {
                        added = am.addAccountExplicitly(account, password, userdata);
                    } catch (Throwable t) {
                        throw t;
                    }
                    if (added) {
                        restored++;
                        JSONObject tokens = obj.optJSONObject("authTokens");
                        if (tokens != null) {
                            Iterator<String> keys = tokens.keys();
                            while (keys.hasNext()) {
                                String k = keys.next();
                                String v = tokens.optString(k, null);
                                if (v != null) {
                                    try { am.setAuthToken(account, k, v); } catch (Throwable ignored) {}
                                }
                            }
                        }
                    }
                }
                showToast(appContext, restored > 0 ? "Accounts restored (" + restored + ")" : "No accounts restored");
            } catch (Throwable t) {
                android.util.Log.w("MicroGAccountsBackup", "Restore failed", t);
                showToast(appContext, "Restore failed: " + err(t));
            }
        }, "microg-accounts-import").start();
    }

    private static String err(Throwable t) {
        Throwable c = t;
        if (t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null) c = t.getCause();
        String msg = c.getClass().getSimpleName();
        String d = c.getMessage();
        return (d == null || d.isEmpty()) ? msg : msg + ": " + d;
    }

    private static void showToast(Context context, String message) {
        android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        handler.post(() -> Toast.makeText(context, message, Toast.LENGTH_LONG).show());
    }
}
