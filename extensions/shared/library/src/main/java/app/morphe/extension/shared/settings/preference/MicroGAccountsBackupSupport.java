package app.morphe.extension.shared.settings.preference;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

final class MicroGAccountsBackupSupport {
    private MicroGAccountsBackupSupport() {}

    private static Object accountBackup() throws Exception {
        Class<?> backup = Class.forName("org.microg.gms.backup.AccountBackup");
        try {
            return backup.getField("INSTANCE").get(null);
        } catch (Throwable ignored) {
            return backup.getMethod("getInstance").invoke(null);
        }
    }

    static void exportAccountsTo(Context context, Uri uri) {
        if (uri == null || context == null) return;
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                Class<?> backup = Class.forName("org.microg.gms.backup.AccountBackup");
                Object jsonObject = backup.getMethod("serializeAccounts", Context.class).invoke(accountBackup(), appContext);
                String json = jsonObject == null ? "[]" : jsonObject.toString();
                ContentResolver resolver = appContext.getContentResolver();
                try (OutputStream output = resolver.openOutputStream(uri)) {
                    if (output == null) throw new IllegalStateException("Cannot open output");
                    output.write(json.getBytes(StandardCharsets.UTF_8));
                    output.flush();
                }
                showToast(appContext, "Accounts backup saved");
            } catch (Throwable t) {
                showToast(appContext, "Backup failed: " + t.getClass().getSimpleName());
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
                Class<?> backup = Class.forName("org.microg.gms.backup.AccountBackup");
                Object result = backup.getMethod("restoreAccounts", Context.class, String.class)
                        .invoke(accountBackup(), appContext, new String(bytes, StandardCharsets.UTF_8));
                showToast(appContext, "Accounts restored");
            } catch (Throwable t) {
                showToast(appContext, "Restore failed: " + t.getClass().getSimpleName());
            }
        }, "microg-accounts-import").start();
    }

    private static void showToast(Context context, String message) {
        android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        handler.post(() -> Toast.makeText(context, message, Toast.LENGTH_LONG).show());
    }
}
