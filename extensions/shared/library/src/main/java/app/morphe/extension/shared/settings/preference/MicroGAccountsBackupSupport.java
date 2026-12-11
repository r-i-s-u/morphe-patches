package app.morphe.extension.shared.settings.preference;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

final class MicroGAccountsBackupSupport {
    private MicroGAccountsBackupSupport() {}

    private static Object accountBackup() throws Exception {
        Class<?> backup = Class.forName("org.microg.gms.backup.AccountBackup");
        return backup.getField("INSTANCE").get(null);
    }

    static void exportAccountsTo(Context context, Uri uri) {
        if (uri == null) return;
        try {
            Class<?> backup = Class.forName("org.microg.gms.backup.AccountBackup");
            Object jsonObject = backup.getMethod("serializeAccounts", Context.class).invoke(accountBackup(), context);
            byte[] json = ((jsonObject == null ? "" : jsonObject.toString())).getBytes(StandardCharsets.UTF_8);
            ContentResolver resolver = context.getContentResolver();
            try (OutputStream output = resolver.openOutputStream(uri)) { if (output != null) output.write(json); }
        } catch (Exception ignored) { }
    }

    static void restoreAccounts(Context context, Uri uri) {
        if (uri == null) return;
        try {
            byte[] bytes;
            try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                if (input == null) return;
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                bytes = output.toByteArray();
            }
            Class<?> backup = Class.forName("org.microg.gms.backup.AccountBackup");
            backup.getMethod("restoreAccounts", Context.class, String.class)
                    .invoke(accountBackup(), context, new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }
}
