package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.preference.Preference;
import android.util.AttributeSet;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class MicroGProfileImportPreference extends Preference {
    public static final int REQUEST_CODE = 48;

    public MicroGProfileImportPreference(Context context) { super(context); init(); }
    public MicroGProfileImportPreference(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public MicroGProfileImportPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }
    public MicroGProfileImportPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(); }

    private void init() { setPersistent(false); }

    @Override protected void onClick() {
        AbstractPreferenceFragment fragment = AbstractPreferenceFragment.instance.get();
        if (fragment == null) return;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("text/xml");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        fragment.startActivityForResult(intent, REQUEST_CODE);
    }

    public static void handleResult(Context context, Uri uri) { onFileSelected(context, uri); }

    private static void onFileSelected(Context context, Uri uri) {
        if (uri == null) return;
        File file = null;
        try {
            file = File.createTempFile("profile_", ".xml", context.getCacheDir());
            try (InputStream input = context.getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(file)) {
                if (input != null) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
                }
            }
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object instance = profileManager.getField("INSTANCE").get(null);
            Object successObject = profileManager.getMethod("importUserProfile", Context.class, File.class).invoke(instance, context, file);
            boolean success = successObject instanceof Boolean && (Boolean) successObject;
            if (success && isAutoProfile(context, "user")) setProfile(context, "user");
        } catch (Exception ignored) { } finally { if (file != null && !file.delete()) file.deleteOnExit(); }
    }

    private static boolean isAutoProfile(Context context, String profile) {
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object instance = profileManager.getField("INSTANCE").get(null);
            Object result = profileManager.getMethod("isAutoProfile", Context.class, String.class).invoke(instance, context, profile);
            return result instanceof Boolean && (Boolean) result;
        } catch (Exception e) { return false; }
    }

    private static void setProfile(Context context, String profile) {
        try {
            Class<?> profileManager = Class.forName("org.microg.gms.profile.ProfileManager");
            Object instance = profileManager.getField("INSTANCE").get(null);
            profileManager.getMethod("setProfile", Context.class, String.class).invoke(instance, context, profile);
        } catch (Exception ignored) { }
    }
}
