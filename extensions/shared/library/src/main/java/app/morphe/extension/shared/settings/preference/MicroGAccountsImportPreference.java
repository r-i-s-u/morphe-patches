package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.content.Intent;
import android.preference.Preference;
import android.util.AttributeSet;

public class MicroGAccountsImportPreference extends Preference {
    public static final int REQUEST_CODE = 50;

    public MicroGAccountsImportPreference(Context context) { super(context); init(); }
    public MicroGAccountsImportPreference(Context context, AttributeSet attrs) { super(context, attrs); init(); }
    public MicroGAccountsImportPreference(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); init(); }
    public MicroGAccountsImportPreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) { super(context, attrs, defStyleAttr, defStyleRes); init(); }

    private void init() { setPersistent(false); }

    @Override protected void onClick() {
        AbstractPreferenceFragment fragment = AbstractPreferenceFragment.instance.get();
        if (fragment == null) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "application/octet-stream", "text/*"});
        fragment.startActivityForResult(intent, REQUEST_CODE);
    }

    public static void handleResult(Context context, android.net.Uri uri) { MicroGAccountsBackupSupport.restoreAccounts(context, uri); }
}
